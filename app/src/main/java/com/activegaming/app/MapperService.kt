package com.activegaming.app

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.accessibilityservice.GestureDescription.StrokeDescription
import android.content.Context
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.PointF
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.DisplayMetrics
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.Toast
import kotlin.math.abs
import kotlin.math.sqrt

class MapperService : AccessibilityService() {

    private class Channel {
        val origin = PointF()
        var target: PointF? = null
        var stroke: StrokeDescription? = null
        var last: PointF? = null
    }

    private class Sent(val c: Channel, val st: StrokeDescription?, val end: PointF?)

    private val handler = Handler(Looper.getMainLooper())
    private val channels = LinkedHashMap<String, Channel>()
    private val dirs = HashSet<Int>()
    private var overlay: View? = null
    private var active = false
    private var looping = false
    private var dispatching = false
    private var pendingDx = 0f
    private var pendingDy = 0f
    private var lastMove = 0L
    private var primaryDown = false

    companion object {
        private const val TICK = 40L
    }

    // ---------- ciclo de vida ----------

    override fun onServiceConnected() {
        super.onServiceConnected()
        MapperState.service = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        stopMapping()
        MapperState.service = null
        return super.onUnbind(intent)
    }

    // ---------- controle liga/desliga ----------

    fun startMapping() {
        if (active) return
        active = true
        dirs.clear()
        primaryDown = false
        addOverlay()
        Toast.makeText(this, "Mapeador ligado (F1 pausa/retoma)", Toast.LENGTH_SHORT).show()
        ensureLoop()
    }

    fun stopMapping() {
        active = false
        removeOverlay()
        dirs.clear()
        for (c in channels.values) c.target = null
        ensureLoop() // solta os toques que estiverem ativos
    }

    private fun toggle() {
        if (active) stopMapping() else startMapping()
    }

    // ---------- teclado ----------

    override fun onKeyEvent(event: KeyEvent): Boolean {
        val code = event.keyCode
        val down = event.action == KeyEvent.ACTION_DOWN

        if (code == KeyEvent.KEYCODE_F1) {
            if (down && event.repeatCount == 0) toggle()
            return true
        }
        if (!active) return false

        val isDir = code == KeyEvent.KEYCODE_W || code == KeyEvent.KEYCODE_A ||
                code == KeyEvent.KEYCODE_S || code == KeyEvent.KEYCODE_D
        val pt = MapperState.profile.keys[code]
        if (!isDir && pt == null) return false

        if (down) {
            if (event.repeatCount > 0) return true
            if (isDir) dirs.add(code) else setHold("k$code", pt)
        } else {
            if (isDir) dirs.remove(code) else setHold("k$code", null)
        }
        return true
    }

    // ---------- mouse (chamado pela overlay) ----------

    private fun onMouseDelta(dx: Float, dy: Float) {
        pendingDx += dx
        pendingDy += dy
    }

    private fun onMouseButtons(primary: Boolean) {
        if (primary == primaryDown) return
        primaryDown = primary
        val fire = MapperState.profile.fire ?: return
        setHold("fire", if (primary) fire else null)
    }

    // ---------- gestos ----------

    private fun screen(): Pair<Float, Float> {
        val m = DisplayMetrics()
        @Suppress("DEPRECATION")
        (getSystemService(Context.WINDOW_SERVICE) as WindowManager).defaultDisplay.getRealMetrics(m)
        return Pair(m.widthPixels.toFloat(), m.heightPixels.toFloat())
    }

    private fun ch(id: String) = channels.getOrPut(id) { Channel() }

    private fun setHold(id: String, p: Pt?) {
        val c = ch(id)
        if (p == null) {
            c.target = null
        } else {
            val (w, h) = screen()
            c.origin.set(p.x * w, p.y * h)
            c.target = PointF(p.x * w, p.y * h)
        }
        ensureLoop()
    }

    private fun updateJoystick() {
        val c = ch("joy")
        var dx = 0f
        var dy = 0f
        if (KeyEvent.KEYCODE_D in dirs) dx += 1f
        if (KeyEvent.KEYCODE_A in dirs) dx -= 1f
        if (KeyEvent.KEYCODE_S in dirs) dy += 1f
        if (KeyEvent.KEYCODE_W in dirs) dy -= 1f
        if (dx == 0f && dy == 0f) {
            c.target = null
            return
        }
        val len = sqrt(dx * dx + dy * dy)
        val p = MapperState.profile
        val (w, h) = screen()
        val r = p.joystickRadius * w
        c.origin.set(p.joystick.x * w, p.joystick.y * h)
        c.target = PointF(c.origin.x + dx / len * r, c.origin.y + dy / len * r)
    }

    private fun updateCamera() {
        val c = ch("cam")
        val p = MapperState.profile
        val (w, h) = screen()
        val now = SystemClock.uptimeMillis()
        val moving = pendingDx != 0f || pendingDy != 0f
        if (moving) lastMove = now
        if (!moving) {
            if (now - lastMove > 150) c.target = null
            return
        }
        val center = PointF(p.cameraCenter.x * w, p.cameraCenter.y * h)
        c.origin.set(center)
        val base = c.last ?: center
        val nx = base.x + pendingDx * p.cameraSensitivity
        val ny = base.y + pendingDy * p.cameraSensitivity
        val outOfBounds = abs(nx - center.x) > 0.22f * w || abs(ny - center.y) > 0.35f * h
        if (c.last != null && outOfBounds) {
            c.target = null // solta o dedo; no próximo ciclo recomeça do centro
            return
        }
        c.target = PointF(nx, ny)
        pendingDx = 0f
        pendingDy = 0f
    }

    private fun ensureLoop() {
        if (!looping) {
            looping = true
            handler.post { tick() }
        }
    }

    private fun tick() {
        if (dispatching) return
        if (active) {
            updateJoystick()
            updateCamera()
        }

        val b = GestureDescription.Builder()
        val sent = ArrayList<Sent>()

        for (c in channels.values) {
            val t = c.target
            val s = c.stroke
            val l = c.last
            if (t != null) {
                val path = Path()
                val st: StrokeDescription
                if (s == null || l == null) {
                    path.moveTo(c.origin.x, c.origin.y)
                    if (c.origin.x != t.x || c.origin.y != t.y) path.lineTo(t.x, t.y)
                    st = StrokeDescription(path, 0, TICK, true)
                } else {
                    path.moveTo(l.x, l.y)
                    if (l.x != t.x || l.y != t.y) path.lineTo(t.x, t.y)
                    st = s.continueStroke(path, 0, TICK, true)
                }
                b.addStroke(st)
                sent.add(Sent(c, st, PointF(t.x, t.y)))
            } else if (s != null && l != null) {
                val path = Path()
                path.moveTo(l.x, l.y)
                b.addStroke(s.continueStroke(path, 0, 1, false))
                sent.add(Sent(c, null, null))
            }
        }

        if (sent.isEmpty()) {
            if (active) {
                handler.postDelayed({ tick() }, TICK)
            } else {
                looping = false
            }
            return
        }

        dispatching = true
        val ok = dispatchGesture(b.build(), object : GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) {
                for (s in sent) {
                    s.c.stroke = s.st
                    s.c.last = s.end
                }
                dispatching = false
                handler.post { tick() }
            }

            override fun onCancelled(gestureDescription: GestureDescription?) {
                for (c in channels.values) {
                    c.stroke = null
                    c.last = null
                }
                dispatching = false
                handler.postDelayed({ tick() }, TICK)
            }
        }, null)

        if (!ok) {
            dispatching = false
            handler.postDelayed({ tick() }, 100)
        }
    }

    // ---------- overlay que captura o mouse ----------

    private fun addOverlay() {
        if (overlay != null) return
        val view = CaptureView(this)
        var flags = WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
        if (MapperState.compatMode) flags = flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            flags,
            PixelFormat.TRANSLUCENT
        )
        try {
            (getSystemService(Context.WINDOW_SERVICE) as WindowManager).addView(view, lp)
            overlay = view
        } catch (e: Exception) {
            Toast.makeText(this, "Erro ao criar overlay: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun removeOverlay() {
        val v = overlay ?: return
        try {
            (getSystemService(Context.WINDOW_SERVICE) as WindowManager).removeView(v)
        } catch (_: Exception) {
        }
        overlay = null
    }

    private inner class CaptureView(ctx: Context) : View(ctx) {
        private var lx = Float.NaN
        private var ly = Float.NaN

        init {
            isFocusable = true
            isFocusableInTouchMode = true
            setOnCapturedPointerListener { _, e ->
                buttons(e)
                if (e.actionMasked == MotionEvent.ACTION_MOVE) onMouseDelta(e.x, e.y)
                true
            }
        }

        private fun buttons(e: MotionEvent) {
            onMouseButtons((e.buttonState and MotionEvent.BUTTON_PRIMARY) != 0)
        }

        private fun hoverDelta(e: MotionEvent) {
            if (!lx.isNaN()) onMouseDelta(e.x - lx, e.y - ly)
            lx = e.x
            ly = e.y
        }

        override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
            super.onWindowFocusChanged(hasWindowFocus)
            if (hasWindowFocus && !MapperState.compatMode) {
                requestFocus()
                requestPointerCapture()
            }
        }

        override fun onDetachedFromWindow() {
            super.onDetachedFromWindow()
            releasePointerCapture()
        }

        override fun onGenericMotionEvent(e: MotionEvent): Boolean {
            buttons(e)
            if (e.actionMasked == MotionEvent.ACTION_HOVER_MOVE) hoverDelta(e)
            return true
        }

        override fun onTouchEvent(e: MotionEvent): Boolean {
            buttons(e)
            if (e.actionMasked == MotionEvent.ACTION_MOVE) hoverDelta(e)
            if (e.actionMasked == MotionEvent.ACTION_UP) {
                lx = Float.NaN
                ly = Float.NaN
            }
            return true
        }
    }
}

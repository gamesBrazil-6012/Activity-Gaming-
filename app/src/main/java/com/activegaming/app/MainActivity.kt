package com.activegaming.app

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbManager
import android.os.Bundle
import android.provider.Settings
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    private lateinit var statusText: TextView
    private lateinit var usbText: TextView
    private lateinit var compat: CheckBox
    private var selected = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val d = resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()

        fun label(t: String, size: Float, bold: Boolean = false) = TextView(this).apply {
            text = t
            textSize = size
            setTextColor(Color.WHITE)
            if (bold) setTypeface(typeface, Typeface.BOLD)
            setPadding(0, dp(8), 0, dp(8))
        }

        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(28), dp(20), dp(28))
        }

        col.addView(label("Active Gaming", 28f, true))
        col.addView(label("Mapeador de teclado e mouse USB para jogos mobile", 14f))

        statusText = label("", 15f)
        usbText = label("", 15f)
        col.addView(statusText)
        col.addView(usbText)

        col.addView(label("Escolha o jogo", 18f, true))
        val group = RadioGroup(this)
        Profiles.all.forEachIndexed { i, p ->
            group.addView(RadioButton(this).apply {
                text = p.name
                id = 1000 + i
                setTextColor(Color.WHITE)
            })
        }
        group.setOnCheckedChangeListener { _, id -> selected = id - 1000 }
        group.check(1000)
        col.addView(group)

        compat = CheckBox(this).apply {
            text = "Modo compatível (use se o jogo pausar ao começar)"
            setTextColor(Color.WHITE)
        }
        col.addView(compat)

        col.addView(Button(this).apply {
            text = "1. Ativar serviço de acessibilidade"
            setOnClickListener { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        })

        col.addView(Button(this).apply {
            text = "2. Começar"
            setOnClickListener { begin() }
        })

        col.addView(Button(this).apply {
            text = "Parar mapeador"
            setOnClickListener { MapperState.service?.stopMapping() }
        })

        col.addView(label(
            "Teclas: WASD andar • Espaço pular • R recarregar • C agachar\n" +
            "Mouse move a câmera • Clique esquerdo atira • F1 pausa/retoma\n\n" +
            "Aviso: jogos online podem banir contas que usam mapeadores. Use por sua conta e risco.",
            13f
        ))

        val scroll = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#121212"))
            addView(col, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        setContentView(scroll)
    }

    override fun onResume() {
        super.onResume()
        statusText.text = if (MapperState.service != null)
            "Serviço: ✅ ativado" else "Serviço: ❌ desativado (toque em 1)"
        usbText.text = usbStatus()
    }

    private fun usbStatus(): String {
        val um = getSystemService(USB_SERVICE) as UsbManager
        var kb = false
        var ms = false
        for (dev in um.deviceList.values) {
            for (i in 0 until dev.interfaceCount) {
                val itf = dev.getInterface(i)
                if (itf.interfaceClass == UsbConstants.USB_CLASS_HID) {
                    if (itf.interfaceProtocol == 1) kb = true
                    if (itf.interfaceProtocol == 2) ms = true
                }
            }
        }
        return "Teclado USB: ${if (kb) "✅" else "❌"}    Mouse USB: ${if (ms) "✅" else "❌"}"
    }

    private fun begin() {
        val svc = MapperState.service
        if (svc == null) {
            Toast.makeText(this, "Ative o Active Gaming na Acessibilidade primeiro", Toast.LENGTH_LONG).show()
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            return
        }
        val profile = Profiles.all[selected]
        MapperState.profile = profile
        MapperState.compatMode = compat.isChecked

        if (profile.packageNames.isNotEmpty()) {
            val launch = profile.packageNames
                .mapNotNull { packageManager.getLaunchIntentForPackage(it) }
                .firstOrNull()
            if (launch == null) {
                Toast.makeText(this, "${profile.name} não está instalado", Toast.LENGTH_LONG).show()
                return
            }
            startActivity(launch)
        }
        svc.stopMapping()
        svc.startMapping()
    }
}

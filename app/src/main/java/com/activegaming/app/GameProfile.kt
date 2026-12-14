package com.activegaming.app

import android.view.KeyEvent

/** Posição na tela em fração (0..1) da largura/altura. Funciona em qualquer resolução. */
data class Pt(val x: Float, val y: Float)

data class GameProfile(
    val name: String,
    val packageNames: List<String>,
    val joystick: Pt,
    val joystickRadius: Float,      // fração da largura da tela
    val cameraCenter: Pt,
    val cameraSensitivity: Float,
    val fire: Pt?,                  // botão esquerdo do mouse
    val keys: Map<Int, Pt>          // tecla -> botão na tela
)

object Profiles {
    val all = listOf(
        GameProfile(
            name = "Roblox",
            packageNames = listOf("com.roblox.client"),
            joystick = Pt(0.15f, 0.72f), joystickRadius = 0.08f,
            cameraCenter = Pt(0.70f, 0.50f), cameraSensitivity = 1.5f,
            fire = null,
            keys = mapOf(KeyEvent.KEYCODE_SPACE to Pt(0.90f, 0.78f))
        ),
        GameProfile(
            name = "Free Fire",
            packageNames = listOf("com.dts.freefireth", "com.dts.freefiremax"),
            joystick = Pt(0.14f, 0.70f), joystickRadius = 0.08f,
            cameraCenter = Pt(0.70f, 0.45f), cameraSensitivity = 1.2f,
            fire = Pt(0.86f, 0.62f),
            keys = mapOf(
                KeyEvent.KEYCODE_SPACE to Pt(0.93f, 0.80f),
                KeyEvent.KEYCODE_R to Pt(0.78f, 0.82f),
                KeyEvent.KEYCODE_C to Pt(0.93f, 0.68f)
            )
        ),
        GameProfile(
            name = "Call of Duty Mobile",
            packageNames = listOf("com.activision.callofduty.shooter"),
            joystick = Pt(0.14f, 0.68f), joystickRadius = 0.08f,
            cameraCenter = Pt(0.70f, 0.45f), cameraSensitivity = 1.2f,
            fire = Pt(0.88f, 0.60f),
            keys = mapOf(
                KeyEvent.KEYCODE_SPACE to Pt(0.93f, 0.80f),
                KeyEvent.KEYCODE_R to Pt(0.78f, 0.82f),
                KeyEvent.KEYCODE_C to Pt(0.93f, 0.70f)
            )
        ),
        GameProfile(
            name = "Outro jogo (genérico)",
            packageNames = emptyList(),
            joystick = Pt(0.15f, 0.70f), joystickRadius = 0.08f,
            cameraCenter = Pt(0.70f, 0.50f), cameraSensitivity = 1.3f,
            fire = Pt(0.88f, 0.62f),
            keys = mapOf(KeyEvent.KEYCODE_SPACE to Pt(0.92f, 0.80f))
        )
    )
}

object MapperState {
    @Volatile var profile: GameProfile = Profiles.all[0]
    @Volatile var compatMode: Boolean = false
    @Volatile var service: MapperService? = null
}

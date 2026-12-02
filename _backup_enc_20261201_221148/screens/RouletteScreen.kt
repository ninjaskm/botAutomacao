package com.matheus.bot.screens

import com.matheus.bot.*

class RouletteScreen : ScreenModule {
    override val id: Sc = Sc.ROLETA

    companion object {
        @Volatile private var spinAttempt: Int = 0
        fun resetCounters() { spinAttempt = 0 }
    }

    override fun matches(screen: ScreenSnapshot): Boolean {
        return screen.hasWord("PARTIDA", "GIRE A RODA", yRange = 0.0f..0.16f)
    }

    override fun decide(screen: ScreenSnapshot, state: BotRuntimeState, config: BotConfig): ScreenAction {
        val step = spinAttempt++ % 3
        return when (step) {
            0 -> ScreenAction.Swipe(
                start = NormPoint(0.50f, 0.34f),
                end = NormPoint(0.50f, 0.68f),
                durationMs = 240L,
                reason = "Girar roleta de recompensas (vertical)",
                postDelayMs = 900L
            )
            1 -> ScreenAction.Swipe(
                start = NormPoint(0.66f, 0.45f),
                end = NormPoint(0.34f, 0.45f),
                durationMs = 240L,
                reason = "Girar roleta de recompensas (horizontal)",
                postDelayMs = 900L
            )
            else -> ScreenAction.Tap(
                point = NormPoint(0.50f, 0.52f),
                label = "ROLETA_TOQUE",
                reason = "Confirmar/acelerar roleta",
                postDelayMs = 700L
            )
        }
    }
}
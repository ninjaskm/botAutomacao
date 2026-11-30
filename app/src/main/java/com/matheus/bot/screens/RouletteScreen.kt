package com.matheus.bot.screens

import com.matheus.bot.*

class RouletteScreen : ScreenModule {
    override val id: Sc = Sc.ROLETA

    override fun matches(screen: ScreenSnapshot): Boolean {
        return screen.hasWord("PARTIDA", "GIRE A RODA", yRange = 0.0f..0.14f)
    }

    override fun decide(screen: ScreenSnapshot, state: BotRuntimeState, config: BotConfig): ScreenAction {
        return ScreenAction.Swipe(
            start = NormPoint(0.65f, 0.24f),
            end = NormPoint(0.32f, 0.24f),
            durationMs = 260L,
            reason = "Girar roleta de recompensas"
        )
    }
}

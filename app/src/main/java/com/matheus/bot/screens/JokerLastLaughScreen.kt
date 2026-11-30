package com.matheus.bot.screens

import com.matheus.bot.*

class JokerLastLaughScreen : ScreenModule {
    override val id: Sc = Sc.CORINGA_LAST_LAUGH

    override fun matches(screen: ScreenSnapshot): Boolean {
        return screen.isJokerLastLaughDetected ||
            screen.hasWord("LAST", "LAUGH", xRange = 0.72f..0.95f)
    }

    override fun decide(screen: ScreenSnapshot, state: BotRuntimeState, config: BotConfig): ScreenAction {
        return ScreenAction.Tap(
            point = NormPoint(0.31f, 0.50f),
            label = "LAST_LAUGH_CARD",
            reason = "Resgatar carta Coringa (3s)",
            postDelayMs = 3000L
        )
    }
}

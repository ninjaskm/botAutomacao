package com.matheus.bot.screens

import com.matheus.bot.*

class JokerLastLaughScreen : ScreenModule {
    override val id: Sc = Sc.CORINGA_LAST_LAUGH

    companion object {
        @Volatile private var cardIndex: Int = 0
        fun resetCounters() { cardIndex = 0 }
    }

    private val cardPoints = listOf(
        NormPoint(0.30f, 0.30f),
        NormPoint(0.68f, 0.30f),
        NormPoint(0.30f, 0.52f),
        NormPoint(0.68f, 0.52f),
        NormPoint(0.30f, 0.74f),
        NormPoint(0.68f, 0.74f)
    )

    override fun matches(screen: ScreenSnapshot): Boolean {
        return screen.isJokerLastLaughDetected ||
            screen.hasWord("LAST", "LAUGH", xRange = 0.70f..0.96f)
    }

    override fun decide(screen: ScreenSnapshot, state: BotRuntimeState, config: BotConfig): ScreenAction {
        val pt = cardPoints[cardIndex % cardPoints.size]
        cardIndex++
        return ScreenAction.Tap(
            point = pt,
            label = "LAST_LAUGH_CARD_$cardIndex",
            reason = "Resgatar carta Coringa #${(cardIndex - 1) % cardPoints.size + 1}",
            postDelayMs = 1800L
        )
    }
}
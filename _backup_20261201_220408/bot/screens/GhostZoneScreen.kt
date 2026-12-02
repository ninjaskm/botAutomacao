package com.matheus.bot.screens

import com.matheus.bot.*

class GhostZoneScreen : ScreenModule {
    override val id: Sc = Sc.ZONA_FANTASMA

    override fun matches(screen: ScreenSnapshot): Boolean {
        return screen.hasWord("ZONA FANTASMA", "PROJETOR", yRange = 0.0f..0.35f)
    }

    override fun decide(screen: ScreenSnapshot, state: BotRuntimeState, config: BotConfig): ScreenAction {
        val back = BackNavigation.findBackAction(screen)
        if (back != null) return back

        if (!state.ghostZoneSwipedThisEntry) {
            return ScreenAction.Swipe(
                start = NormPoint(0.75f, 0.50f),
                end = NormPoint(0.25f, 0.50f),
                durationMs = 240L,
                reason = "Avancar animacao da Zona Fantasma",
                postDelayMs = 700L
            )
        }
        return ScreenAction.Tap(
            point = NormPoint(0.50f, 0.88f),
            label = "ZONA_FANTASMA_CONTINUAR",
            reason = "Toque para sair da Zona Fantasma",
            postDelayMs = 700L
        )
    }
}
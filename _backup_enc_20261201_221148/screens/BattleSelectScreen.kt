package com.matheus.bot.screens

import com.matheus.bot.*

class BattleSelectScreen : ScreenModule {
    override val id: Sc = Sc.BATALHA_LUTAR

    private fun findCenterFightButton(screen: ScreenSnapshot): OcrWord? {
        return screen.findWord(
            "LUTAR",
            xRange = 0.35f..0.65f,
            yRange = 0.58f..0.82f
        )
    }

    override fun matches(screen: ScreenSnapshot): Boolean {
        val hasTitle = screen.hasWord("BATALHA", yRange = 0.0f..0.12f)
        return hasTitle && findCenterFightButton(screen) != null
    }

    override fun decide(screen: ScreenSnapshot, state: BotRuntimeState, config: BotConfig): ScreenAction {
        val btn = findCenterFightButton(screen)
            ?: return ScreenAction.Wait("Botão LUTAR da batalha não localizado")
        return ScreenAction.Tap(
            point = NormPoint(btn.bounds.centerX, btn.bounds.centerY),
            label = "BATALHA_LUTAR",
            reason = "Confirmar início da batalha"
        )
    }
}

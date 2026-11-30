package com.matheus.bot.screens

import com.matheus.bot.*

class HomeScreen : ScreenModule {
    override val id: Sc = Sc.HOME

    override fun matches(screen: ScreenSnapshot): Boolean {
        return screen.hasWord("SOBREVIVENTE", yRange = 0.70f..0.92f) &&
            (screen.hasWord("JOGAR", yRange = 0.70f..0.92f) ||
                screen.hasWord("COLECAO", yRange = 0.70f..0.92f))
    }

    override fun decide(screen: ScreenSnapshot, state: BotRuntimeState, config: BotConfig): ScreenAction {
        val btn = screen.findWord("SOBREVIVENTE", yRange = 0.70f..0.92f)
        val target = btn?.let { NormPoint(it.bounds.centerX, 0.80f) } ?: NormPoint(0.34f, 0.80f)
        return ScreenAction.Tap(target, label = "SOBREVIVENTE", reason = "Entrar no modo Sobrevivente")
    }
}

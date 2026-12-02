package com.matheus.bot.screens

import com.matheus.bot.*

class UnknownScreen : ScreenModule {
    override val id: Sc = Sc.DESCONHECIDA

    override fun matches(screen: ScreenSnapshot): Boolean = true

    override fun decide(screen: ScreenSnapshot, state: BotRuntimeState, config: BotConfig): ScreenAction {
        if (Recovery.shouldRecover(screen.timestampMs, state.lastGestureAtMs, state.idleMarkAtMs)) {
            return Recovery.recover(screen)
        }
        return ScreenAction.Wait("Tela não reconhecida; aguardando leitura estável", delayMs = 400L)
    }
}

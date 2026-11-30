package com.matheus.bot.screens

import com.matheus.bot.*

class CombatScreen(
    private val powerGuard: PowerAttemptGuard = PowerAttemptGuard()
) : ScreenModule {
    override val id: Sc = Sc.COMBATE

    override fun matches(screen: ScreenSnapshot): Boolean {
        if (screen.hasWord("CONTINUAR", "AVANCAR", "FECHAR", "RECEBER", "COLETAR", yRange = 0.40f..0.95f)) {
            return false
        }
        return screen.isCombatHudDetected || screen.detectedMiniGame != MiniGameKind.NONE
    }

    override fun decide(screen: ScreenSnapshot, state: BotRuntimeState, config: BotConfig): ScreenAction {
        if (screen.detectedMiniGame != MiniGameKind.NONE) {
            return ScreenAction.RunMiniGame(
                hint = screen.miniGame,
                timeLimitMs = PowerPolicy.MINIGAME_EXECUTION_LIMIT_MS,
                reason = "Executar minigame ${screen.detectedMiniGame.name}"
            )
        }

        if (screen.hasWord("VITORIA", "DERROTA", yRange = 0.04f..0.55f)) {
            return ScreenAction.Wait("Fim de luta detectado; aguardando botão de avanço", delayMs = 350L)
        }

        val readyPower = PowerPolicy.selectReadyPower(screen, state, config)
        if (readyPower != null && powerGuard.tryAllow(screen.timestampMs)) {
            val (index, point) = readyPower
            return ScreenAction.TriggerPower(
                powerIndex = index,
                point = point,
                reason = "Ativar poder $index carregado"
            )
        }

        val plan = ComboPlan.calculate(config)
        return ScreenAction.RunComboCycle(plan, reason = "Executar ciclo de combo")
    }
}

package com.matheus.bot.screens

import com.matheus.bot.*

class CombatScreen(
    private val powerGuard: PowerAttemptGuard = PowerPolicy.attemptGuard
) : ScreenModule {
    override val id: Sc = Sc.COMBATE

    private fun isCombatBlockedByMenu(screen: ScreenSnapshot): Boolean {
        return screen.hasWord("SOBREVIVENTE", yRange = 0.0f..0.15f) ||
            screen.hasWord("PARAR E RECEBER", yRange = 0.75f..0.92f) ||
            screen.hasWord("CRIE SUA EQUIPE", yRange = 0.0f..0.42f) ||
            screen.hasWord("SUBSTITUICOES", "CONFIRMAR ALTERACOES", yRange = 0.0f..0.42f) ||
            screen.hasWord("EQUIPAMENTO", "MELHORIAS DE SUPORTE", yRange = 0.0f..0.50f) ||
            screen.hasWord("PONTUACAO", xRange = 0.70f..0.96f, yRange = 0.20f..0.45f) ||
            screen.hasWord("VOLTAR", "CANCELAR", xRange = 0.0f..0.34f, yRange = 0.85f..1.0f) ||
            screen.hasWord("CONTINUAR", "AVANCAR", "VITORIA", "DERROTA", yRange = 0.15f..0.95f) ||
            screen.hasWord("BATALHA", yRange = 0.0f..0.12f)
    }

    override fun matches(screen: ScreenSnapshot): Boolean {
        if (isCombatBlockedByMenu(screen)) return false
        if (screen.isCombatHudDetected) return true

        val hasPauseExitHud = screen.hasWord("PAUSA", xRange = 0.0f..0.15f, yRange = 0.08f..0.22f) &&
            screen.hasWord("SAIR", xRange = 0.05f..0.20f, yRange = 0.08f..0.22f)

        return hasPauseExitHud
    }

    override fun decide(screen: ScreenSnapshot, state: BotRuntimeState, config: BotConfig): ScreenAction {
        if (screen.detectedMiniGame != MiniGameKind.NONE) {
            return ScreenAction.RunMiniGame(
                hint = screen.miniGame,
                timeLimitMs = PowerPolicy.MINIGAME_EXECUTION_LIMIT_MS,
                reason = "Executar minigame ${screen.detectedMiniGame.name}"
            )
        }

        if (screen.hasWord("VITORIA", "DERROTA", "NOCAUTE", yRange = 0.04f..0.55f)) {
            return ScreenAction.Wait("Fim de luta detectado; aguardando botao de avanco", delayMs = 350L)
        }

        // Pre-combo: a mesma decisao do pos-combo, com o mesmo snapshot
        // que decide. A regra dos 30 s, a trava e a guarda vivem dentro
        // de decidePoder — aqui so se registra o motivo no relatorio e
        // se dispara quando ela escolhe um poder.
        val decision = decidePoder(screen, state, config, powerGuard)
        BotTraceLogger.logPowerCheck(
            hudDetected = screen.isCombatHudDetected,
            powerBrightness = screen.powerBrightness,
            latchedPower = state.latchedPower,
            selected = decision.powerIndex,
            guardAllowed = decision.guardAllowed,
            motivo = decision.reason,
            miniGameApos = null,
            origem = "PRE-COMBO"
        )
        val index = decision.powerIndex
        val point = decision.point
        if (index != null && point != null) {
            return ScreenAction.TriggerPower(
                powerIndex = index,
                point = point,
                reason = "Ativar poder $index carregado antes do combo"
            )
        }

        val plan = ComboPlan.calculate(config)
        if (plan.swipesInCycle > 0) {
            return ScreenAction.RunComboCycle(plan, reason = "Executar ciclo de combo")
        }

        return ScreenAction.Wait("Aguardando acao de combate", delayMs = 100L)
    }
}

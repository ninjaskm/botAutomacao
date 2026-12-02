package com.matheus.bot.screens

import com.matheus.bot.*

class ReplacementScreen(
    private val votes: ConfirmationVotes = sharedVotes
) : ScreenModule {
    companion object {
        private val sharedVotes = ConfirmationVotes(2000L)
        fun resetVotes() {
            sharedVotes.reset()
        }
    }
    override val id: Sc = Sc.CONFIRMA

    private fun findConfirmButton(screen: ScreenSnapshot): OcrWord? {
        return screen.findWord(
            "CONFIRMAR",
            "CRIE SUA EQUIPE",
            xRange = 0.54f..0.89f,
            yRange = 0.22f..0.40f
        )
    }

    override fun matches(screen: ScreenSnapshot): Boolean {
        if (screen.hasOpenOrDeadTeamSlot) return false
        return findConfirmButton(screen) != null && screen.isConfirmButtonEnabled
    }

    override fun decide(screen: ScreenSnapshot, state: BotRuntimeState, config: BotConfig): ScreenAction {
        val confirmBtn = findConfirmButton(screen)
            ?: return ScreenAction.Wait("Botao de confirmacao nao encontrado")

        val isCreate = confirmBtn.normalized.contains("CRIE")
        val targetPoint = if (isCreate) {
            NormPoint(
                x = (confirmBtn.bounds.left - 0.030f).coerceIn(0.585f, 0.620f),
                y = confirmBtn.bounds.centerY.coerceIn(0.32f, 0.36f)
            )
        } else {
            NormPoint(
                x = (confirmBtn.bounds.left + 0.040f).coerceIn(0.665f, 0.725f),
                y = confirmBtn.bounds.centerY.coerceIn(0.245f, 0.285f)
            )
        }

        if (votes.confirm(confirmBtn.normalized, screen.timestampMs)) {
            votes.reset()
            return ScreenAction.Tap(
                point = targetPoint,
                label = "CONFIRMAR_EQUIPE",
                reason = "Confirmar ${confirmBtn.normalized} (2 leituras seguidas)"
            )
        }
        return ScreenAction.Wait(
            reason = "Validando equipe pronta; aguardando 2a leitura",
            delayMs = 220L
        )
    }
}

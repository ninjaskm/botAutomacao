package com.matheus.bot.screens

import com.matheus.bot.*

class ProgressScreens(override val id: Sc) : ScreenModule {

    private val targetKeywords: Array<String> = when (id) {
        Sc.AVANCAR -> arrayOf("AVANCAR")
        Sc.CONTINUAR -> arrayOf("CONTINUAR", "ACEITAR", "COLETAR", "RESGATAR", "RECEBER")
        Sc.FECHAR -> arrayOf("FECHAR")
        else -> emptyArray()
    }

    override fun matches(screen: ScreenSnapshot): Boolean {
        if (targetKeywords.isEmpty()) return false
        return screen.findWord(*targetKeywords, yRange = 0.40f..0.95f) != null
    }

    override fun decide(screen: ScreenSnapshot, state: BotRuntimeState, config: BotConfig): ScreenAction {
        val btn = screen.findWord(*targetKeywords, yRange = 0.40f..0.95f)
            ?: return ScreenAction.Wait("Botão de avanço desapareceu")

        if (state.lastMenuTapLabel == btn.normalized &&
            (screen.timestampMs - state.lastMenuTapAtMs) < 900L
        ) {
            return ScreenAction.Wait("Aguardando transição após clique em ${btn.normalized}")
        }

        return ScreenAction.Tap(
            point = NormPoint(btn.bounds.centerX, btn.bounds.centerY),
            label = btn.normalized,
            reason = "Avançar fluxo (${id.name})"
        )
    }
}

package com.matheus.bot.screens

import com.matheus.bot.*

class CharacterDetailScreen : ScreenModule {
    override val id: Sc = Sc.DETALHE

    private fun isOtherKnownScreen(screen: ScreenSnapshot): Boolean {
        return screen.hasWord("SOBREVIVENTE", yRange = 0.0f..0.15f) ||
            screen.hasWord("PARAR E RECEBER", yRange = 0.75f..0.92f) ||
            screen.hasWord("CRIE SUA EQUIPE", yRange = 0.0f..0.42f) ||
            screen.hasWord("SUBSTITUICOES", "CONFIRMAR ALTERACOES", yRange = 0.0f..0.42f) ||
            screen.hasWord("CLASSIFICAR POR", xRange = 0.78f..0.95f, yRange = 0.26f..0.40f) ||
            screen.hasWord("ESTRELA MAIS ALTA", yRange = 0.48f..0.58f) ||
            screen.hasWord("PONTUACAO", xRange = 0.70f..0.90f, yRange = 0.24f..0.42f) ||
            screen.hasWord("BATALHA", yRange = 0.0f..0.12f)
    }

    override fun matches(screen: ScreenSnapshot): Boolean {
        if (isOtherKnownScreen(screen)) return false

        val hasBottomLeftBack = screen.hasWord(
            "VOLTAR",
            xRange = 0.0f..0.32f,
            yRange = 0.85f..1.0f
        )
        val detailHits = listOf(
            "CHANCE DE CRITICO",
            "DANO CRITICO",
            "MELHORIAS DE SUPORTE",
            "TOQUE PARA VER",
            "NIVEL ATUAL",
            "EQUIPAMENTO",
            "DANO",
            "SAUDE"
        ).count { keyword -> screen.hasWord(keyword) }

        return (hasBottomLeftBack && detailHits >= 1) || detailHits >= 2
    }

    override fun decide(screen: ScreenSnapshot, state: BotRuntimeState, config: BotConfig): ScreenAction {
        if ((screen.timestampMs - state.lastMenuTapAtMs) < 700L &&
            (state.lastMenuTapLabel == "OPEN_EQUIPAMENTO" || state.lastMenuTapLabel == "DETALHE_VOLTAR")
        ) {
            return ScreenAction.Wait("Aguardando transição dos detalhes", delayMs = 250L)
        }

        val shouldOpenEquip = state.needsEquipmentCheckInCycle &&
            !state.equipmentVisitedInCurrentDetail &&
            !state.stopRequestedAfterCollect

        if (shouldOpenEquip) {
            val equipHeader = screen.findWord(
                "EQUIPAMENTO",
                xRange = 0.58f..0.95f,
                yRange = 0.40f..0.55f
            )
            val gearBoxPoint = if (equipHeader != null) {
                NormPoint(
                    x = (equipHeader.bounds.left + 0.04f).coerceIn(0.63f, 0.77f),
                    y = (equipHeader.bounds.bottom + 0.09f).coerceIn(0.54f, 0.61f)
                )
            } else {
                NormPoint(0.65f, 0.57f)
            }

            return ScreenAction.Tap(
                point = gearBoxPoint,
                label = "OPEN_EQUIPAMENTO",
                reason = "Abrir quadrado de equipamentos no início do ciclo"
            )
        }

        val backBtn = screen.findWord("VOLTAR", xRange = 0.0f..0.32f, yRange = 0.85f..1.0f)
        val backPoint = backBtn?.let { NormPoint(it.bounds.centerX, it.bounds.centerY) }
            ?: NormPoint(0.16f, 0.94f)

        return ScreenAction.Tap(
            point = backPoint,
            label = "DETALHE_VOLTAR",
            reason = if (state.equipmentVisitedInCurrentDetail) {
                "Sair dos detalhes após verificar equipamentos"
            } else {
                "Sair dos detalhes durante o ciclo"
            }
        )
    }
}

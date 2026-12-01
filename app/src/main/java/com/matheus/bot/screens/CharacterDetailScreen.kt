package com.matheus.bot.screens

import com.matheus.bot.*

class CharacterDetailScreen : ScreenModule {
    override val id: Sc = Sc.DETALHE

    private var openAttemptsInDetail: Int = 0
    private var lastAttemptAtMs: Long = 0L

    private fun isOtherKnownScreen(screen: ScreenSnapshot): Boolean {
        return screen.hasWord("SOBREVIVENTE", yRange = 0.0f..0.15f) ||
            screen.hasWord("PARAR E RECEBER", yRange = 0.75f..0.92f) ||
            screen.hasWord("CRIE SUA EQUIPE", yRange = 0.0f..0.42f) ||
            screen.hasWord("SUBSTITUICOES", "CONFIRMAR ALTERACOES", yRange = 0.0f..0.42f) ||
            screen.hasWord("CLASSIFICAR POR", xRange = 0.65f..0.98f, yRange = 0.24f..0.60f) ||
            screen.hasWord("ESTRELA MAIS ALTA", yRange = 0.44f..0.62f) ||
            screen.hasWord("PONTUACAO", xRange = 0.62f..0.95f, yRange = 0.18f..0.46f) ||
            screen.hasWord("DESPACHAR", "FUSAO", xRange = 0.60f..0.98f, yRange = 0.20f..0.65f) ||
            screen.hasWord("BATALHA", yRange = 0.0f..0.12f)
    }

    override fun matches(screen: ScreenSnapshot): Boolean {
        // GUARD_DETALHE_EQUIPE
        if (screen.hasWord("CRIE SUA EQUIPE", "TODOS OS PERSONAGENS", "PARTIDA!", "X1", "2X")) return false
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

        val isNewCardModal = screen.hasWord("NOVA CARTA", yRange = 0.0f..0.22f) ||
            screen.hasWord("FECHAR", xRange = 0.30f..0.70f, yRange = 0.85f..0.98f)

        return isNewCardModal || (hasBottomLeftBack && detailHits >= 1) || detailHits >= 2
    }

    private fun resolveGearBoxPoint(screen: ScreenSnapshot, attempt: Int): NormPoint {
        val equipHeader = screen.findWord(
            "EQUIPAMENTO",
            xRange = 0.58f..0.95f,
            yRange = 0.35f..0.48f
        )
        val baseY = if (equipHeader != null) {
            (equipHeader.bounds.bottom + 0.095f).coerceIn(0.50f, 0.54f)
        } else {
            0.515f
        }

        return when (attempt) {
            0 -> NormPoint(0.680f, baseY)
            1 -> NormPoint(0.785f, baseY)
            else -> NormPoint(0.890f, baseY)
        }
    }

    override fun decide(screen: ScreenSnapshot, state: BotRuntimeState, config: BotConfig): ScreenAction {
        val isNewCardModal = screen.hasWord("NOVA CARTA", yRange = 0.0f..0.22f) ||
            screen.hasWord("FECHAR", xRange = 0.30f..0.70f, yRange = 0.85f..0.98f)

        if (isNewCardModal) {
            openAttemptsInDetail = 0
            lastAttemptAtMs = 0L
            val closeBtn = screen.findWord("FECHAR", xRange = 0.30f..0.70f, yRange = 0.85f..0.98f)
            val closePoint = closeBtn?.let { NormPoint(it.bounds.centerX, it.bounds.centerY) }
                ?: NormPoint(0.50f, 0.92f)

            return ScreenAction.Tap(
                point = closePoint,
                label = "DETALHE_FECHAR_NOVA_CARTA",
                reason = "Fechar modal de nova carta",
                postDelayMs = 600L
            )
        }

        if (state.lastMenuTapLabel?.startsWith("OPEN_LOBBY_SLOT_") == true ||
            (lastAttemptAtMs > 0L && (screen.timestampMs - lastAttemptAtMs) > 4000L)
        ) {
            openAttemptsInDetail = 0
        }

        if ((screen.timestampMs - state.lastMenuTapAtMs) < 1300L &&
            (state.lastMenuTapLabel == "OPEN_EQUIPAMENTO" ||
                state.lastMenuTapLabel == "DETALHE_VOLTAR" ||
                state.lastMenuTapLabel?.startsWith("OPEN_LOBBY_SLOT_") == true)
        ) {
            return ScreenAction.Wait("Aguardando transicao dos detalhes", delayMs = 300L)
        }

        val shouldOpenEquip = state.needsEquipmentCheckInCycle &&
            !state.equipmentVisitedInCurrentDetail &&
            !state.stopRequestedAfterCollect &&
            openAttemptsInDetail < 3

        if (shouldOpenEquip) {
            val gearBoxPoint = resolveGearBoxPoint(screen, openAttemptsInDetail)
            openAttemptsInDetail += 1
            lastAttemptAtMs = screen.timestampMs

            return ScreenAction.Tap(
                point = gearBoxPoint,
                label = "OPEN_EQUIPAMENTO",
                reason = "Abrir aba de equipamentos (tentativa $openAttemptsInDetail)",
                postDelayMs = 850L
            )
        }

        openAttemptsInDetail = 0
        lastAttemptAtMs = 0L
        val backBtn = screen.findWord("VOLTAR", xRange = 0.0f..0.32f, yRange = 0.85f..1.0f)
        val backPoint = backBtn?.let { NormPoint(it.bounds.centerX, it.bounds.centerY) }
            ?: NormPoint(0.16f, 0.94f)

        return ScreenAction.Tap(
            point = backPoint,
            label = "DETALHE_VOLTAR",
            // Modal de recompensa 'NOVA CARTA' (ex: Melhoria S.T.A.R. Labs) -> clicar em FECHAR no centro inferior
            val hasNovaCarta = rawWords.any { it.text.uppercase().contains("NOVA") } && rawWords.any { it.text.uppercase().contains("CARTA") }
            val fecharWord = rawWords.firstOrNull { it.text.uppercase() == "FECHAR" && it.bounds.centerY > 0.82f }
            if (hasNovaCarta || fecharWord != null) {
                val tapX = fecharWord?.bounds?.centerX ?: 0.50f
                val tapY = fecharWord?.bounds?.centerY ?: 0.92f
                ScreenState(label = "DETALHE: Fechar Nova Carta", tapPoint = NormPoint(tapX, tapY))
            }
            reason = if (state.equipmentVisitedInCurrentDetail) {
                "Sair dos detalhes apos verificar equipamentos"
            } else {
                "Sair dos detalhes"
            },
            postDelayMs = 600L
        )
    }
}

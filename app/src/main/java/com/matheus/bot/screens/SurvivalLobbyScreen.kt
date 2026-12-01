package com.matheus.bot.screens

import com.matheus.bot.*

class SurvivalLobbyScreen(private val aliveMode: Boolean) : ScreenModule {
    override val id: Sc = if (aliveMode) Sc.LOBBY_VIVO else Sc.LOBBY_MORTO

    companion object {
        val LOBBY_CARD_X = listOf(0.130f, 0.285f, 0.440f)
        const val LOBBY_CARD_Y = 0.480f
    }

    private fun isLobbyHeader(screen: ScreenSnapshot): Boolean {
        return screen.hasWord("SOBREVIVENTE", "SUBREVIVEN", "SUDNEVIVEN", "SUBKEYIVEN", "JUBREYIVEN", "LUTA DE", yRange = 0.0f..0.18f) ||
            screen.hasWord("PARAR E RECEBER", "AUMENTO DE SAUDE", yRange = 0.72f..0.92f) ||
            screen.hasWord("LUTAR", "REPETIR", xRange = 0.45f..0.78f, yRange = 0.30f..0.65f)
    }

    private fun findFightButton(screen: ScreenSnapshot): OcrWord? {
        return screen.findWord(
            "LUTAR", "REPETIR",
            xRange = 0.45f..0.78f,
            yRange = 0.30f..0.65f
        )
    }

    private fun isEntireTeamDead(screen: ScreenSnapshot): Boolean {
        if (findFightButton(screen) != null || screen.hasWord("LUTAR", "REPETIR")) return false
        if (screen.teamSlots.size == 3 && screen.teamSlots.all { it == TeamSlotState.DEAD }) return true
        return screen.hasWord("EQUIPE", xRange = 0.28f..0.55f, yRange = 0.75f..0.92f) &&
            screen.hasWord("PARAR E RECEBER", "AUMENTO DE SAUDE", yRange = 0.72f..0.92f)
    }

    override fun matches(screen: ScreenSnapshot): Boolean {
        if (!isLobbyHeader(screen)) return false
        val deadTeam = isEntireTeamDead(screen)
        return if (aliveMode) !deadTeam else deadTeam
    }

    override fun decide(screen: ScreenSnapshot, state: BotRuntimeState, config: BotConfig): ScreenAction {
        val isDead = !aliveMode

        if (FlowPolicy.shouldStopAndCollect(state, config, isTeamDead = isDead)) {
            val collectBtn = screen.findWord("PARAR", "RECEBER", xRange = 0.65f..0.92f, yRange = 0.75f..0.92f)
            val point = collectBtn?.let { NormPoint(it.bounds.centerX, it.bounds.centerY) }
                ?: NormPoint(0.80f, 0.84f)
            return ScreenAction.Tap(
                point = point,
                label = "PARAR_E_RECEBER",
                reason = if (isDead) "Equipe eliminada sem reservas" else "Meta de lutas atingida"
            )
        }

        if (isDead && state.hasBackupTeamAvailable) {
            val teamBtn = screen.findWord("EQUIPE", xRange = 0.28f..0.55f, yRange = 0.75f..0.92f)
            val point = teamBtn?.let { NormPoint(it.bounds.centerX, it.bounds.centerY) }
                ?: NormPoint(0.41f, 0.84f)
            return ScreenAction.Tap(point, label = "EQUIPE", reason = "Abrir equipe para substituir time nocauteado")
        }

        if (aliveMode && state.needsEquipmentCheckInCycle && state.pendingEquipmentSlots.isNotEmpty()) {
            if ((screen.timestampMs - state.lastMenuTapAtMs) < 750L &&
                state.lastMenuTapLabel?.startsWith("OPEN_LOBBY_SLOT_") == true
            ) {
                return ScreenAction.Wait("Aguardando abrir detalhes do personagem", delayMs = 250L)
            }

            // LOBBY_SLOT_RETRY_GUARD
            val isDeadSlot = { idx: Int -> screen.teamSlots.getOrNull(idx) == TeamSlotState.DEAD }
            val skipStuckActive = state.lastMenuTapLabel == "OPEN_LOBBY_SLOT_${state.activeEquipmentSlot}" &&
                (screen.timestampMs - state.lastMenuTapAtMs) in 750L..3500L &&
                state.pendingEquipmentSlots.size > 1
            val orderedCandidates = buildList {
                if (!skipStuckActive && state.activeEquipmentSlot in state.pendingEquipmentSlots && !isDeadSlot(state.activeEquipmentSlot)) {
                    add(state.activeEquipmentSlot)
                }
                for (idx in state.pendingEquipmentSlots) {
                    if (idx !in this && !isDeadSlot(idx)) add(idx)
                }
            }
            val nextSlot = orderedCandidates.firstOrNull()
            if (nextSlot != null) {
                val targetX = LOBBY_CARD_X.getOrElse(nextSlot) { 0.130f }
                val targetY = screen.findWord("LUTAR", "REPETIR", xRange = 0.45f..0.78f, yRange = 0.30f..0.65f)
                    ?.let { (it.bounds.centerY + 0.01f).coerceIn(0.42f, 0.56f) }
                    ?: LOBBY_CARD_Y
                return ScreenAction.Tap(
                    point = NormPoint(targetX, targetY),
                    label = "OPEN_LOBBY_SLOT_$nextSlot",
                    reason = "Abrir detalhes do personagem ${nextSlot + 1} para equipar",
                    postDelayMs = 900L
                )
            }
        }

        val fightBtn = findFightButton(screen)
        val fightPoint = fightBtn?.let { NormPoint(it.bounds.centerX, it.bounds.centerY) }
            ?: NormPoint(0.60f, 0.47f)
        return ScreenAction.Tap(fightPoint, label = "LUTAR", reason = "Iniciar luta #${state.fightsStarted + 1}")
    }
}
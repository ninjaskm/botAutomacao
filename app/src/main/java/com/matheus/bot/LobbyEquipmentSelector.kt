package com.matheus.bot

object LobbyEquipmentSelector {
    val LOBBY_CARD_X = listOf(0.130f, 0.285f, 0.440f)
    const val LOBBY_CARD_Y = 0.480f

    fun nextActionIfNeeded(screen: ScreenSnapshot, state: BotRuntimeState): ScreenAction? {
        if (!state.needsEquipmentCheckInCycle || state.pendingEquipmentSlots.isEmpty()) return null

        if ((screen.timestampMs - state.lastMenuTapAtMs) < 750L &&
            state.lastMenuTapLabel?.startsWith("OPEN_LOBBY_SLOT_") == true
        ) {
            return ScreenAction.Wait("Aguardando abrir detalhes do personagem", delayMs = 250L)
        }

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

        val nextSlot = orderedCandidates.firstOrNull() ?: return null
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
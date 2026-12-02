package com.matheus.bot

object LobbyEquipmentSelector {
    val LOBBY_CARD_X = listOf(0.130f, 0.285f, 0.440f)
    const val LOBBY_CARD_Y = 0.480f

    fun nextActionIfNeeded(screen: ScreenSnapshot, state: BotRuntimeState, config: BotConfig): ScreenAction? {
        if (!state.needsEquipmentCheckInCycle || state.pendingEquipmentSlots.isEmpty()) return null

        if ((screen.timestampMs - state.lastMenuTapAtMs) < 750L &&
            state.lastMenuTapLabel?.startsWith("OPEN_LOBBY_SLOT_") == true
        ) {
            return ScreenAction.Wait("Aguardando abrir detalhes do personagem", delayMs = 250L)
        }

        val valid = config.validated()
        val teamGears = if (state.usingBackupTeam) valid.team2GearSpecs() else valid.team1GearSpecs()
        val hasAnyConfiguredGear = teamGears.any { slot -> slot.any { it.isNotBlank() } }

        val isSlotSkippable = { idx: Int ->
            val slotState = screen.teamSlots.getOrNull(idx)
            val isDeadOrEmpty = slotState == TeamSlotState.DEAD || slotState == TeamSlotState.EMPTY
            val slotHasNoConfiguredGear = hasAnyConfiguredGear &&
                teamGears.getOrNull(idx).orEmpty().all { it.isBlank() }
            isDeadOrEmpty || slotHasNoConfiguredGear
        }

        val skipStuckActive = state.lastMenuTapLabel == "OPEN_LOBBY_SLOT_${state.activeEquipmentSlot}" &&
            (screen.timestampMs - state.lastMenuTapAtMs) in 750L..3500L &&
            state.pendingEquipmentSlots.size > 1

        val orderedCandidates = buildList {
            if (!skipStuckActive && state.activeEquipmentSlot in state.pendingEquipmentSlots && !isSlotSkippable(state.activeEquipmentSlot)) {
                add(state.activeEquipmentSlot)
            }
            for (idx in state.pendingEquipmentSlots) {
                if (idx !in this && !isSlotSkippable(idx)) add(idx)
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

package com.matheus.bot

class Brain(
    private val classifier: ScreenClassifier = ScreenClassifier.createDefault()
) {
    var state: BotRuntimeState = BotRuntimeState()
        private set

    fun resetForNewCycle(nowMs: Long) {
        BotTraceLogger.clear()
        PowerPolicy.attemptGuard.reset()
        com.matheus.bot.screens.CharacterDetailScreen.resetCounters()
        com.matheus.bot.screens.EquipmentScreen.resetCounters()
        com.matheus.bot.screens.ReplacementScreen.resetVotes()
        com.matheus.bot.screens.JokerLastLaughScreen.resetCounters()
        com.matheus.bot.screens.RouletteScreen.resetCounters()
        state = BotRuntimeState(
            idleMarkAtMs = nowMs,
            needsEquipmentCheckInCycle = false,
            pendingEquipmentSlots = emptyList(),
            activeEquipmentSlot = -1,
            usingBackupTeam = false,
            equipmentVisitedInCurrentDetail = false,
            lastDraggedCardIndex = -1,
            sameCardDragAttempts = 0,
            rosterSkipOffset = 0,
            statusMessage = "Em execucao"
        )
    }

    fun step(screen: ScreenSnapshot, config: BotConfig): ScreenAction {
        val validConfig = config.validated()
        val module = classifier.classify(screen)

        if (module.id != Sc.ZONA_FANTASMA && state.ghostZoneSwipedThisEntry) {
            state = state.copy(ghostZoneSwipedThisEntry = false)
        }
        if (module.id != Sc.DETALHE && module.id != Sc.EQUIPAMENTO && module.id != Sc.DESCONHECIDA && state.equipmentVisitedInCurrentDetail) {
            state = state.copy(equipmentVisitedInCurrentDetail = false)
        }
        if (module.id == Sc.LOBBY_VIVO || module.id == Sc.LOBBY_MORTO) {
            state = LobbyFightParser.syncFromLobby(screen, state)
        }

        syncRosterDragProgress(module.id, screen)

        if (state.stopRequestedAfterCollect &&
            (module.id == Sc.LOBBY_VIVO || module.id == Sc.LOBBY_MORTO || module.id == Sc.HOME)
        ) {
            state = state.copy(
                stopRequestedAfterCollect = false,
                isCycleFinished = true,
                statusMessage = FlowPolicy.CYCLE_FINISHED_MESSAGE
            )
            return ScreenAction.Stop(
                uiMessage = FlowPolicy.CYCLE_FINISHED_MESSAGE,
                reason = "Ciclo encerrado apos coleta de recompensas"
            )
        }

        val effectiveModule = CombatTracking.resolveEffectiveModule(module, screen, state, classifier)
        state = CombatTracking.updateState(effectiveModule.id, screen, state)

        if ((module.id == Sc.DETALHE || module.id == Sc.EQUIPAMENTO) &&
            state.activeEquipmentSlot >= 0 &&
            state.activeEquipmentSlot in state.pendingEquipmentSlots
        ) {
            state = state.copy(
                pendingEquipmentSlots = state.pendingEquipmentSlots.filterNot { it == state.activeEquipmentSlot }
            )
        }
        if (effectiveModule.id == Sc.EQUIPAMENTO && !state.equipmentVisitedInCurrentDetail) {
            state = state.copy(equipmentVisitedInCurrentDetail = true)
        }

        val action = effectiveModule.decide(screen, state, validConfig)
        BotTraceLogger.logStep(module.id, effectiveModule.id, screen, state, action)
        state = state.applyAction(effectiveModule.id, action, screen.timestampMs, validConfig)
        return action
    }

    private fun syncRosterDragProgress(screenId: Sc, screen: ScreenSnapshot) {
        val isTeamEdit = screenId == Sc.EQUIPE_VAZIA || screenId == Sc.SUBSTITUICOES
        val aliveSlotsNow = screen.teamSlots.count { it == TeamSlotState.ALIVE }
        val slotJustFilled = isTeamEdit &&
            state.lastDraggedCardIndex >= 0 &&
            aliveSlotsNow > state.lastDraggedCardIndex

        if (slotJustFilled || (!isTeamEdit && (state.rosterSkipOffset != 0 || state.sameCardDragAttempts != 0))) {
            state = state.copy(
                lastDraggedCardIndex = if (isTeamEdit) aliveSlotsNow else -1,
                sameCardDragAttempts = 0,
                rosterSkipOffset = 0
            )
        } else if (isTeamEdit && state.lastDraggedCardIndex != aliveSlotsNow) {
            state = state.copy(lastDraggedCardIndex = aliveSlotsNow)
        }
    }
}
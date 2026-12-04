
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
        com.matheus.bot.screens.RouletteScreen.resetCounters()
        state = BotRuntimeState(
            idleMarkAtMs = nowMs,
            needsEquipmentCheckInCycle = true,
            pendingEquipmentSlots = listOf(0, 1, 2),
            activeEquipmentSlot = -1,
            usingBackupTeam = false,
            equipmentVisitedInCurrentDetail = false,
            lastDraggedCardIndex = -1,
            sameCardDragAttempts = 0,
            rosterSkipOffset = 0,
            statusMessage = "Em execucao"
        )
    }

    fun notifyPowerTriggered(powerIndex: Int, nowMs: Long) {
        // Disparou: destrava a carga desse poder para nao tentar de
        // novo no proximo ciclo com a leitura velha.
        val idx = powerIndex - 1
        val clearedLatch = state.latchedPower.mapIndexed { i, v -> if (i == idx) 0f else v }
        val clearedStreak = state.latchZeroStreak.mapIndexed { i, v -> if (i == idx) 0 else v }
        state = state.copy(
            lastGestureAtMs = nowMs,
            evWindowUntilMs = nowMs + PowerPolicy.EV_WINDOW_DURATION_MS,
            lastPower2AtMs = if (powerIndex == 2) nowMs else state.lastPower2AtMs,
            latchedPower = clearedLatch,
            latchZeroStreak = clearedStreak,
            statusMessage = "Poder $powerIndex ativado"
        )
    }

    // Tap de poder executado: arma a checagem de dreno. No proximo
    // passo de combate o decidePoder confere se a barra desse poder
    // drenou (leitura crua, sem trava) e registra TAP_SEM_DRENO se
    // continuar carregada. So marca — nao muda trava, regra nem guarda.
    fun markPowerTapped(powerIndex: Int) {
        if (powerIndex in 1..3) {
            state = state.copy(pendingDrainCheckPower = powerIndex)
        }
    }

    fun step(screen: ScreenSnapshot, config: BotConfig): ScreenAction {
        val validConfig = config.validated()
        val module = classifier.classify(screen)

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

        // O slot so sai da lista de pendentes na saida CONFIRMADA do
        // equipar (EQUIP_CONCLUIR_VOLTAR, em StateTransitions). Antes
        // sair so por entrar na tela marcava como feito mesmo sem o
        // gear equipado, e o personagem ia lutar sem equipamento.
        if (effectiveModule.id == Sc.EQUIPAMENTO && !state.equipmentVisitedInCurrentDetail) {
            state = state.copy(equipmentVisitedInCurrentDetail = true)
        }

        val action = effectiveModule.decide(screen, state, validConfig)
        // Consumo da checagem de dreno: o decide do combate ja viu o
        // quadro deste passo (e registrou TAP_SEM_DRENO se a barra nao
        // drenou). Limpa para a checagem valer so o passo seguinte ao
        // tap. Fora do combate nao consome: o proximo passo de combate
        // ainda vai conferir. Se o decide voltou antes (minigame,
        // vitoria) sem linha de poder, a checagem cai sem registrar —
        // o tap que gerou minigame drenou por definicao.
        if (effectiveModule.id == Sc.COMBATE && state.pendingDrainCheckPower >= 0) {
            state = state.copy(pendingDrainCheckPower = -1)
        }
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


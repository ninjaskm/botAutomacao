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
        // Sincroniza numero real da luta exibido no lobby ("LUTA DE SOBREVIVENTE N")
        if (module.id == Sc.LOBBY_VIVO || module.id == Sc.LOBBY_MORTO) {
            val fightHeader = screen.words.firstOrNull {
                it.bounds.centerY in 0.0f..0.18f && it.normalized.contains("LUTA DE")
            }
            val parsedFightNum = fightHeader?.normalized
                ?.let { Regex("SOBREVIVENTE\\s*(\\d+)").find(it)?.groupValues?.getOrNull(1)?.toIntOrNull()
                    ?: Regex("(\\d+)").find(it)?.groupValues?.getOrNull(1)?.toIntOrNull() }
            if (parsedFightNum != null && parsedFightNum >= 1) {
                val completedFights = (parsedFightNum - 1).coerceAtLeast(0)
                // Atualiza se avancou no jogo OU se uma nova run comecou na luta 1 enquanto o bot estava preso em luta antiga
                if (completedFights > state.fightsStarted || (parsedFightNum == 1 && state.fightsStarted > 1)) {
                    state = state.copy(
                        fightsStarted = completedFights,
                        hasBackupTeamAvailable = if (parsedFightNum == 1) true else state.hasBackupTeamAvailable,
                        usingBackupTeam = if (parsedFightNum == 1) false else state.usingBackupTeam
                    )
                }
            }
        }

        val aliveSlotsNow = screen.teamSlots.count { it == TeamSlotState.ALIVE }
        val slotJustFilled = (module.id == Sc.EQUIPE_VAZIA || module.id == Sc.SUBSTITUICOES) &&
            state.lastDraggedCardIndex >= 0 &&
            aliveSlotsNow > state.lastDraggedCardIndex

        if (slotJustFilled || (module.id != Sc.EQUIPE_VAZIA && module.id != Sc.SUBSTITUICOES &&
            (state.rosterSkipOffset != 0 || state.sameCardDragAttempts != 0))
        ) {
            state = state.copy(
                lastDraggedCardIndex = if (module.id == Sc.EQUIPE_VAZIA || module.id == Sc.SUBSTITUICOES) aliveSlotsNow else -1,
                sameCardDragAttempts = 0,
                rosterSkipOffset = 0
            )
        } else if ((module.id == Sc.EQUIPE_VAZIA || module.id == Sc.SUBSTITUICOES) && state.lastDraggedCardIndex != aliveSlotsNow) {
            state = state.copy(lastDraggedCardIndex = aliveSlotsNow)
        }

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

        val hasPostCombatWord = screen.hasWord(
            "VITORIA", "DERROTA", "GANHOU", "AVANCAR", "CONTINUAR",
            "RECEBER", "COLETAR", "FECHAR", "SOBREVIVENTE",
            "PARTIDA", "LAST", "ZONA FANTASMA", "VOLTAR"
        )
        val inCombatGraceWindow = module.id == Sc.DESCONHECIDA &&
            !hasPostCombatWord &&
            state.lastCombatSeenAtMs > 0L &&
            (screen.timestampMs - state.lastCombatSeenAtMs) <= 3000L

        val effectiveModule = if (inCombatGraceWindow) {
            classifier.getById(Sc.COMBATE)
        } else {
            module
        }

        if (effectiveModule.id == Sc.COMBATE) {
            if (state.combatStartedAtMs == 0L) {
                PowerPolicy.attemptGuard.reset()
            }
            val started = if (state.combatStartedAtMs == 0L) screen.timestampMs else state.combatStartedAtMs
            val seenAt = if (screen.isCombatHudDetected || screen.detectedMiniGame != MiniGameKind.NONE) {
                screen.timestampMs
            } else {
                state.lastCombatSeenAtMs
            }
            state = state.copy(
                combatStartedAtMs = started,
                lastCombatSeenAtMs = seenAt,
                needsEquipmentCheckInCycle = false,
                pendingEquipmentSlots = emptyList()
            )
        } else if (effectiveModule.id != Sc.DESCONHECIDA && (state.combatStartedAtMs != 0L || state.lastCombatSeenAtMs != 0L)) {
            state = state.copy(
                combatStartedAtMs = 0L,
                lastCombatSeenAtMs = 0L
            )
        }
        // CONSUME_SLOT_ON_DETAIL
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
        applyStateTransitions(effectiveModule.id, action, screen.timestampMs, validConfig)
        return action
    }

    private fun applyStateTransitions(
        screenId: Sc,
        action: ScreenAction,
        nowMs: Long,
        config: BotConfig
    ) {
        when (action) {
            is ScreenAction.Tap -> {
                var nextFights = state.fightsStarted
                var nextStopRequested = state.stopRequestedAfterCollect
                var nextBackup = state.hasBackupTeamAvailable
                var nextNeedsEquip = state.needsEquipmentCheckInCycle
                var nextPendingSlots = state.pendingEquipmentSlots
                var nextActiveEquipSlot = state.activeEquipmentSlot
                var nextUsingBackup = state.usingBackupTeam
                var nextEquipVisited = state.equipmentVisitedInCurrentDetail

                if (action.label.startsWith("OPEN_LOBBY_SLOT_")) {
                    val slotIdx = action.label.removePrefix("OPEN_LOBBY_SLOT_").toIntOrNull()
                    if (slotIdx != null) {
                        // aguardando confirmar entrada em DETALHE/EQUIPAMENTO para remover slotIdx
                        nextActiveEquipSlot = slotIdx
                        nextNeedsEquip = true
                        nextEquipVisited = false
                    }
                }
                if (action.label == "LUTAR" || action.label == "BATALHA_LUTAR") {
                    val isDuplicateFightTap = (state.lastMenuTapLabel == "LUTAR" || state.lastMenuTapLabel == "BATALHA_LUTAR") &&
                        (nowMs - state.lastMenuTapAtMs) < 9000L
                    if (screenId == Sc.LOBBY_VIVO && !isDuplicateFightTap) {
                        nextFights += 1
                    }
                }
                if (action.label == "PARAR_E_RECEBER") {
                    nextStopRequested = true
                    nextNeedsEquip = false
                    nextPendingSlots = emptyList()
                }
                if (action.label == "EQUIPE" && screenId == Sc.LOBBY_MORTO) {
                    nextUsingBackup = true
                }
                if (action.label == "CANCELAR_SUBSTITUICOES") {
                    nextBackup = false
                }
                if (action.label == "CONFIRMAR_EQUIPE") {
                    if (screenId == Sc.SUBSTITUICOES) {
                        nextBackup = false
                        nextUsingBackup = true
                    }
                    nextNeedsEquip = true
                    nextPendingSlots = listOf(0, 1, 2)
                    nextActiveEquipSlot = -1
                    nextEquipVisited = false
                }


                state = state.copy(
                    fightsStarted = nextFights,
                    stopRequestedAfterCollect = nextStopRequested,
                    hasBackupTeamAvailable = nextBackup,
                    needsEquipmentCheckInCycle = nextNeedsEquip,
                    pendingEquipmentSlots = nextPendingSlots,
                    activeEquipmentSlot = nextActiveEquipSlot,
                    usingBackupTeam = nextUsingBackup,
                    equipmentVisitedInCurrentDetail = nextEquipVisited,
                    lastGestureAtMs = nowMs,
                    lastMenuTapLabel = action.label,
                    lastMenuTapAtMs = nowMs,
                    statusMessage = "${screenId.name}: ${action.reason}"
                )
            }
            is ScreenAction.Swipe -> {
                val isSweep = screenId == Sc.EQUIPE_VAZIA || screenId == Sc.SUBSTITUICOES || screenId == Sc.EQUIPAMENTO
                val phaseSec = if (screenId == Sc.EQUIPAMENTO) config.equipmentPhaseSec else config.phaseSec
                val phaseElapsed = nowMs - state.sweepPhaseStartedAtMs
                val invert = isSweep && state.sweepPhaseStartedAtMs > 0L && phaseElapsed >= phaseSec * 1000L

                val isHorizontalRosterScroll = (screenId == Sc.EQUIPE_VAZIA || screenId == Sc.SUBSTITUICOES) &&
                    kotlin.math.abs(action.start.y - action.end.y) < 0.05f
                val isVerticalCardDrag = (screenId == Sc.EQUIPE_VAZIA || screenId == Sc.SUBSTITUICOES) &&
                    (action.start.y - action.end.y) > 0.20f

                var nextAttempts = state.sameCardDragAttempts
                var nextSkip = state.rosterSkipOffset
                if (isHorizontalRosterScroll) {
                    nextAttempts = 0
                    nextSkip = 0
                } else if (isVerticalCardDrag) {
                    nextAttempts += 1
                    if (nextAttempts >= 3) {
                        nextAttempts = 0
                        nextSkip += 1
                    }
                }

                state = state.copy(
                    lastGestureAtMs = nowMs,
                    ghostZoneSwipedThisEntry = if (screenId == Sc.ZONA_FANTASMA) true else state.ghostZoneSwipedThisEntry,
                    sameCardDragAttempts = nextAttempts,
                    rosterSkipOffset = nextSkip,
                    sweepDirectionForward = if (invert) !state.sweepDirectionForward else state.sweepDirectionForward,
                    sweepPhaseStartedAtMs = if (isVerticalCardDrag || (isSweep && (state.sweepPhaseStartedAtMs == 0L || invert))) nowMs else state.sweepPhaseStartedAtMs,
                    statusMessage = "${screenId.name}: ${action.reason}"
                )
            }
            is ScreenAction.TriggerPower -> {
                state = state.copy(
                    lastGestureAtMs = nowMs,
                    evWindowUntilMs = nowMs + PowerPolicy.EV_WINDOW_DURATION_MS,
                    statusMessage = "Poder ${action.powerIndex} ativado"
                )
            }
            is ScreenAction.RunMiniGame -> {
                state = state.copy(
                    lastGestureAtMs = nowMs,
                    statusMessage = "Minigame ${action.hint.kind.name}"
                )
            }
            is ScreenAction.RunComboCycle -> {
                state = state.copy(
                    lastGestureAtMs = nowMs,
                    statusMessage = "Combate (luta #${state.fightsStarted})"
                )
            }
            is ScreenAction.Wait -> {
                state = state.copy(statusMessage = "${screenId.name}: ${action.reason}")
            }
            is ScreenAction.Stop -> {
                state = state.copy(
                    isCycleFinished = true,
                    statusMessage = action.uiMessage
                )
            }
        }
    }

    fun debugSnapshot(lastScreen: Sc, lastAction: ScreenAction, isPaused: Boolean): BrainDebugSnapshot {
        return BrainDebugSnapshot(
            currentScreen = lastScreen,
            actionSummary = lastAction::class.simpleName ?: "None",
            fightsStarted = state.fightsStarted,
            isPaused = isPaused,
            statusMessage = state.statusMessage
        )
    }
}
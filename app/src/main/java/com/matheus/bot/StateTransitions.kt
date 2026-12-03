
package com.matheus.bot

import kotlin.math.abs

fun BotRuntimeState.applyAction(
    screenId: Sc,
    action: ScreenAction,
    nowMs: Long,
    config: BotConfig
): BotRuntimeState = when (action) {
    is ScreenAction.Tap -> afterTap(screenId, action, nowMs, config)
    is ScreenAction.Swipe -> afterSwipe(screenId, action, nowMs, config)
    is ScreenAction.TriggerPower -> copy(
        lastGestureAtMs = nowMs,
        evWindowUntilMs = nowMs + PowerPolicy.EV_WINDOW_DURATION_MS,
        lastPower2AtMs = if (action.powerIndex == 2) nowMs else lastPower2AtMs,
        statusMessage = "Poder ${action.powerIndex} ativado"
    )
    is ScreenAction.RunMiniGame -> copy(
        lastGestureAtMs = nowMs,
        statusMessage = "Minigame ${action.hint.kind.name}"
    )
    is ScreenAction.RunComboCycle -> copy(
        lastGestureAtMs = nowMs,
        statusMessage = "Combate (luta #$fightsStarted)"
    )
    is ScreenAction.Wait -> copy(statusMessage = "${screenId.name}: ${action.reason}")
    is ScreenAction.Stop -> copy(
        isCycleFinished = true,
        statusMessage = action.uiMessage
    )
}

fun BotRuntimeState.afterTap(
    screenId: Sc,
    action: ScreenAction.Tap,
    nowMs: Long,
    config: BotConfig
): BotRuntimeState {
    var nextFights = fightsStarted
    var nextStopRequested = stopRequestedAfterCollect
    var nextBackup = hasBackupTeamAvailable
    var nextNeedsEquip = needsEquipmentCheckInCycle
    var nextPendingSlots = pendingEquipmentSlots
    var nextGiveUps = equipmentGiveUps
    var nextActiveEquipSlot = activeEquipmentSlot
    var nextUsingBackup = usingBackupTeam
    var nextEquipVisited = equipmentVisitedInCurrentDetail

    if (action.label.startsWith("OPEN_LOBBY_SLOT_")) {
        val slotIdx = action.label.removePrefix("OPEN_LOBBY_SLOT_").toIntOrNull()
        if (slotIdx != null) {
            nextActiveEquipSlot = slotIdx
            nextNeedsEquip = true
            nextEquipVisited = false
        }
    }
    if (action.label == "LUTAR" || action.label == "BATALHA_LUTAR") {
        val isDuplicateFightTap = (lastMenuTapLabel == "LUTAR" || lastMenuTapLabel == "BATALHA_LUTAR") &&
            (nowMs - lastMenuTapAtMs) < 9000L
        if (screenId == Sc.LOBBY_VIVO && !isDuplicateFightTap) {
            nextFights += 1
        }
    }
    if (action.label == "PARAR_E_RECEBER") {
        nextStopRequested = true
        nextNeedsEquip = false
        nextPendingSlots = emptyList()
    }
    if (action.label == "DETALHE_VOLTAR") {
        nextPendingSlots = nextPendingSlots.filterNot { it == activeEquipmentSlot }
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
        nextGiveUps = emptyList()
        nextActiveEquipSlot = -1
        nextEquipVisited = false
    }
    if (action.label == "EQUIP_CONCLUIR_VOLTAR" && activeEquipmentSlot >= 0) {
        // Confirmado: todos os equipamentos desejados estao no personagem.
        // So aqui o slot sai da lista de pendentes.
        nextPendingSlots = nextPendingSlots.filterNot { it == activeEquipmentSlot }
        nextGiveUps = nextGiveUps.filterNot { it == activeEquipmentSlot }
        if (nextPendingSlots.isEmpty()) nextNeedsEquip = false
    }
    if (action.label == "EQUIP_VOLTAR" && activeEquipmentSlot >= 0) {
        // Saida sem confirmacao. Sem gear configurado para esse slot nao
        // ha nada para confirmar: marca como feito. Com gear configurado
        // e nao equipado, procura de novo (uma visita a mais); na segunda
        // desistência tira da lista para nao travar o ciclo.
        val valid = config.validated()
        val gears = if (nextUsingBackup) valid.team2GearSpecs() else valid.team1GearSpecs()
        val hasGear = gears.getOrNull(activeEquipmentSlot).orEmpty().any { it.isNotBlank() }
        if (!hasGear || activeEquipmentSlot in nextGiveUps) {
            nextPendingSlots = nextPendingSlots.filterNot { it == activeEquipmentSlot }
            nextGiveUps = nextGiveUps.filterNot { it == activeEquipmentSlot }
            if (nextPendingSlots.isEmpty()) nextNeedsEquip = false
        } else {
            nextGiveUps = nextGiveUps + activeEquipmentSlot
        }
    }

    return copy(
        fightsStarted = nextFights,
        stopRequestedAfterCollect = nextStopRequested,
        hasBackupTeamAvailable = nextBackup,
        needsEquipmentCheckInCycle = nextNeedsEquip,
        pendingEquipmentSlots = nextPendingSlots,
        equipmentGiveUps = nextGiveUps,
        activeEquipmentSlot = nextActiveEquipSlot,
        usingBackupTeam = nextUsingBackup,
        equipmentVisitedInCurrentDetail = nextEquipVisited,
        lastGestureAtMs = nowMs,
        lastMenuTapLabel = action.label,
        lastMenuTapAtMs = nowMs,
        statusMessage = "${screenId.name}: ${action.reason}"
    )
}

fun BotRuntimeState.afterSwipe(
    screenId: Sc,
    action: ScreenAction.Swipe,
    nowMs: Long,
    config: BotConfig
): BotRuntimeState {
    val isSweep = screenId == Sc.EQUIPE_VAZIA || screenId == Sc.SUBSTITUICOES || screenId == Sc.EQUIPAMENTO
    val phaseSec = if (screenId == Sc.EQUIPAMENTO) config.equipmentPhaseSec else config.phaseSec
    val phaseElapsed = nowMs - sweepPhaseStartedAtMs
    val invert = isSweep && sweepPhaseStartedAtMs > 0L && phaseElapsed >= phaseSec * 1000L

    val isHorizontalRosterScroll = (screenId == Sc.EQUIPE_VAZIA || screenId == Sc.SUBSTITUICOES) &&
        abs(action.start.y - action.end.y) < 0.05f
    val isVerticalCardDrag = (screenId == Sc.EQUIPE_VAZIA || screenId == Sc.SUBSTITUICOES) &&
        (action.start.y - action.end.y) > 0.20f

    var nextAttempts = sameCardDragAttempts
    var nextSkip = rosterSkipOffset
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

    return copy(
        lastGestureAtMs = nowMs,
        ghostZoneSwipedThisEntry = (screenId == Sc.ZONA_FANTASMA) || ghostZoneSwipedThisEntry,
        sameCardDragAttempts = nextAttempts,
        rosterSkipOffset = nextSkip,
        sweepDirectionForward = if (invert) !sweepDirectionForward else sweepDirectionForward,
        sweepPhaseStartedAtMs = if (isVerticalCardDrag || (isSweep && (sweepPhaseStartedAtMs == 0L || invert))) nowMs else sweepPhaseStartedAtMs,
        statusMessage = "${screenId.name}: ${action.reason}"
    )
}


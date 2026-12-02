package com.matheus.bot

object CombatTracking {
    private const val GRACE_WINDOW_MS = 2200L

    fun resolveEffectiveModule(
        detectedModule: ScreenModule,
        screen: ScreenSnapshot,
        state: BotRuntimeState,
        classifier: ScreenClassifier
    ): ScreenModule {
        val hasPostCombatWord = screen.hasWord(
            "VITORIA", "DERROTA", "GANHOU", "AVANCAR", "CONTINUAR",
            "RECEBER", "COLETAR", "FECHAR", "SOBREVIVENTE",
            "PARTIDA", "LAST", "ZONA FANTASMA", "VOLTAR",
            "PROXIMA", "RECOMPENSA", "CREDITOS", "RODADA", "NOCAUTE", "FIM DE JOGO"
        )
        val inGraceWindow = detectedModule.id == Sc.DESCONHECIDA &&
            !hasPostCombatWord &&
            state.lastCombatSeenAtMs > 0L &&
            (screen.timestampMs - state.lastCombatSeenAtMs) <= GRACE_WINDOW_MS

        return if (inGraceWindow) classifier.getById(Sc.COMBATE) else detectedModule
    }

    fun updateState(
        effectiveScreenId: Sc,
        screen: ScreenSnapshot,
        state: BotRuntimeState
    ): BotRuntimeState {
        return if (effectiveScreenId == Sc.COMBATE) {
            if (state.combatStartedAtMs == 0L) {
                PowerPolicy.attemptGuard.reset()
            }
            val started = if (state.combatStartedAtMs == 0L) screen.timestampMs else state.combatStartedAtMs
            val seenAt = if (screen.isCombatHudDetected || screen.detectedMiniGame != MiniGameKind.NONE) {
                screen.timestampMs
            } else {
                state.lastCombatSeenAtMs
            }
            state.copy(
                combatStartedAtMs = started,
                lastCombatSeenAtMs = seenAt,
                needsEquipmentCheckInCycle = false,
                pendingEquipmentSlots = emptyList()
            )
        } else if (effectiveScreenId != Sc.DESCONHECIDA && (state.combatStartedAtMs != 0L || state.lastCombatSeenAtMs != 0L)) {
            state.copy(
                combatStartedAtMs = 0L,
                lastCombatSeenAtMs = 0L
            )
        } else {
            state
        }
    }
}
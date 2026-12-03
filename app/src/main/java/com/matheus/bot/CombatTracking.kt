
package com.matheus.bot

object CombatTracking {
    // Janela de graca: o HUD some por ate ~11 s no meio da luta
    // (intro, cinematica de especial) e o jogo continua em combate
    // (OCR mostra 2X, X1, TEMPO, DANO). Antes eram 2200 ms e o bot
    // ficava parado esperando como DESCONHECIDA no meio da luta.
    private const val GRACE_WINDOW_MS = 12000L

    private val POST_COMBAT_WORDS = arrayOf(
        "VITORIA", "DERROTA", "GANHOU", "AVANCAR", "CONTINUAR",
        "RECEBER", "COLETAR", "FECHAR", "SOBREVIVENTE",
        "PARTIDA", "VOLTAR",
        "PROXIMA", "RECOMPENSA", "CREDITOS", "RODADA", "NOCAUTE", "FIM DE JOGO"
    )

    fun resolveEffectiveModule(
        detectedModule: ScreenModule,
        screen: ScreenSnapshot,
        state: BotRuntimeState,
        classifier: ScreenClassifier
    ): ScreenModule {
        val hasPostCombatWord = screen.hasWord(*POST_COMBAT_WORDS)
        val lastSeenMs = if (state.lastCombatSeenAtMs > 0L) state.lastCombatSeenAtMs else state.combatStartedAtMs
        val inGraceWindow = lastSeenMs > 0L &&
            !hasPostCombatWord &&
            (screen.timestampMs - lastSeenMs) <= GRACE_WINDOW_MS

        return if (inGraceWindow) classifier.getById(Sc.COMBATE) else detectedModule
    }

    fun updateState(
        effectiveScreenId: Sc,
        screen: ScreenSnapshot,
        state: BotRuntimeState
    ): BotRuntimeState {
        if (effectiveScreenId == Sc.COMBATE) {
            if (state.combatStartedAtMs == 0L) {
                PowerPolicy.attemptGuard.reset()
            }
            val started = if (state.combatStartedAtMs == 0L) screen.timestampMs else state.combatStartedAtMs
            val seenAt = if (screen.isCombatHudDetected || screen.detectedMiniGame != MiniGameKind.NONE) {
                screen.timestampMs
            } else {
                state.lastCombatSeenAtMs
            }
            return state.copy(
                combatStartedAtMs = started,
                lastCombatSeenAtMs = seenAt
            )
        }

        val inCombat = state.combatStartedAtMs != 0L || state.lastCombatSeenAtMs != 0L
        if (!inCombat) return state

        val confirmedEnd = effectiveScreenId == Sc.LOBBY_VIVO ||
            effectiveScreenId == Sc.LOBBY_MORTO ||
            effectiveScreenId == Sc.HOME ||
            effectiveScreenId == Sc.AVANCAR ||
            effectiveScreenId == Sc.CONTINUAR ||
            effectiveScreenId == Sc.FECHAR ||
            effectiveScreenId == Sc.BATALHA_LUTAR ||
            screen.hasWord(*POST_COMBAT_WORDS)
        val lastSeenMs = if (state.lastCombatSeenAtMs > 0L) state.lastCombatSeenAtMs else state.combatStartedAtMs
        val graceExpired = (screen.timestampMs - lastSeenMs) > GRACE_WINDOW_MS
        if (!confirmedEnd && !graceExpired) return state

        // Fim de luta nao rearma o equipar: o equipar so volta quando
        // criar a equipe 1 ou 2 (reset do ciclo ou CONFIRMAR_EQUIPE).
        // Antes rearmava a cada luta e o bot conferia os equipamentos
        // toda vez antes de lutar.
        return state.copy(
            combatStartedAtMs = 0L,
            lastCombatSeenAtMs = 0L,
            lastPower2AtMs = 0L
        )
    }
}


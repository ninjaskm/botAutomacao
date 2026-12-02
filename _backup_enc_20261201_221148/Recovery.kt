package com.matheus.bot

import kotlin.math.max

/**
 * RN-03 e RN-08 da SPEC-003:
 * Confirmação em leituras seguidas e recuperação após 8 s parado sem nunca tocar no centro.
 */
class ConfirmationVotes(private val windowMs: Long = 2000L) {
    private var lastKey: String? = null
    private var lastTimestampMs: Long = -1L

    fun confirm(key: String, nowMs: Long): Boolean {
        val prevKey = lastKey
        val prevTs = lastTimestampMs
        lastKey = key
        lastTimestampMs = nowMs

        if (prevKey == null || prevKey != key) return false
        return (nowMs - prevTs) in 0..windowMs
    }

    fun reset() {
        lastKey = null
        lastTimestampMs = -1L
    }
}

object Recovery {
    const val IDLE_LIMIT_MS = 8000L

    private val SAFE_RECOVERY_KEYWORDS = arrayOf(
        "CONTINUAR", "AVANCAR", "FECHAR", "VOLTAR", "ACEITAR", "COLETAR", "RESGATAR"
    )

    fun shouldRecover(
        nowMs: Long,
        lastGestureAtMs: Long,
        idleMarkAtMs: Long,
        limitMs: Long = IDLE_LIMIT_MS
    ): Boolean {
        val lastActivity = max(lastGestureAtMs, idleMarkAtMs)
        return (nowMs - lastActivity) > limitMs
    }

    fun recover(screen: ScreenSnapshot): ScreenAction {
        val safeBtn = screen.findWord(*SAFE_RECOVERY_KEYWORDS, yRange = 0.40f..0.99f)
        if (safeBtn != null) {
            return ScreenAction.Tap(
                point = NormPoint(safeBtn.bounds.centerX, safeBtn.bounds.centerY),
                label = "RECOVER_${safeBtn.normalized}",
                reason = "Recuperação após ociosidade (>8s) via botão seguro"
            )
        }
        return ScreenAction.Wait(
            reason = "Tela desconhecida/parada sem botão seguro; aguardando sem tocar no centro",
            delayMs = 800L
        )
    }
}

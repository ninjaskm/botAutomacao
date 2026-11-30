package com.matheus.bot

/**
 * RN-05, RN-06 e RN-07 da SPEC-003 (calibrado com ultCarregadoAteO2.jpg):
 * - Poder 1: (0.355, 0.915)
 * - Poder 2: (0.240, 0.915)
 * - Poder 3: (0.125, 0.915)
 */
class PowerAttemptGuard(
    private val windowMs: Long = 1500L,
    private val blockDurationMs: Long = 1250L
) {
    private val attempts = ArrayDeque<Long>()
    private var blockedUntilMs: Long = 0L

    fun tryAllow(nowMs: Long): Boolean {
        if (nowMs < blockedUntilMs) return false
        while (attempts.isNotEmpty() && (nowMs - attempts.first()) > windowMs) {
            attempts.removeFirst()
        }
        if (attempts.size >= 2) {
            attempts.clear()
            blockedUntilMs = nowMs + blockDurationMs
            return false
        }
        attempts.addLast(nowMs)
        return true
    }

    fun reset() {
        attempts.clear()
        blockedUntilMs = 0L
    }
}

object PowerPolicy {
    const val EV_WINDOW_DURATION_MS = 5000L
    const val COMBO_PAUSE_AFTER_POWER_MS = 50L
    const val MINIGAME_EXECUTION_LIMIT_MS = 2300L

    val POWER_POINTS = mapOf(
        1 to NormPoint(0.345f, 0.915f),
        2 to NormPoint(0.215f, 0.915f),
        3 to NormPoint(0.085f, 0.915f)
    )

    fun selectReadyPower(
        screen: ScreenSnapshot,
        state: BotRuntimeState,
        config: BotConfig
    ): Pair<Int, NormPoint>? {
        val valid = config.validated()
        val threshold = valid.powerPct / 100f
        val elapsedSec = if (state.combatStartedAtMs > 0L) {
            (screen.timestampMs - state.combatStartedAtMs) / 1000L
        } else {
            Long.MAX_VALUE
        }

        val candidates = listOf(
            3 to valid.usePower3,
            2 to valid.usePower2,
            1 to (valid.usePower1 && elapsedSec >= valid.power1AfterSec)
        )

        for ((index, enabled) in candidates) {
            if (!enabled) continue
            val brightness = screen.powerBrightness.getOrNull(index - 1) ?: 0f
            if (brightness >= threshold) {
                val point = POWER_POINTS[index] ?: continue
                return index to point
            }
        }
        return null
    }
}

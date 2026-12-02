package com.matheus.bot

class PowerAttemptGuard(
    private val windowMs: Long = 2200L,
    private val blockDurationMs: Long = 700L
) {
    private val attempts = ArrayDeque<Long>()
    private var blockedUntilMs: Long = 0L

    fun tryAllow(nowMs: Long): Boolean {
        if (nowMs < blockedUntilMs) return false
        while (attempts.isNotEmpty() && (nowMs - attempts.first()) > windowMs) {
            attempts.removeFirst()
        }
        if (attempts.size >= 3) {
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
    const val POST_COMBO_POWER_DELAY_MS = 220L
    const val MINIGAME_POLL_INTERVAL_MS = 20L
    const val MINIGAME_EXECUTION_LIMIT_MS = 2600L

    val attemptGuard = PowerAttemptGuard()

    // 1 a direita, 2 no meio, 3 (Ult) a esquerda
    val POWER_POINTS = mapOf(
        1 to NormPoint(0.340f, 0.910f),
        2 to NormPoint(0.230f, 0.910f),
        3 to NormPoint(0.115f, 0.910f)
    )

    fun selectReadyPower(
        screen: ScreenSnapshot,
        state: BotRuntimeState,
        config: BotConfig
    ): Pair<Int, NormPoint>? {
        if (!screen.isCombatHudDetected || screen.detectedMiniGame != MiniGameKind.NONE) {
            return null
        }

        val elapsedMs = if (state.combatStartedAtMs > 0L) {
            (screen.timestampMs - state.combatStartedAtMs).coerceAtLeast(0L)
        } else {
            0L
        }

        return selectReadyPowerFromBrightness(screen.powerBrightness, elapsedMs, config)
    }

    fun selectReadyPowerFromBrightness(
        powerBrightness: FloatArray,
        elapsedMs: Long,
        config: BotConfig
    ): Pair<Int, NormPoint>? {
        val valid = config.validated()
        val threshold = valid.powerPct / 100f
        val resetCycleMs = valid.power1AfterSec * 2200L
        val effectiveMs = if (resetCycleMs > 0L) elapsedMs % resetCycleMs else elapsedMs
        val elapsedSec = effectiveMs / 1000L

        val b1 = powerBrightness.getOrNull(0) ?: 0f
        val b2 = powerBrightness.getOrNull(1) ?: 0f
        val b3 = powerBrightness.getOrNull(2) ?: 0f

        val p1Charged = b1 >= threshold
        val p2Charged = p1Charged && b2 >= threshold
        // Exige o limiar completo na 3a barra para nao tentar clicar na Ult antes de 100%
        val p3Charged = p2Charged && b3 >= threshold

        val candidates = listOf(
            Triple(3, valid.usePower3, p3Charged),
            Triple(2, valid.usePower2, p2Charged),
            Triple(1, valid.usePower1 && elapsedSec >= valid.power1AfterSec, p1Charged)
        )

        for ((index, enabled, charged) in candidates) {
            if (!enabled || !charged) continue
            val point = POWER_POINTS[index] ?: continue
            return index to point
        }
        return null
    }
}

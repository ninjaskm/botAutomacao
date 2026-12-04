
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
    const val EV_WINDOW_DURATION_MS = 500L
    const val POST_COMBO_POWER_DELAY_MS = 220L
    const val MINIGAME_POLL_INTERVAL_MS = 20L
    const val MINIGAME_EXECUTION_LIMIT_MS = 2600L
    const val LATE_POWER_AFTER_SEC = 30L

    val attemptGuard = PowerAttemptGuard()

    val POWER_POINTS = mapOf(
        // Ponto do toque no centro do emblema medido no print: P2 em
        // x 0.237 (era 0.232). P1 e P3 ja estavam no botao e nao mudam.
        1 to NormPoint(0.365f, 0.910f),
        2 to NormPoint(0.237f, 0.910f),
        3 to NormPoint(0.100f, 0.910f)
    )

    fun selectReadyPower(
        screen: ScreenSnapshot,
        state: BotRuntimeState,
        config: BotConfig
    ): Pair<Int, NormPoint>? {
        if (!screen.isCombatHudDetected || screen.detectedMiniGame != MiniGameKind.NONE) {
            return null
        }
        if (screen.timestampMs < state.evWindowUntilMs) {
            return null
        }

        // Relogio do P2: quanto tempo faz que o P2 nao dispara. O P3 e o
        // P1 so entram depois de 30 s SEM o P2. No inicio da luta o
        // relogio comeca junto com o combate (o P2 ainda nao disparou).
        val lastP2 = if (state.lastPower2AtMs > 0L) state.lastPower2AtMs else state.combatStartedAtMs
        val p2IdleMs = if (lastP2 > 0L) {
            (screen.timestampMs - lastP2).coerceAtLeast(0L)
        } else {
            0L
        }

        // Trava: vale o maior entre o print atual e o travado no
        // combate. O detector pisca no meio da luta; sem a trava um
        // P1 lido pronto num passo some no print pos-combo e o
        // especial morre. A regra dos 30 s nao muda: a trava so
        // segura a leitura, nao abre a janela antes.
        val brightness = effectiveBrightness(screen)
        for (i in 0..2) {
            brightness[i] = maxOf(brightness[i], state.latchedPower.getOrNull(i) ?: 0f)
        }
        return selectReadyPowerFromBrightness(brightness, p2IdleMs, config)
    }

    // Brilho efetivo: o pixel (0 ou 100) OU o numero lido pelo OCR na
    // ROI do botao. O OCR le o digito pela forma, sem depender da cor
    // — no relatorio ele leu o "2" em (0.24, 0.91) no meio da luta
    // enquanto nenhum teste de pixel via nada. Fora do combate o PWR
    // nao vale nada (nao tem botao de poder no lobby), entao o OCR
    // so conta aqui dentro, onde o HUD de combate ja foi confirmado.
    private fun effectiveBrightness(screen: ScreenSnapshot): FloatArray {
        val base = screen.powerBrightness
        val b = FloatArray(3) { base.getOrNull(it) ?: 0f }
        // ROIs dos digitos: P1 x 0.320-0.378, P2 x 0.202-0.262,
        // ult x 0.095-0.153, todas y 0.890-0.956.
        val rois = arrayOf(
            Triple("1", 0.320f to 0.378f, 0),
            Triple("2", 0.202f to 0.262f, 1),
            Triple("3", 0.095f to 0.153f, 2)
        )
        for (w in screen.words) {
            val cx = w.bounds.centerX
            val cy = w.bounds.centerY
            if (cy < 0.890f || cy > 0.956f) continue
            for ((digit, xr, idx) in rois) {
                if (w.normalized == digit && cx >= xr.first && cx <= xr.second) {
                    b[idx] = 1f
                }
            }
        }
        return b
    }

    fun selectReadyPowerFromBrightness(
        powerBrightness: FloatArray,
        p2IdleMs: Long,
        config: BotConfig
    ): Pair<Int, NormPoint>? {
        val valid = config.validated()
        val threshold = valid.powerPct / 100f
        val p2IdleSec = p2IdleMs / 1000L

        val b1 = powerBrightness.getOrNull(0) ?: 0f
        val b2 = powerBrightness.getOrNull(1) ?: 0f
        val b3 = powerBrightness.getOrNull(2) ?: 0f

        val p2Charged = b2 >= threshold
        val p3Charged = b3 >= threshold
        val p1Charged = b1 >= threshold
        val lateWindow = p2IdleSec >= LATE_POWER_AFTER_SEC

        val candidates = listOf(
            Triple(2, valid.usePower2, p2Charged),
            Triple(3, valid.usePower3 && lateWindow, p3Charged),
            Triple(1, valid.usePower1 && lateWindow, p1Charged)
        )

        for ((index, enabled, charged) in candidates) {
            if (!enabled || !charged) continue
            val point = POWER_POINTS[index] ?: continue
            return index to point
        }
        return null
    }
}


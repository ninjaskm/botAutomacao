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
    // Limiar de "carregado": o detector so devolve 0 ou 100 (pixel)
    // e 0 ou 1 (OCR), entao o limiar era inerte como configuracao
    // (qualquer valor de 1 a 100 dava o mesmo). Antes vinha da tela
    // (brilho minimo, padrao 55); agora e fixo, com o mesmo valor
    // efetivo de 55/100 = 0.55.
    const val CHARGED_THRESHOLD = 0.55f

    val attemptGuard = PowerAttemptGuard()

    val POWER_POINTS = mapOf(
        // Ponto do toque no centro do emblema medido no print.
        // P1 em x 0.344: circulo "1" medido 0.332-0.355 (centro 0.344)
        // na calibracao v2, frame ultCarregadoAteO2.jpg; o usuario mediu
        // 0.347 no print. Antes era 0.365 — 0.021 (~23 px numa tela de
        // 1080) a direita do centro, fora do circulo (raio ~0.0115, uns
        // 12 px): o tap caia ao lado do emblema, nao em cima. No
        // relatorio 5 o P1 foi lido 100 de novo no passo seguinte ao tap
        // em 6 de 31 taps — compativel com o tap errando o botao.
        // P2 em x 0.237: circulo "2" medido 0.222-0.247 (centro 0.235),
        // o tap esta a 0.002 do centro, dentro do circulo — nao muda.
        // P3 em x 0.100: sem medicao do "3" (nenhum frame com a ult
        // carregada existe) — nao mudar sem medir, pendente.
        1 to NormPoint(0.344f, 0.910f),
        2 to NormPoint(0.237f, 0.910f),
        3 to NormPoint(0.100f, 0.910f)
    )

    // Escolha do poder a partir do brilho ja efetivo (pixel + OCR +
    // trava). So decidePoder chama daqui: a regra dos 30 s, a trava e
    // a guarda vivem nela, nao aqui. Nao chamar direto de outro lugar
    // — a decisao sem o motivo nao aparece no relatorio.
    fun selectReadyPowerFromBrightness(
        powerBrightness: FloatArray,
        p2IdleMs: Long,
        config: BotConfig
    ): Pair<Int, NormPoint>? {
        val valid = config.validated()
        val threshold = CHARGED_THRESHOLD
        val p2IdleSec = p2IdleMs / 1000L

        val b1 = powerBrightness.getOrNull(0) ?: 0f
        val b2 = powerBrightness.getOrNull(1) ?: 0f
        val b3 = powerBrightness.getOrNull(2) ?: 0f

        val p2Charged = b2 >= threshold
        val p3Charged = b3 >= threshold
        val p1Charged = b1 >= threshold
        // Duas janelas: o P1 usa o atraso configurado na tela (padrao
        // 30 s, 0 = assim que carregar); o P3 continua com os 30 s
        // fixos. O relogio e o mesmo nos dois: tempo sem o P2.
        val p1Window = p2IdleSec >= valid.power1AfterSec.toLong()
        val p3Window = p2IdleSec >= LATE_POWER_AFTER_SEC

        val candidates = listOf(
            Triple(2, valid.usePower2, p2Charged),
            Triple(3, valid.usePower3 && p3Window, p3Charged),
            Triple(1, valid.usePower1 && p1Window, p1Charged)
        )

        for ((index, enabled, charged) in candidates) {
            if (!enabled || !charged) continue
            val point = POWER_POINTS[index] ?: continue
            return index to point
        }
        return null
    }
}

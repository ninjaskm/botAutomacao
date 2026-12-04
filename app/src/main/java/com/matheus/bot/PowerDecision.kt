package com.matheus.bot

// Motivo de cada decisao de poder. E o que o relatorio mostra quando
// o especial nao sai: antes so havia o PWR, sem dizer por que.
enum class PowerDecisionReason {
    SEM_HUD,
    EM_MINIGAME,
    JANELA_EV,
    JANELA_FECHADA,
    NADA_PRONTO,
    GUARDA_BLOQUEADA,
    DISPARA_P1,
    DISPARA_P2,
    DISPARA_P3,
    // O tap anterior nao drenou a barra: no passo seguinte ao tap o
    // poder continua lido como carregado na leitura crua (pixel + OCR,
    // sem trava). E o que o relatorio 5 mostrou em 6 de 31 taps de P1.
    TAP_SEM_DRENO
}

// Resultado da decisao de poder: o poder escolhido (ou null), o ponto
// do toque, o motivo, o brilho efetivo usado na decisao (pixel + OCR
// + trava) e o tempo sem P2. A guarda so e consultada quando ha poder
// pronto; guardAllowed null significa que ela nem foi consultada.
data class PowerDecision(
    val powerIndex: Int?,
    val point: NormPoint?,
    val reason: PowerDecisionReason,
    val effectiveBrightness: FloatArray,
    val p2IdleMs: Long,
    val guardAllowed: Boolean?
)

// A UNICA decisao de poder do bot. Pre-combo (CombatScreen.decide) e
// pos-combo (FloatingOverlayService) chamam esta funcao com o MESMO
// snapshot que decide — antes eram 3 lugares decidindo com 3 quadros
// diferentes, e so o primeiro aparecia no relatorio.
// Regra: P2 sempre que carregado; P3 so depois de 30 s sem o P2;
// P1 depois do atraso configurado na tela (padrao 30 s, 0 = assim
// que carregar), tambem sem o P2. P3 primeiro se pronto, senao P1.
// Ordem de tentativa [2,3,1].
// A funcao e pura, exceto pelo consumo da guarda: tryAllow registra a
// tentativa quando ha poder pronto. Nos testes, passe uma guarda nova.
fun decidePoder(
    screen: ScreenSnapshot,
    state: BotRuntimeState,
    config: BotConfig,
    guard: PowerAttemptGuard = PowerPolicy.attemptGuard
): PowerDecision {
    // Fail-fast: snapshot sem timestamp nao decide nada. Um timestamp
    // 0 ou negativo significa quadro invalido, nao "inicio do jogo".
    require(screen.timestampMs > 0L) { "decidePoder: snapshot sem timestamp" }
    val valid = config.validated()

    // Sem HUD ou com minigame nao ha decisao de poder. O PWR do log
    // aqui e o bruto do detector, sem OCR e sem trava: fora do combate
    // o PWR nao vale nada (nao tem botao de poder no lobby).
    if (screen.detectedMiniGame != MiniGameKind.NONE) {
        return PowerDecision(null, null, PowerDecisionReason.EM_MINIGAME, screen.powerBrightness.copyOf(), 0L, null)
    }
    if (!screen.isCombatHudDetected) {
        return PowerDecision(null, null, PowerDecisionReason.SEM_HUD, screen.powerBrightness.copyOf(), 0L, null)
    }
    if (screen.timestampMs < state.evWindowUntilMs) {
        return PowerDecision(null, null, PowerDecisionReason.JANELA_EV, screen.powerBrightness.copyOf(), 0L, null)
    }

    // Trava: vale o maior entre o print atual e o travado no combate.
    // O detector pisca no meio da luta; sem a trava um P1 lido pronto
    // num passo some no print pos-combo e o especial morre. A regra
    // dos 30 s nao muda: a trava so segura a leitura, nao abre a
    // janela antes.
    // Checagem de dreno: se um poder foi tapado no passo anterior, este
    // passo confere se a barra dele drenou. Usa a leitura CRUA (pixel +
    // OCR, sem trava): a trava pode segurar 100 mesmo com a barra vazia
    // — o tap pre-combo nao limpa a trava — e ai a checagem mentiria.
    // So vale neste passo: o consumo do pendente vive no Brain.step.
    // A acao nao muda (o bot ainda tenta o poder escolhido); so o
    // motivo da linha vira TAP_SEM_DRENO, para o relatorio provar se
    // os taps acertam ou nao.
    val threshold = PowerPolicy.CHARGED_THRESHOLD
    val rawBrightness = effectiveBrightness(screen)
    val pendingDrain = state.pendingDrainCheckPower
    val tapSemDreno = pendingDrain in 1..3 &&
        (rawBrightness.getOrNull(pendingDrain - 1) ?: 0f) >= threshold
    val brightness = rawBrightness.copyOf()
    for (i in 0..2) {
        brightness[i] = maxOf(brightness[i], state.latchedPower.getOrNull(i) ?: 0f)
    }

    // Relogio do P2: quanto tempo faz que o P2 nao dispara. O P3 so
    // entra depois de 30 s SEM o P2; o P1, depois do atraso
    // configurado. No inicio da luta o relogio comeca junto com o
    // combate (o P2 ainda nao disparou).
    val lastP2 = if (state.lastPower2AtMs > 0L) state.lastPower2AtMs else state.combatStartedAtMs
    val p2IdleMs = if (lastP2 > 0L) {
        (screen.timestampMs - lastP2).coerceAtLeast(0L)
    } else {
        0L
    }

    val picked = PowerPolicy.selectReadyPowerFromBrightness(brightness, p2IdleMs, config)
    if (picked != null) {
        val (index, point) = picked
        val allowed = guard.tryAllow(screen.timestampMs)
        // O motivo do dreno passa na frente: a linha tem que dizer que
        // o tap anterior nao drenou, mesmo que este passo dispare de
        // novo (SEL mostra o poder escolhido agora).
        val reason = if (tapSemDreno) {
            PowerDecisionReason.TAP_SEM_DRENO
        } else if (allowed) {
            when (index) {
                1 -> PowerDecisionReason.DISPARA_P1
                2 -> PowerDecisionReason.DISPARA_P2
                else -> PowerDecisionReason.DISPARA_P3
            }
        } else {
            PowerDecisionReason.GUARDA_BLOQUEADA
        }
        return PowerDecision(
            powerIndex = if (allowed) index else null,
            point = if (allowed) point else null,
            reason = reason,
            effectiveBrightness = brightness,
            p2IdleMs = p2IdleMs,
            guardAllowed = allowed
        )
    }

    // Ninguem pronto: distinguir janela fechada de nada carregado. Um
    // P3 ou P1 carregado e habilitado, com a janela dele fechada, e
    // janela fechada — nao "nada pronto". As janelas sao diferentes:
    // a do P1 e o atraso configurado, a do P3 e 30 s fixos. Um poder
    // carregado mas desabilitado no config nao conta (o config diz
    // para nao usar ele).
    val p1Window = p2IdleMs / 1000L >= valid.power1AfterSec.toLong()
    val p3Window = p2IdleMs / 1000L >= PowerPolicy.LATE_POWER_AFTER_SEC
    val lateCharged = (!p1Window && valid.usePower1 && (brightness.getOrNull(0) ?: 0f) >= threshold) ||
        (!p3Window && valid.usePower3 && (brightness.getOrNull(2) ?: 0f) >= threshold)
    val reason = if (tapSemDreno) PowerDecisionReason.TAP_SEM_DRENO
        else if (lateCharged) PowerDecisionReason.JANELA_FECHADA
        else PowerDecisionReason.NADA_PRONTO
    return PowerDecision(null, null, reason, brightness, p2IdleMs, null)
}

// Brilho efetivo: o pixel (0 ou 100) OU o numero lido pelo OCR na ROI
// do botao. O OCR le o digito pela forma, sem depender da cor — no
// relatorio ele leu o "2" em (0.24, 0.91) no meio da luta enquanto
// nenhum teste de pixel via nada. Fora do combate o PWR nao vale nada
// (nao tem botao de poder no lobby), entao o OCR so conta aqui dentro,
// onde o HUD de combate ja foi confirmado.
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

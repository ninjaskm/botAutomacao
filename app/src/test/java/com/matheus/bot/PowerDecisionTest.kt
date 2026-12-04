package com.matheus.bot

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// Testes de logica da decisao de poder (decidePoder). Nao precisam de
// Android: so dados simples entram e resultado sai. Rodar com:
// ./gradlew testDebugUnitTest --tests "com.matheus.bot.PowerDecisionTest"
class PowerDecisionTest {

    private val config = BotConfig().validated()

    private fun snap(
        ts: Long = 10_000L,
        hud: Boolean = true,
        pwr: FloatArray = floatArrayOf(0f, 0f, 0f),
        words: List<OcrWord> = emptyList(),
        miniGame: MiniGameHint = MiniGameHint()
    ) = ScreenSnapshot(
        timestampMs = ts,
        words = words,
        isCombatHudDetected = hud,
        powerBrightness = pwr,
        miniGame = miniGame
    )

    private fun state(
        combatStart: Long = 1_000L,
        lastP2: Long = 0L,
        latch: List<Float> = listOf(0f, 0f, 0f),
        evUntil: Long = 0L,
        pendingDrain: Int = -1
    ) = BotRuntimeState(
        combatStartedAtMs = combatStart,
        lastPower2AtMs = lastP2,
        latchedPower = latch,
        evWindowUntilMs = evUntil,
        pendingDrainCheckPower = pendingDrain
    )

    @Test
    fun p2ProntoDisparaAntesDos30s() {
        val d = decidePoder(snap(pwr = floatArrayOf(0f, 1f, 0f)), state(), config, PowerAttemptGuard())
        assertEquals(2, d.powerIndex)
        assertEquals(NormPoint(0.237f, 0.910f), d.point)
        assertEquals(PowerDecisionReason.DISPARA_P2, d.reason)
        assertEquals(true, d.guardAllowed)
    }

    @Test
    fun p3ProntoAntesDos30sNaoDispara() {
        val d = decidePoder(snap(pwr = floatArrayOf(0f, 0f, 1f)), state(), config, PowerAttemptGuard())
        assertNull(d.powerIndex)
        assertEquals(PowerDecisionReason.JANELA_FECHADA, d.reason)
        assertNull(d.guardAllowed)
    }

    @Test
    fun p3ProntoDepoisDos30sDispara() {
        val d = decidePoder(snap(ts = 32_000L, pwr = floatArrayOf(0f, 0f, 1f)), state(), config, PowerAttemptGuard())
        assertEquals(3, d.powerIndex)
        assertEquals(NormPoint(0.100f, 0.910f), d.point)
        assertEquals(PowerDecisionReason.DISPARA_P3, d.reason)
    }

    @Test
    fun p1ProntoAntesDos30sNaoDispara() {
        val d = decidePoder(snap(pwr = floatArrayOf(1f, 0f, 0f)), state(), config, PowerAttemptGuard())
        assertNull(d.powerIndex)
        assertEquals(PowerDecisionReason.JANELA_FECHADA, d.reason)
    }

    @Test
    fun p1ProntoDepoisDos30sDispara() {
        val d = decidePoder(snap(ts = 32_000L, pwr = floatArrayOf(1f, 0f, 0f)), state(), config, PowerAttemptGuard())
        assertEquals(1, d.powerIndex)
        assertEquals(NormPoint(0.344f, 0.910f), d.point)
        assertEquals(PowerDecisionReason.DISPARA_P1, d.reason)
    }

    @Test
    fun p3AntesDeP1DepoisDos30s() {
        val d = decidePoder(snap(ts = 32_000L, pwr = floatArrayOf(1f, 0f, 1f)), state(), config, PowerAttemptGuard())
        assertEquals(3, d.powerIndex)
        assertEquals(PowerDecisionReason.DISPARA_P3, d.reason)
    }

    @Test
    fun p2TemPrioridadeSobreP1() {
        val d = decidePoder(snap(ts = 32_000L, pwr = floatArrayOf(1f, 1f, 0f)), state(), config, PowerAttemptGuard())
        assertEquals(2, d.powerIndex)
        assertEquals(PowerDecisionReason.DISPARA_P2, d.reason)
    }

    @Test
    fun latchSeguraLeituraQuePisca() {
        // Detector leu 0 no print atual, mas o P1 estava travado como
        // pronto no combate: dispara, e o brilho efetivo mostra 100.
        val d = decidePoder(
            snap(ts = 32_000L, pwr = floatArrayOf(0f, 0f, 0f)),
            state(latch = listOf(1f, 0f, 0f)),
            config, PowerAttemptGuard()
        )
        assertEquals(1, d.powerIndex)
        assertEquals(PowerDecisionReason.DISPARA_P1, d.reason)
        assertEquals(1f, d.effectiveBrightness[0], 0.001f)
    }

    @Test
    fun latchNaoAbreJanelaAntesDos30s() {
        val d = decidePoder(
            snap(pwr = floatArrayOf(0f, 0f, 0f)),
            state(latch = listOf(1f, 0f, 0f)),
            config, PowerAttemptGuard()
        )
        assertNull(d.powerIndex)
        assertEquals(PowerDecisionReason.JANELA_FECHADA, d.reason)
    }

    @Test
    fun guardaBloqueadaNaQuartaTentativa() {
        val guard = PowerAttemptGuard()
        repeat(3) {
            val d = decidePoder(snap(pwr = floatArrayOf(0f, 1f, 0f)), state(), config, guard)
            assertEquals(PowerDecisionReason.DISPARA_P2, d.reason)
        }
        val blocked = decidePoder(snap(pwr = floatArrayOf(0f, 1f, 0f)), state(), config, guard)
        assertNull(blocked.powerIndex)
        assertEquals(PowerDecisionReason.GUARDA_BLOQUEADA, blocked.reason)
        assertEquals(false, blocked.guardAllowed)
    }

    @Test
    fun guardaNaoEGastaSemPoderPronto() {
        val guard = PowerAttemptGuard()
        val nada = decidePoder(snap(pwr = floatArrayOf(0f, 0f, 0f)), state(), config, guard)
        assertEquals(PowerDecisionReason.NADA_PRONTO, nada.reason)
        assertNull(nada.guardAllowed)
        val depois = decidePoder(snap(pwr = floatArrayOf(0f, 1f, 0f)), state(), config, guard)
        assertEquals(PowerDecisionReason.DISPARA_P2, depois.reason)
    }

    @Test
    fun semHudNaoDisparaMesmoComTudoCarregado() {
        val d = decidePoder(snap(hud = false, pwr = floatArrayOf(1f, 1f, 1f)), state(), config, PowerAttemptGuard())
        assertNull(d.powerIndex)
        assertEquals(PowerDecisionReason.SEM_HUD, d.reason)
    }

    @Test
    fun minigameAtivoNaoDispara() {
        val d = decidePoder(
            snap(pwr = floatArrayOf(1f, 1f, 1f), miniGame = MiniGameHint(kind = MiniGameKind.BAR)),
            state(), config, PowerAttemptGuard()
        )
        assertNull(d.powerIndex)
        assertEquals(PowerDecisionReason.EM_MINIGAME, d.reason)
    }

    @Test
    fun nadaPronto() {
        val d = decidePoder(snap(ts = 32_000L, pwr = floatArrayOf(0f, 0f, 0f)), state(), config, PowerAttemptGuard())
        assertNull(d.powerIndex)
        assertEquals(PowerDecisionReason.NADA_PRONTO, d.reason)
    }

    @Test
    fun janelaEvBloqueia() {
        val d = decidePoder(
            snap(pwr = floatArrayOf(0f, 1f, 0f)),
            state(evUntil = 20_000L),
            config, PowerAttemptGuard()
        )
        assertNull(d.powerIndex)
        assertEquals(PowerDecisionReason.JANELA_EV, d.reason)
    }

    @Test
    fun ocrLeDigitoNaRoiDoP2() {
        // Palavra "2" com centro em (0.23, 0.925): dentro da ROI do P2
        // (x 0.202-0.262, y 0.890-0.956), com o pixel lendo 0.
        val word = OcrWord("2", NormRect(0.21f, 0.90f, 0.25f, 0.95f))
        val d = decidePoder(snap(pwr = floatArrayOf(0f, 0f, 0f), words = listOf(word)), state(), config, PowerAttemptGuard())
        assertEquals(2, d.powerIndex)
        assertEquals(PowerDecisionReason.DISPARA_P2, d.reason)
        assertEquals(1f, d.effectiveBrightness[1], 0.001f)
    }

    @Test
    fun ocrForaDaRoiNaoConta() {
        // Palavra "2" com centro em (0.42, 0.925): fora de todas as ROIs.
        val word = OcrWord("2", NormRect(0.40f, 0.90f, 0.44f, 0.95f))
        val d = decidePoder(snap(pwr = floatArrayOf(0f, 0f, 0f), words = listOf(word)), state(), config, PowerAttemptGuard())
        assertNull(d.powerIndex)
        assertEquals(PowerDecisionReason.NADA_PRONTO, d.reason)
        assertEquals(0f, d.effectiveBrightness[1], 0.001f)
    }

    @Test
    fun relogioContaDoUltimoP2ENaoDoInicioDaLuta() {
        // Luta com 31 s, mas o P2 disparou ha 5 s: P1 continua fechado.
        val cedo = decidePoder(
            snap(ts = 32_000L, pwr = floatArrayOf(1f, 0f, 0f)),
            state(lastP2 = 27_000L),
            config, PowerAttemptGuard()
        )
        assertNull(cedo.powerIndex)
        assertEquals(PowerDecisionReason.JANELA_FECHADA, cedo.reason)
        assertEquals(5_000L, cedo.p2IdleMs)
        // O mesmo P2 ha 31 s: janela aberta, P1 dispara.
        val tarde = decidePoder(
            snap(ts = 32_000L, pwr = floatArrayOf(1f, 0f, 0f)),
            state(lastP2 = 1_000L),
            config, PowerAttemptGuard()
        )
        assertEquals(1, tarde.powerIndex)
        assertEquals(PowerDecisionReason.DISPARA_P1, tarde.reason)
    }

    @Test(expected = IllegalArgumentException::class)
    fun failFastSemTimestamp() {
        decidePoder(snap(ts = 0L), state(), config, PowerAttemptGuard())
    }

    // --- Ponto de toque: centro do emblema medido, nao chute ---

    @Test
    fun p1PontoDeToqueECentroDoEmblemaMedido() {
        // Circulo "1" medido 0.332-0.355 (centro 0.344) na calibracao
        // v2; o tap antigo em 0.365 caia ~23 px fora do circulo.
        assertEquals(NormPoint(0.344f, 0.910f), PowerPolicy.POWER_POINTS[1])
    }

    @Test
    fun p2EP3PontosDeToqueNaoMudaram() {
        // P2: circulo "2" medido 0.222-0.247 (centro 0.235), o tap em
        // 0.237 esta dentro do circulo. P3: sem medicao do "3".
        assertEquals(NormPoint(0.237f, 0.910f), PowerPolicy.POWER_POINTS[2])
        assertEquals(NormPoint(0.100f, 0.910f), PowerPolicy.POWER_POINTS[3])
    }

    // --- Checagem de dreno: TAP_SEM_DRENO ---

    @Test
    fun tapSemDrenoQuandoP1Continua100NoPassoSeguinte() {
        // Tap de P1 no passo anterior e o P1 continua 100 na leitura
        // crua deste passo: o motivo vira TAP_SEM_DRENO, mas o bot
        // ainda tenta o poder (a acao nao muda, so o motivo).
        val d = decidePoder(
            snap(ts = 32_000L, pwr = floatArrayOf(1f, 0f, 0f)),
            state(pendingDrain = 1), config, PowerAttemptGuard()
        )
        assertEquals(PowerDecisionReason.TAP_SEM_DRENO, d.reason)
        assertEquals(1, d.powerIndex)
    }

    @Test
    fun semTapSemDrenoQuandoDrenou() {
        // Tap de P1 no passo anterior e a barra zerou: nada a dizer.
        val d = decidePoder(
            snap(ts = 32_000L, pwr = floatArrayOf(0f, 0f, 0f)),
            state(pendingDrain = 1), config, PowerAttemptGuard()
        )
        assertEquals(PowerDecisionReason.NADA_PRONTO, d.reason)
        assertNull(d.powerIndex)
    }

    @Test
    fun tapSemDrenoSoValeParaOPoderDoTap() {
        // Tap de P1, mas quem esta carregado agora e o P2 (o P1
        // drenou): o P2 dispara normal, sem TAP_SEM_DRENO.
        val d = decidePoder(
            snap(ts = 32_000L, pwr = floatArrayOf(0f, 1f, 0f)),
            state(pendingDrain = 1), config, PowerAttemptGuard()
        )
        assertEquals(2, d.powerIndex)
        assertEquals(PowerDecisionReason.DISPARA_P2, d.reason)
    }

    @Test
    fun semTapSemDrenoSemTapPendente() {
        // Nenhum tap pendente: P1 100 dispara normal, sem dreno.
        val d = decidePoder(
            snap(ts = 32_000L, pwr = floatArrayOf(1f, 0f, 0f)),
            state(), config, PowerAttemptGuard()
        )
        assertEquals(PowerDecisionReason.DISPARA_P1, d.reason)
    }

    @Test
    fun tapSemDrenoUsaLeituraCruaNaoTrava() {
        // O print atual le 0, mas a trava segura 100: o bot dispara o
        // P1 pela trava, mas a barra DRENOU na leitura crua — nao e
        // TAP_SEM_DRENO. A trava nao pode forjar um "nao drenou".
        val d = decidePoder(
            snap(ts = 32_000L, pwr = floatArrayOf(0f, 0f, 0f)),
            state(latch = listOf(1f, 0f, 0f), pendingDrain = 1),
            config, PowerAttemptGuard()
        )
        assertEquals(1, d.powerIndex)
        assertEquals(PowerDecisionReason.DISPARA_P1, d.reason)
    }

    @Test
    fun tapSemDrenoPassaNaFrenteDaJanelaFechada() {
        // Tap de P1, P1 continua 100, mas antes dos 30 s: o motivo e
        // TAP_SEM_DRENO (o tap anterior falhou), nao JANELA_FECHADA.
        val d = decidePoder(
            snap(pwr = floatArrayOf(1f, 0f, 0f)),
            state(pendingDrain = 1), config, PowerAttemptGuard()
        )
        assertEquals(PowerDecisionReason.TAP_SEM_DRENO, d.reason)
        assertNull(d.powerIndex)
    }

    @Test
    fun ocrContaParaODreno() {
        // Tap de P1, pixel le 0 mas o OCR le o "1" na ROI: para o bot
        // a barra continua carregada — TAP_SEM_DRENO.
        val word = OcrWord("1", NormRect(0.33f, 0.90f, 0.36f, 0.95f))
        val d = decidePoder(
            snap(ts = 32_000L, pwr = floatArrayOf(0f, 0f, 0f), words = listOf(word)),
            state(pendingDrain = 1), config, PowerAttemptGuard()
        )
        assertEquals(PowerDecisionReason.TAP_SEM_DRENO, d.reason)
    }

    // --- Plumbing: marcar o tap (Brain) ---

    @Test
    fun markPowerTappedArmaAChecagem() {
        val brain = Brain()
        brain.markPowerTapped(1)
        assertEquals(1, brain.state.pendingDrainCheckPower)
    }

    @Test
    fun markPowerTappedIgnoraIndiceInvalido() {
        val brain = Brain()
        brain.markPowerTapped(0)
        assertEquals(-1, brain.state.pendingDrainCheckPower)
        brain.markPowerTapped(4)
        assertEquals(-1, brain.state.pendingDrainCheckPower)
    }

    // --- Destravar no tap pre-combo (Brain.notifyPowerTriggered) ---

    @Test
    fun notifyPowerTriggeredLimpaSoATravaDoPoderDisparado() {
        val brain = Brain()
        // Passo 1 abre o combate; passo 2 le o P1 pronto (janela dos
        // 30 s aberta: 35 s desde o inicio da luta).
        brain.step(snap(ts = 10_000L), config)
        val action = brain.step(snap(ts = 45_000L, pwr = floatArrayOf(1f, 0f, 0f)), config)
        assertTrue(action is ScreenAction.TriggerPower)
        assertEquals(1, (action as ScreenAction.TriggerPower).powerIndex)
        assertEquals(listOf(1f, 0f, 0f), brain.state.latchedPower)
        // O tap do pre-combo destrava: so a trava do P1 zera; os
        // contadores dos outros poderes nao sao tocados.
        brain.notifyPowerTriggered(1, 46_000L)
        assertEquals(listOf(0f, 0f, 0f), brain.state.latchedPower)
        assertEquals(listOf(0, 2, 2), brain.state.latchZeroStreak)
    }

    @Test
    fun notifyPowerTriggeredComP1NaoMexeNoRelogioDos30s() {
        val brain = Brain()
        brain.notifyPowerTriggered(2, 5_000L)
        assertEquals(5_000L, brain.state.lastPower2AtMs)
        // Disparar o P1 nao reinicia o relogio dos 30 s.
        brain.notifyPowerTriggered(1, 9_000L)
        assertEquals(5_000L, brain.state.lastPower2AtMs)
    }

    @Test
    fun notifyPowerTriggeredComP2AtualizaRelogioDos30s() {
        val brain = Brain()
        brain.notifyPowerTriggered(2, 7_000L)
        assertEquals(7_000L, brain.state.lastPower2AtMs)
    }

    @Test
    fun tapPreComboNaoReDisparaComLeituraVelha() {
        val brain = Brain()
        brain.step(snap(ts = 10_000L), config)
        val action = brain.step(snap(ts = 45_000L, pwr = floatArrayOf(1f, 0f, 0f)), config)
        assertTrue(action is ScreenAction.TriggerPower)
        // Sem destravar, o passo seguinte dispara de novo so pela trava
        // — o bug do relatorio 5 (re-tap com LATCH=[100,0,0]).
        val semDestravar = decidePoder(
            snap(ts = 47_000L), brain.state, config, PowerAttemptGuard()
        )
        assertEquals(1, semDestravar.powerIndex)
        assertEquals(PowerDecisionReason.DISPARA_P1, semDestravar.reason)
        // O tap do pre-combo destrava: com a leitura zerada, nao ha
        // mais o que disparar no passo seguinte.
        brain.notifyPowerTriggered(1, 46_000L)
        val depois = decidePoder(
            snap(ts = 47_000L), brain.state, config, PowerAttemptGuard()
        )
        assertNull(depois.powerIndex)
        assertEquals(PowerDecisionReason.NADA_PRONTO, depois.reason)
    }

    // --- Atraso do P1 configuravel (power1AfterSec) ---

    @Test
    fun p1DisparaCom15sSemP2QuandoAtrasoE10() {
        // Atraso 10, 15 s sem P2: a janela do P1 ja abriu.
        val cfg = BotConfig(power1AfterSec = 10).validated()
        val d = decidePoder(snap(ts = 16_000L, pwr = floatArrayOf(1f, 0f, 0f)), state(), cfg, PowerAttemptGuard())
        assertEquals(1, d.powerIndex)
        assertEquals(PowerDecisionReason.DISPARA_P1, d.reason)
    }

    @Test
    fun p1BloqueadoCom40sSemP2QuandoAtrasoE60() {
        // Atraso 60, 40 s sem P2: a janela do P1 ainda esta fechada.
        val cfg = BotConfig(power1AfterSec = 60).validated()
        val d = decidePoder(snap(ts = 41_000L, pwr = floatArrayOf(1f, 0f, 0f)), state(), cfg, PowerAttemptGuard())
        assertNull(d.powerIndex)
        assertEquals(PowerDecisionReason.JANELA_FECHADA, d.reason)
    }

    @Test
    fun p1ImediatoQuandoAtrasoE0() {
        // Atraso 0: o P1 dispara assim que carrega, sem esperar o P2.
        val cfg = BotConfig(power1AfterSec = 0).validated()
        val d = decidePoder(snap(ts = 2_000L, pwr = floatArrayOf(1f, 0f, 0f)), state(), cfg, PowerAttemptGuard())
        assertEquals(1, d.powerIndex)
        assertEquals(PowerDecisionReason.DISPARA_P1, d.reason)
    }

    @Test
    fun p3ContinuaBloqueadoAntesDos30sMesmoComAtrasoDoP1Em10() {
        // Atraso do P1 em 10 nao abre a janela do P3: 15 s sem P2 e
        // o P3 continua esperando os 30 s fixos dele.
        val cfg = BotConfig(power1AfterSec = 10).validated()
        val d = decidePoder(snap(ts = 16_000L, pwr = floatArrayOf(0f, 0f, 1f)), state(), cfg, PowerAttemptGuard())
        assertNull(d.powerIndex)
        assertEquals(PowerDecisionReason.JANELA_FECHADA, d.reason)
    }

    @Test
    fun p1PassaNaFrenteDoP3ComJanelaDoP3Fechada() {
        // P1 e P3 carregados, 15 s sem P2, atraso do P1 em 10: o P1
        // ja pode, o P3 ainda nao — dispara o P1.
        val cfg = BotConfig(power1AfterSec = 10).validated()
        val d = decidePoder(snap(ts = 16_000L, pwr = floatArrayOf(1f, 0f, 1f)), state(), cfg, PowerAttemptGuard())
        assertEquals(1, d.powerIndex)
        assertEquals(PowerDecisionReason.DISPARA_P1, d.reason)
    }

    @Test
    fun p3DisparaDepoisDos30sMesmoComAtrasoDoP1Maior() {
        // P1 e P3 carregados, 35 s sem P2, atraso do P1 em 60: o P1
        // ainda esta fechado, mas o P3 ja passou dos 30 s dele.
        val cfg = BotConfig(power1AfterSec = 60).validated()
        val d = decidePoder(snap(ts = 36_000L, pwr = floatArrayOf(1f, 0f, 1f)), state(), cfg, PowerAttemptGuard())
        assertEquals(3, d.powerIndex)
        assertEquals(PowerDecisionReason.DISPARA_P3, d.reason)
    }
}

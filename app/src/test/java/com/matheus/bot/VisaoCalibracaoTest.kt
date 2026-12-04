package com.matheus.bot

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

// Testes da recalibracao de visao (bot-visao-calibracao):
// ROIs novas de P1/P2 (SpecialHudDetector.detectDigitRoi) e separacao
// seta/arremesso (MiniGameVision). A logica e pura, entao roda no
// teste unitario normal. Geometria do frame inteiro (1080x2400):
// a ROI nova de P1/P2 tem 192x97 px (x 0.080, y 0.090) e o emblema
// medido tem ~58x65 px. OcrWord/NormRect sao construidos exatamente
// como em ScreenCaptureAnalyzer.runOcr (rawText + bounds).
class VisaoCalibracaoTest {

    private fun px(r: Int, g: Int, b: Int): Int =
        (0xFF shl 24) or (r shl 16) or (g shl 8) or b

    private val fundo = px(84, 82, 105)
    private val vermelhoAnel = px(183, 47, 87)
    private val lavanda = px(169, 177, 239)

    // Disco com caixa exata d x d (mesma conta do simulador Python).
    private fun disco(pixels: IntArray, w: Int, h: Int, cx: Int, cy: Int,
                      d: Int, cor: Int) {
        val x0 = cx - d / 2
        val y0 = cy - d / 2
        for (y in y0 until y0 + d) {
            for (x in x0 until x0 + d) {
                val nx = (2.0 * (x - x0) + 1 - d) / d
                val ny = (2.0 * (y - y0) + 1 - d) / d
                if (nx * nx + ny * ny <= 1.0 &&
                    x in 0 until w && y in 0 until h
                ) {
                    pixels[y * w + x] = cor
                }
            }
        }
    }

    private fun palavra(texto: String, cx: Float, cy: Float): OcrWord {
        // Caixa pequena ao redor do centro: o que o hasKeyword usa e
        // o centro da palavra, nao o tamanho da caixa.
        return OcrWord(
            rawText = texto,
            bounds = NormRect(
                left = cx - 0.05f, top = cy - 0.03f,
                right = cx + 0.05f, bottom = cy + 0.03f
            )
        )
    }

    // --- ROIs novas de P1/P2 ------------------------------------------

    @Test
    fun roiNovaP2DetectaAnelCentralizado() {
        // Anel do tamanho medido (~60 px) centrado na ROI nova
        // (192x97 px): hRatio 0.62, aspecto ~1.0, meanX 0.5.
        val p = IntArray(192 * 97) { fundo }
        disco(p, 192, 97, 96, 48, 60, vermelhoAnel)
        assertTrue(SpecialHudDetector.detectDigitRoi(p, 192, 97, true))
    }

    @Test
    fun roiNovaP1DetectaAnelCentralizado() {
        val p = IntArray(192 * 97) { fundo }
        disco(p, 192, 97, 96, 48, 60, vermelhoAnel)
        assertTrue(SpecialHudDetector.detectDigitRoi(p, 192, 97, false))
    }

    @Test
    fun anelDeslocadoAindaDetectaNaRoiNova() {
        // Margem da ROI nova: o anel deslocado 10 px para cima (o
        // quanto a ROI antiga estava desalinhada) continua dentro.
        val p = IntArray(192 * 97) { fundo }
        disco(p, 192, 97, 96, 38, 60, vermelhoAnel)
        assertTrue(SpecialHudDetector.detectDigitRoi(p, 192, 97, true))
    }

    // --- area de leitura do minigame -----------------------------------

    @Test
    fun palavraDentroDaAreaDetectaArremesso() {
        // "TOQUE PARA ARREMESSAR!" com centro (0.73, 0.22), dentro da
        // area nova (foto 1).
        val ws = listOf(palavra("TOQUE PARA ARREMESSAR!", 0.73f, 0.22f))
        assertTrue(MiniGameVision.hasKeyword(ws, MiniGameVision.PINGPONG_KEYS))
    }

    @Test
    fun palavraForaDaAreaXNaoDetecta() {
        // Mesmo texto com o centro a direita da area (x 0.90 > 0.841).
        val ws = listOf(palavra("TOQUE PARA ARREMESSAR!", 0.90f, 0.22f))
        assertFalse(MiniGameVision.hasKeyword(ws, MiniGameVision.PINGPONG_KEYS))
    }

    @Test
    fun palavraForaDaAreaYNaoDetecta() {
        // Mesmo texto com o centro abaixo da area (y 0.85 > 0.773).
        val ws = listOf(palavra("TOQUE PARA ARREMESSAR!", 0.73f, 0.85f))
        assertFalse(MiniGameVision.hasKeyword(ws, MiniGameVision.PINGPONG_KEYS))
    }

    // --- seta e arremesso separados --------------------------------------

    @Test
    fun arremessoNaoEseta() {
        // O texto do arremesso nao dispara as chaves da seta.
        val ws = listOf(palavra("TOQUE PARA ARREMESSAR!", 0.73f, 0.22f))
        assertFalse(MiniGameVision.hasKeyword(ws, MiniGameVision.ARROW_KEYS))
    }

    @Test
    fun setaNaoEarremesso() {
        // O texto da seta nao dispara as chaves do arremesso.
        val ws = listOf(palavra("PASSE O DEDO RAPIDO!", 0.50f, 0.20f))
        assertFalse(MiniGameVision.hasKeyword(ws, MiniGameVision.PINGPONG_KEYS))
        assertTrue(MiniGameVision.hasKeyword(ws, MiniGameVision.ARROW_KEYS))
    }

    @Test
    fun alvoArremessoAEesquerdaDoAntigo() {
        // Linha verde medida na foto 2: 0.583, contra 0.585 do antigo.
        assertEquals(0.583f, MiniGameVision.PINGPONG_TARGET.x, 0.0001f)
        assertEquals(0.500f, MiniGameVision.PINGPONG_TARGET.y, 0.0001f)
        assertTrue(MiniGameVision.PINGPONG_TARGET.x < 0.585f)
    }

    // --- seta lavanda ------------------------------------------------------

    @Test
    fun lavandaDetectaSeta() {
        // Cor da seta amostrada na foto 3.
        assertTrue(MiniGameVision.isLavenderPixel(169, 177, 239))
    }

    @Test
    fun lavandaRejeitaOutrasCores() {
        // Amarelo do Flash, cinza do inimigo prateado, branco do texto
        // de dano e azul escuro (b = 200 nao passa do > 200).
        assertFalse(MiniGameVision.isLavenderPixel(200, 170, 50))
        assertFalse(MiniGameVision.isLavenderPixel(180, 180, 190))
        assertFalse(MiniGameVision.isLavenderPixel(255, 255, 255))
        assertFalse(MiniGameVision.isLavenderPixel(40, 60, 200))
    }

    private fun caixaComBloco(w: Int, h: Int, bx0: Int, by0: Int,
                              bw: Int, bh: Int): IntArray {
        val p = IntArray(w * h) { fundo }
        for (y in by0 until by0 + bh) {
            for (x in bx0 until bx0 + bw) {
                if (x in 0 until w && y in 0 until h) p[y * w + x] = lavanda
            }
        }
        return p
    }

    @Test
    fun fracaoLavandaAcimaDoPiso() {
        // Bloco lavanda 32x16 numa caixa 96x72 (~7% amostrado, acima
        // do piso 0.03): a seta esta la.
        val p = caixaComBloco(96, 72, 32, 28, 32, 16)
        assertTrue(MiniGameVision.hasArrowLavenderInBox(p, 96, 72))
    }

    @Test
    fun fracaoLavandaAbaixoDoPiso() {
        // Bloco lavanda 8x4 (~0.5% amostrado, abaixo do piso): nao e
        // a seta, e so um ponto claro.
        val p = caixaComBloco(96, 72, 32, 28, 8, 4)
        assertFalse(MiniGameVision.hasArrowLavenderInBox(p, 96, 72))
    }

    @Test
    fun fracaoLavandaZero() {
        val p = IntArray(96 * 72) { fundo }
        assertFalse(MiniGameVision.hasArrowLavenderInBox(p, 96, 72))
        assertEquals(0f, MiniGameVision.lavenderFractionInBox(p, 96, 72), 0.0001f)
    }
}

package com.matheus.bot

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

// Testes do detector de numeros (SpecialHudDetector.detectDigitRoi).
// A logica e pura: a ROI entra como IntArray, sem Bitmap, entao roda
// no teste unitario normal. Geometria do frame inteiro: a ROI ult
// tem 63x158 px (x 0.095-0.153, y 0.890-0.956 de 1080x2400).
// Cores amostradas da foto real ultCarregadoAteO2.jpg.
class SpecialHudDetectorTest {

    private fun px(r: Int, g: Int, b: Int): Int =
        (0xFF shl 24) or (r shl 16) or (g shl 8) or b

    private val fundo = px(84, 82, 105)
    private val vermelhoAnel = px(183, 47, 87)
    private val dourado = px(255, 205, 60)
    private val azul = px(40, 60, 200)
    private val branco = px(240, 240, 240)

    private fun roiVazia(w: Int = 63, h: Int = 158): IntArray =
        IntArray(w * h) { fundo }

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

    // "3" feito de barras (sem fonte no teste): cima, meio e baixo +
    // dois tracos a direita. Caixa 9 x altura.
    private fun digito3(pixels: IntArray, w: Int, h: Int, cx: Int, cy: Int,
                        altura: Int, cor: Int) {
        val larg = 9
        val x0 = cx - larg / 2
        val y0 = cy - altura / 2
        val t = 3
        fun ret(x: Int, y: Int, bw: Int, bh: Int) {
            for (yy in y until y + bh) {
                for (xx in x until x + bw) {
                    if (xx in 0 until w && yy in 0 until h) {
                        pixels[yy * w + xx] = cor
                    }
                }
            }
        }
        ret(x0, y0, larg, t) // cima
        ret(x0 + larg - t, y0 + t, t, altura / 2 - t) // direita cima
        ret(x0, y0 + altura / 2 - 1, larg, 2) // meio
        ret(x0 + larg - t, y0 + altura / 2 + 1, t,
            altura - altura / 2 - t - 1) // direita baixo
        ret(x0, y0 + altura - t, larg, t) // baixo
    }

    @Test
    fun anelVermelho18pxDetectaUlt() {
        // Anel de 18 px: hRatio 0.11 — o piso antigo (0.12) rejeitava,
        // o novo (0.08) aceita. E o caso que motivou a correcao.
        val p = roiVazia()
        disco(p, 63, 158, 31, 79, 18, vermelhoAnel)
        assertTrue(SpecialHudDetector.detectDigitRoi(p, 63, 158, true))
    }

    @Test
    fun anelVermelho24pxDetectaUlt() {
        // Anel do tamanho medido (24 px no frame inteiro).
        val p = roiVazia()
        disco(p, 63, 158, 31, 79, 24, vermelhoAnel)
        assertTrue(SpecialHudDetector.detectDigitRoi(p, 63, 158, true))
    }

    @Test
    fun anelVermelho20pxDetectaUlt() {
        // Anel de 20 px (tamanho da foto, sem reescala): hRatio 0.13.
        val p = roiVazia()
        disco(p, 63, 158, 31, 79, 20, vermelhoAnel)
        assertTrue(SpecialHudDetector.detectDigitRoi(p, 63, 158, true))
    }

    @Test
    fun digito3ClaroSozinhoDetectaUlt() {
        // "3" claro de 14 px sem disco: hRatio 0.09, pego pelo claro.
        val p = roiVazia()
        digito3(p, 63, 158, 31, 79, 14, branco)
        assertTrue(SpecialHudDetector.detectDigitRoi(p, 63, 158, true))
    }

    @Test
    fun orbeDouradoDetectaUlt() {
        val p = roiVazia()
        disco(p, 63, 158, 31, 79, 24, dourado)
        assertTrue(SpecialHudDetector.detectDigitRoi(p, 63, 158, true))
    }

    @Test
    fun orbeAzulSaturadoDetectaUlt() {
        // Azul escuro: so o teste saturado pega (claro nao alcanca).
        val p = roiVazia()
        disco(p, 63, 158, 31, 79, 24, azul)
        assertTrue(SpecialHudDetector.detectDigitRoi(p, 63, 158, true))
    }

    @Test
    fun barraHorizontalNaoDetectaUlt() {
        // Faixa clara 60x20 (a barra vazia do slot): aspecto 3.0,
        // fora da faixa. E o guarda que protege os 29 frames reais.
        val p = roiVazia()
        for (y in 69 until 89) {
            for (x in 1 until 61) p[y * 63 + x] = px(200, 200, 210)
        }
        assertFalse(SpecialHudDetector.detectDigitRoi(p, 63, 158, true))
    }

    @Test
    fun flashTotalNaoDetectaUlt() {
        // ROI inteira vermelha: hRatio 1.0, acima do teto 0.97.
        val p = IntArray(63 * 158) { vermelhoAnel }
        assertFalse(SpecialHudDetector.detectDigitRoi(p, 63, 158, true))
    }

    @Test
    fun discoPequenoDemaisNaoDetecta() {
        // Disco de 10 px: hRatio 0.06, abaixo do piso novo — o piso
        // ainda rejeita sujeira pequena.
        val p = roiVazia()
        disco(p, 63, 158, 31, 79, 10, vermelhoAnel)
        assertFalse(SpecialHudDetector.detectDigitRoi(p, 63, 158, true))
    }

    @Test
    fun aneisP1EP2NaoMudam() {
        // O piso novo nao muda P1/P2: anel de 24 px passa nos dois.
        val p1 = roiVazia()
        disco(p1, 63, 158, 31, 79, 24, vermelhoAnel)
        assertTrue(SpecialHudDetector.detectDigitRoi(p1, 63, 158, false))
        val p2 = roiVazia()
        disco(p2, 63, 158, 31, 79, 24, vermelhoAnel)
        assertTrue(SpecialHudDetector.detectDigitRoi(p2, 63, 158, true))
    }
}

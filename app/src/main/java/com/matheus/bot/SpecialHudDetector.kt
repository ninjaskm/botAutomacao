package com.matheus.bot

import android.graphics.Bitmap
import kotlin.math.abs

data class SpecialHudState(
    val p1: Int,
    val p2: Int,
    val ult: Int,
    val p1ByNumber: Boolean,
    val p2ByNumber: Boolean,
    val ultByNumber: Boolean = false
) {
    fun toFloatArray(): FloatArray = floatArrayOf(p1 / 100f, p2 / 100f, ult / 100f)
}

object SpecialHudDetector {

    // Piso de pixels para valer como digito.
    private const val COUNT_MIN = 12
    // Piso de altura da caixa (hRatio = altura da caixa / altura da ROI).
    // Era 0.12: no frame inteiro a ROI tem 158 px de altura e o anel
    // medido tem 20-27 px (hRatio 0.127-0.171) — o piso antigo deixava
    // 0.007 de margem no pior caso e rejeitava anel de 18 px (0.11) e
    // digito "3" sozinho de 14 px (0.09). Com 0.08 os dois passam e
    // nenhum dos 29 frames reais muda (simulacao em
    // bot-super-simulacao/simulador_super.py, piso 0.12 vs 0.08).
    private const val HRATIO_MIN = 0.08f
    // Teto de altura: rejeita flash total (a ROI inteira acesa).
    private const val HRATIO_MAX = 0.97f
    private const val MEANX_MAX_DEV = 0.30f

    fun analyze(bitmap: Bitmap): SpecialHudState {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= 0 || h <= 0) return SpecialHudState(0, 0, 0, false, false, false)

        // So numeros: o numero visivel e o sinal de pronto. A barra
        // (brilho) nao mede o pronto nesse jogo e so atrapalhava, entao
        // nao tem mais leitura de barra nem de crista aqui. O HUD agora
        // so mostra 0 ou 100.
        // ROIs de P1/P2 (recalibradas em bot-visao-calibracao): o centro
        // do emblema medido no frame de combate e na foto da vitoria e
        // (0.236, 0.918) para o "2" e (0.345, 0.918) para o "1". A ROI
        // antiga (y 0.890-0.956, centro 0.923) ficava 0.005 abaixo do
        // centro e cortava o topo do emblema (o vermelho vai ate 0.870);
        // a nova (y 0.873-0.963) centra no emblema e da margem simetrica
        // (~16 px no frame inteiro). Largura 0.060 -> 0.080 (expansao
        // pedida): o meanX foi de 0.42/0.56 para 0.484/0.491 no frame de
        // combate — quase no centro. A ROI da ult NAO muda (pedido).
        val hasNum1 = detectDigit(bitmap, x0 = 0.305f, x1 = 0.385f, y0 = 0.873f, y1 = 0.963f, expectTwo = false)
        val hasNum2 = detectDigit(bitmap, x0 = 0.196f, x1 = 0.276f, y0 = 0.873f, y1 = 0.963f, expectTwo = true)
        val hasNum3 = detectDigit(bitmap, x0 = 0.095f, x1 = 0.153f, y0 = 0.890f, y1 = 0.956f, expectTwo = true)

        val p1 = if (hasNum1) 100 else 0
        val p2 = if (hasNum2) 100 else 0
        val ult = if (hasNum3) 100 else 0

        return SpecialHudState(
            p1 = p1,
            p2 = p2,
            ult = ult,
            p1ByNumber = hasNum1,
            p2ByNumber = hasNum2,
            ultByNumber = hasNum3
        )
    }

    // O digito vale por tres testes INDEPENDENTES, cada um com a sua
    // propria caixa: vermelho, claro e saturado. Antes os tres eram
    // somados numa caixa so, e um clarão no combate esticava a caixa do
    // vermelho e rejeitava o P1 (no relatorio 3 o P1 zerou em todas as
    // lutas, quando no 2 lia 100). O digito pronto muda de cor por
    // personagem: pode ser vermelho (circulo), branco/dourado (numero
    // claro) ou azul/roxo/verde (circulo colorido). O OCR tambem le o
    // numero (ver PowerPolicy) e vale como quarto sinal.
    private fun detectDigit(
        bmp: Bitmap,
        x0: Float,
        x1: Float,
        y0: Float,
        y1: Float,
        expectTwo: Boolean
    ): Boolean {
        val sx = (bmp.width * x0).toInt().coerceIn(0, bmp.width - 1)
        val ex = (bmp.width * x1).toInt().coerceIn(sx + 1, bmp.width)
        val sy = (bmp.height * y0).toInt().coerceIn(0, bmp.height - 1)
        val ey = (bmp.height * y1).toInt().coerceIn(sy + 1, bmp.height)
        val roiW = ex - sx
        val roiH = ey - sy
        val pixels = IntArray(roiW * roiH)
        bmp.getPixels(pixels, 0, roiW, sx, sy, roiW, roiH)
        return detectDigitRoi(pixels, roiW, roiH, expectTwo)
    }

    // Versao pura (sem Bitmap) para teste unitario: recebe so os
    // pixels da ROI em ordem de linha. O caminho do Bitmap delega
    // para ela, entao o teste cobre a mesma logica que roda no jogo.
    fun detectDigitRoi(
        roiPixels: IntArray,
        roiW: Int,
        roiH: Int,
        expectTwo: Boolean
    ): Boolean {
        return checkRoiPixels(roiPixels, roiW, roiH, expectTwo) { r, g, b ->
            r >= 110 && (r - g) >= 32 && (r - b) >= 10
        } || checkRoiPixels(roiPixels, roiW, roiH, expectTwo) { r, g, b ->
            val lum = 0.299f * r + 0.587f * g + 0.114f * b
            lum >= 150f || maxOf(r, g, b) >= 220
        } || checkRoiPixels(roiPixels, roiW, roiH, expectTwo) { r, g, b ->
            val mx = maxOf(r, g, b)
            val mn = minOf(r, g, b)
            (mx - mn) >= 60 && mx >= 110
        }
    }

    // Um teste de pixel com a sua propria caixa: conta so os pixels do
    // teste e valida o formato (altura, aspecto, centro). O piso de
    // hRatio e 0.08 (ver HRATIO_MIN): o digito sozinho ocupa ~9% da
    // altura da ROI no frame inteiro e o circulo ~15%; o teto 0.97
    // rejeita flash total.
    private fun checkRoiPixels(
        roiPixels: IntArray,
        roiW: Int,
        roiH: Int,
        expectTwo: Boolean,
        matches: (r: Int, g: Int, b: Int) -> Boolean
    ): Boolean {
        var minX = roiW
        var maxX = -1
        var minY = roiH
        var maxY = -1
        var count = 0
        var sumX = 0L

        for (i in roiPixels.indices) {
            val c = roiPixels[i]
            val r = (c shr 16) and 0xFF
            val g = (c shr 8) and 0xFF
            val b = c and 0xFF
            if (matches(r, g, b)) {
                val x = i % roiW
                val y = i / roiW
                count++
                sumX += x
                if (x < minX) minX = x
                if (x > maxX) maxX = x
                if (y < minY) minY = y
                if (y > maxY) maxY = y
            }
        }

        if (count < COUNT_MIN) return false
        val boxW = (maxX - minX + 1).coerceAtLeast(1)
        val boxH = (maxY - minY + 1).coerceAtLeast(1)
        val hRatio = boxH.toFloat() / roiH.toFloat()
        if (hRatio < HRATIO_MIN || hRatio > HRATIO_MAX) return false

        val meanX = (sumX.toFloat() / count.toFloat()) / roiW.toFloat()
        if (abs(meanX - 0.50f) > MEANX_MAX_DEV) return false

        val aspect = boxW.toFloat() / boxH.toFloat()
        return if (expectTwo) {
            aspect in 0.42f..1.15f
        } else {
            // O "1" aceita a faixa larga tambem: o vermelho na ROI pode ser
            // o circulo do emblema, nao o traco do numero, e o circulo tem
            // proporcao perto de 1. Antes so aceitava ate 0.62 e o emblema
            // era rejeitado mesmo com o poder pronto.
            aspect in 0.12f..1.15f
        }
    }

}

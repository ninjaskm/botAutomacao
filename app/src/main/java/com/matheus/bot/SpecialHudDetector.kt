package com.matheus.bot

import android.graphics.Bitmap
import android.graphics.Color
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

    fun analyze(bitmap: Bitmap): SpecialHudState {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= 0 || h <= 0) return SpecialHudState(0, 0, 0, false, false, false)

        // So numeros: o numero visivel e o sinal de pronto. A barra
        // (brilho) nao mede o pronto nesse jogo e so atrapalhava, entao
        // nao tem mais leitura de barra nem de crista aqui. O HUD agora
        // so mostra 0 ou 100.
        val hasNum1 = detectDigit(bitmap, x0 = 0.320f, x1 = 0.378f, y0 = 0.890f, y1 = 0.956f, expectTwo = false)
        val hasNum2 = detectDigit(bitmap, x0 = 0.202f, x1 = 0.262f, y0 = 0.890f, y1 = 0.956f, expectTwo = true)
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
        return checkPixels(bmp, x0, x1, y0, y1, expectTwo) { r, g, b ->
            r >= 110 && (r - g) >= 32 && (r - b) >= 10
        } || checkPixels(bmp, x0, x1, y0, y1, expectTwo) { r, g, b ->
            val lum = 0.299f * r + 0.587f * g + 0.114f * b
            lum >= 150f || maxOf(r, g, b) >= 220
        } || checkPixels(bmp, x0, x1, y0, y1, expectTwo) { r, g, b ->
            val mx = maxOf(r, g, b)
            val mn = minOf(r, g, b)
            (mx - mn) >= 60 && mx >= 110
        }
    }

    // Um teste de pixel com a sua propria caixa: conta so os pixels do
    // teste e valida o formato (altura, aspecto, centro). O piso de
    // hRatio e 0.12 porque o digito sozinho ocupa ~25% da altura da
    // ROI; o circulo (88%) continua passando. O teto 0.97 rejeita
    // flash total.
    private fun checkPixels(
        bmp: Bitmap,
        x0: Float,
        x1: Float,
        y0: Float,
        y1: Float,
        expectTwo: Boolean,
        matches: (r: Int, g: Int, b: Int) -> Boolean
    ): Boolean {
        val sx = (bmp.width * x0).toInt().coerceIn(0, bmp.width - 1)
        val ex = (bmp.width * x1).toInt().coerceIn(sx + 1, bmp.width)
        val sy = (bmp.height * y0).toInt().coerceIn(0, bmp.height - 1)
        val ey = (bmp.height * y1).toInt().coerceIn(sy + 1, bmp.height)

        var minX = ex
        var maxX = sx
        var minY = ey
        var maxY = sy
        var count = 0
        var sumX = 0L
        val roiW = ex - sx
        val roiH = ey - sy

        for (y in sy until ey) {
            for (x in sx until ex) {
                val c = bmp.getPixel(x, y)
                val r = Color.red(c)
                val g = Color.green(c)
                val b = Color.blue(c)
                if (matches(r, g, b)) {
                    count++
                    sumX += (x - sx)
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
            }
        }

        if (count < 12) return false
        val boxW = (maxX - minX + 1).coerceAtLeast(1)
        val boxH = (maxY - minY + 1).coerceAtLeast(1)
        val hRatio = boxH.toFloat() / roiH.toFloat()
        if (hRatio < 0.12f || hRatio > 0.97f) return false

        val meanX = (sumX.toFloat() / count.toFloat()) / roiW.toFloat()
        if (abs(meanX - 0.50f) > 0.30f) return false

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


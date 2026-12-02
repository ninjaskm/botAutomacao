package com.matheus.bot

import android.graphics.Bitmap
import android.graphics.Color
import kotlin.math.abs
import kotlin.math.max

data class SpecialHudState(
    val p1: Int,
    val p2: Int,
    val ult: Int,
    val p1ByNumber: Boolean,
    val p2ByNumber: Boolean,
    val ultByIcon: Boolean
) {
    fun toFloatArray(): FloatArray = floatArrayOf(p1 / 100f, p2 / 100f, ult / 100f)
}

object SpecialHudDetector {

    fun analyze(bitmap: Bitmap): SpecialHudState {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= 0 || h <= 0) return SpecialHudState(0, 0, 0, false, false, false)

        // 1) PRINCIPAL: Numero vermelho '1' (centro ~0.349) e '2' (centro ~0.232) + emblema Ult (centro ~0.116)
        val hasNum1 = detectRedDigit(bitmap, x0 = 0.320f, x1 = 0.378f, y0 = 0.890f, y1 = 0.956f, expectTwo = false)
        val hasNum2 = detectRedDigit(bitmap, x0 = 0.202f, x1 = 0.262f, y0 = 0.890f, y1 = 0.956f, expectTwo = true)
        val hasUltCrest = detectUltWingCrest(bitmap, x0 = 0.082f, x1 = 0.152f, yWing0 = 0.864f, yWing1 = 0.893f)

        // 2) SECUNDARIO: Preenchimento horizontal da barra (0..100%) por contraste adaptativo (ignora brilho 100%)
        val fillP1 = measureBarFill(bitmap, x0 = 0.294f, x1 = 0.398f, y0 = 0.908f, y1 = 0.932f)
        val fillP2 = measureBarFill(bitmap, x0 = 0.177f, x1 = 0.281f, y0 = 0.908f, y1 = 0.932f)
        val fillUlt = measureBarFill(bitmap, x0 = 0.060f, x1 = 0.164f, y0 = 0.908f, y1 = 0.932f)

        val p1 = if (hasNum1 || fillP1 >= 94) 100 else fillP1
        val p2 = if (hasNum2 || fillP2 >= 94) 100 else fillP2
        val ult = if (hasUltCrest || fillUlt >= 94) 100 else fillUlt

        return SpecialHudState(
            p1 = p1,
            p2 = p2,
            ult = ult,
            p1ByNumber = hasNum1,
            p2ByNumber = hasNum2,
            ultByIcon = hasUltCrest
        )
    }

    private fun detectRedDigit(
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

        var minX = ex
        var maxX = sx
        var minY = ey
        var maxY = sy
        var redCount = 0
        var sumX = 0L
        val roiW = ex - sx
        val roiH = ey - sy

        for (y in sy until ey) {
            for (x in sx until ex) {
                val c = bmp.getPixel(x, y)
                val r = Color.red(c)
                val g = Color.green(c)
                val b = Color.blue(c)
                if (r >= 110 && (r - g) >= 32 && (r - b) >= 28) {
                    redCount++
                    sumX += (x - sx)
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
            }
        }

        if (redCount < 12) return false
        val boxW = (maxX - minX + 1).coerceAtLeast(1)
        val boxH = (maxY - minY + 1).coerceAtLeast(1)
        val hRatio = boxH.toFloat() / roiH.toFloat()
        if (hRatio < 0.34f || hRatio > 0.92f) return false

        val meanX = (sumX.toFloat() / redCount.toFloat()) / roiW.toFloat()
        if (abs(meanX - 0.50f) > 0.30f) return false

        val aspect = boxW.toFloat() / boxH.toFloat()
        return if (expectTwo) {
            aspect in 0.42f..1.15f
        } else {
            aspect in 0.12f..0.62f
        }
    }

    private fun detectUltWingCrest(
        bmp: Bitmap,
        x0: Float,
        x1: Float,
        yWing0: Float,
        yWing1: Float
    ): Boolean {
        val sx = (bmp.width * x0).toInt().coerceIn(0, bmp.width - 1)
        val ex = (bmp.width * x1).toInt().coerceIn(sx + 1, bmp.width)
        val sy = (bmp.height * yWing0).toInt().coerceIn(0, bmp.height - 1)
        val ey = (bmp.height * yWing1).toInt().coerceIn(sy + 1, bmp.height)

        var brightWingPixels = 0
        var total = 0
        for (y in sy until ey) {
            for (x in sx until ex) {
                val c = bmp.getPixel(x, y)
                val luma = (Color.red(c) * 299 + Color.green(c) * 587 + Color.blue(c) * 114) / 1000
                if (luma >= 115) brightWingPixels++
                total++
            }
        }
        return total > 0 && (brightWingPixels.toFloat() / total.toFloat()) >= 0.22f
    }

    private fun measureBarFill(
        bmp: Bitmap,
        x0: Float,
        x1: Float,
        y0: Float,
        y1: Float
    ): Int {
        val sx = (bmp.width * x0).toInt().coerceIn(0, bmp.width - 1)
        val ex = (bmp.width * x1).toInt().coerceIn(sx + 1, bmp.width)
        val sy = (bmp.height * y0).toInt().coerceIn(0, bmp.height - 1)
        val ey = (bmp.height * y1).toInt().coerceIn(sy + 1, bmp.height)

        val cols = ex - sx
        val rows = ey - sy
        if (cols <= 0 || rows <= 0) return 0

        val colLuma = IntArray(cols)
        val colRed = BooleanArray(cols)
        var minLuma = 255

        for (dx in 0 until cols) {
            var sumL = 0
            var redHits = 0
            for (dy in 0 until rows) {
                val c = bmp.getPixel(sx + dx, sy + dy)
                val r = Color.red(c)
                val g = Color.green(c)
                val b = Color.blue(c)
                val l = (r * 299 + g * 587 + b * 114) / 1000
                sumL += l
                if (r >= 110 && r - g >= 32) redHits++
            }
            val avg = sumL / rows
            colLuma[dx] = avg
            colRed[dx] = redHits >= max(1, rows / 3)
            if (avg < minLuma) minLuma = avg
        }

        val dynamicCutoff = max(108, minLuma + 42)
        var filledCols = 0
        var emptyStreak = 0
        for (dx in 0 until cols) {
            if (colLuma[dx] >= dynamicCutoff || colRed[dx]) {
                filledCols++
                emptyStreak = 0
            } else {
                emptyStreak++
                if (emptyStreak >= 5 && filledCols > 0) break
            }
        }
        return ((filledCols.toFloat() / cols.toFloat()) * 100f).toInt().coerceIn(0, 100)
    }
}
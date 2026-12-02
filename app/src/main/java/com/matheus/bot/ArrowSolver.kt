package com.matheus.bot

import android.graphics.Bitmap
import android.graphics.Color
import androidx.core.graphics.get
import kotlinx.coroutines.delay

object ArrowSolver {
    suspend fun execute(
        initialDirection: SwipeDirection,
        deadline: Long,
        gestureDriver: GestureDriver,
        captureFrame: (() -> Bitmap?)?
    ) {
        var currentDir = initialDirection
        while (System.currentTimeMillis() < deadline) {
            if (captureFrame != null) {
                val bmp = captureFrame()
                if (bmp != null) {
                    try {
                        currentDir = detectDirectionFromBitmap(bmp)
                    } finally {
                        if (!bmp.isRecycled) bmp.recycle()
                    }
                }
            }
            val (start, end) = arrowVector(currentDir)
            repeat(6) { idx ->
                if (System.currentTimeMillis() >= deadline) return@repeat
                if (idx > 0) delay(3L)
                gestureDriver.swipe(start, end, durationMs = 22L)
            }
            delay(4L)
        }
    }

    private fun detectDirectionFromBitmap(bitmap: Bitmap): SwipeDirection {
        fun blueWhiteEnergy(nx: Float, ny: Float): Float {
            val x = (nx * (bitmap.width - 1)).toInt().coerceIn(0, bitmap.width - 1)
            val y = (ny * (bitmap.height - 1)).toInt().coerceIn(0, bitmap.height - 1)
            val c = bitmap[x, y]
            val r = Color.red(c) / 255f
            val g = Color.green(c) / 255f
            val b = Color.blue(c) / 255f
            return (b * 0.60f) + (g * 0.25f) + (r * 0.15f)
        }

        val downHead = blueWhiteEnergy(0.555f, 0.64f) + blueWhiteEnergy(0.615f, 0.64f) +
            blueWhiteEnergy(0.585f, 0.67f) + blueWhiteEnergy(0.585f, 0.72f)
        val upHead = blueWhiteEnergy(0.555f, 0.34f) + blueWhiteEnergy(0.615f, 0.34f) +
            blueWhiteEnergy(0.585f, 0.31f) + blueWhiteEnergy(0.585f, 0.26f)
        val leftHead = blueWhiteEnergy(0.47f, 0.44f) + blueWhiteEnergy(0.47f, 0.56f) +
            blueWhiteEnergy(0.44f, 0.50f) + blueWhiteEnergy(0.41f, 0.50f)
        val rightHead = blueWhiteEnergy(0.70f, 0.44f) + blueWhiteEnergy(0.70f, 0.56f) +
            blueWhiteEnergy(0.73f, 0.50f) + blueWhiteEnergy(0.76f, 0.50f)

        val best = maxOf(downHead, upHead, leftHead, rightHead)
        return when (best) {
            upHead -> SwipeDirection.UP
            leftHead -> SwipeDirection.LEFT
            rightHead -> SwipeDirection.RIGHT
            else -> SwipeDirection.DOWN
        }
    }

    private fun arrowVector(direction: SwipeDirection): Pair<NormPoint, NormPoint> {
        return when (direction) {
            SwipeDirection.DOWN -> NormPoint(0.585f, 0.30f) to NormPoint(0.585f, 0.70f)
            SwipeDirection.UP -> NormPoint(0.585f, 0.70f) to NormPoint(0.585f, 0.30f)
            SwipeDirection.LEFT -> NormPoint(0.73f, 0.50f) to NormPoint(0.43f, 0.50f)
            SwipeDirection.RIGHT -> NormPoint(0.43f, 0.50f) to NormPoint(0.73f, 0.50f)
        }
    }
}
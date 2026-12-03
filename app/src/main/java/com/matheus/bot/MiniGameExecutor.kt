
package com.matheus.bot

import android.graphics.Bitmap
import android.graphics.Color
import androidx.core.graphics.get

object MiniGameExecutor {

    suspend fun execute(
        hint: MiniGameHint,
        timeLimitMs: Long,
        gestureDriver: GestureDriver,
        captureFrame: (() -> Bitmap?)? = null
    ) {
        val now = System.currentTimeMillis()
        // Usa o limite inteiro (2600 ms): o maximo possivel de arrastos
        // ou cliques dentro do minigame. Antes cortava em 1800 ms.
        val deadline = now + timeLimitMs

        val stillActive: (() -> Boolean)? = if (captureFrame != null) {
            {
                val bmp = captureFrame()
                if (bmp == null) {
                    true
                } else {
                    try {
                        hasActiveMiniGameVisual(bmp, hint)
                    } finally {
                        if (!bmp.isRecycled) bmp.recycle()
                    }
                }
            }
        } else null

        when (hint.kind) {
            MiniGameKind.BAR,
            MiniGameKind.TAP_CIRCLE -> TapSpam.execute(hint.targetPoint, deadline, gestureDriver, stillActive)
            MiniGameKind.PING_PONG -> PingPongSolver.execute(hint.targetPoint, gestureDriver, captureFrame)
            MiniGameKind.ARROW -> ArrowSolver.execute(hint.arrowDirection, deadline, gestureDriver, captureFrame)
            MiniGameKind.NONE -> Unit
        }
    }

    private fun hasActiveMiniGameVisual(bitmap: Bitmap, hint: MiniGameHint): Boolean {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= 0 || h <= 0) return false
        val cx = (hint.targetPoint.x * (w - 1)).toInt().coerceIn(0, w - 1)
        val cy = (hint.targetPoint.y * (h - 1)).toInt().coerceIn(0, h - 1)
        var brightPixels = 0
        for (dx in -12..12 step 6) {
            for (dy in -12..12 step 6) {
                val x = (cx + dx).coerceIn(0, w - 1)
                val y = (cy + dy).coerceIn(0, h - 1)
                val c = bitmap[x, y]
                if (Color.red(c) > 180 && Color.green(c) > 180 && Color.blue(c) > 200) {
                    brightPixels++
                }
            }
        }
        return brightPixels >= 2
    }
}


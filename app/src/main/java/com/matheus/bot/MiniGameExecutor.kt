package com.matheus.bot

import android.graphics.Bitmap
import android.graphics.Color
import androidx.core.graphics.get
import kotlinx.coroutines.delay
import kotlin.math.abs

object MiniGameExecutor {

    suspend fun execute(
        hint: MiniGameHint,
        timeLimitMs: Long,
        gestureDriver: GestureDriver,
        captureFrame: (() -> Bitmap?)? = null
    ) {
        val now = System.currentTimeMillis()
        val deadline = now + timeLimitMs.coerceAtMost(PowerPolicy.MINIGAME_EXECUTION_LIMIT_MS)

        when (hint.kind) {
            MiniGameKind.BAR,
            MiniGameKind.TAP_CIRCLE -> {
                while (System.currentTimeMillis() < deadline) {
                    gestureDriver.tap(hint.targetPoint)
                    if (System.currentTimeMillis() < deadline) {
                        gestureDriver.tap(hint.targetPoint)
                    }
                    delay(1L)
                }
            }

            MiniGameKind.PING_PONG -> {
                executePingPongPredictive(hint.targetPoint, gestureDriver, captureFrame)
            }

            MiniGameKind.ARROW -> {
                executeArrowDynamic(hint.arrowDirection, deadline, gestureDriver, captureFrame)
            }

            MiniGameKind.NONE -> Unit
        }
    }

    private suspend fun executePingPongPredictive(
        targetPoint: NormPoint,
        gestureDriver: GestureDriver,
        captureFrame: (() -> Bitmap?)?
    ) {
        if (captureFrame == null) {
            delay(160L)
            gestureDriver.tap(targetPoint)
            return
        }

        val centerY = 0.500f
        val minTrackY = 0.285f
        val maxTrackY = 0.715f
        val trackSpan = maxTrackY - minTrackY

        val startMs = System.currentTimeMillis()
        val observeDeadline = startMs + 1500L
        val samples = mutableListOf<Pair<Long, Float>>()

        while (System.currentTimeMillis() < observeDeadline) {
            val bmp = captureFrame()
            val sampleTime = System.currentTimeMillis()
            if (bmp != null) {
                val markerY = try {
                    findPingPongMarkerY(bmp)
                } finally {
                    if (!bmp.isRecycled) bmp.recycle()
                }

                if (markerY != null) {
                    samples.add(sampleTime to markerY)

                    // Se ja estiver praticamente no centro, toca imediatamente
                    if (abs(markerY - centerY) <= 0.022f && samples.size >= 2) {
                        gestureDriver.tap(targetPoint)
                        return
                    }

                    // Com pelo menos 3 amostras, calcula velocidade e estima chegada ao centro
                    if (samples.size >= 3) {
                        val (tPrev, yPrev) = samples[samples.size - 2]
                        val dt = (sampleTime - tPrev).coerceAtLeast(1L).toFloat()
                        val dy = markerY - yPrev
                        val vy = dy / dt // unidades normalizadas por ms

                        if (abs(vy) in 0.00015f..0.0035f) {
                            val movingTowardCenter = (markerY < centerY && vy > 0f) || (markerY > centerY && vy < 0f)
                            val predictedWaitMs = if (movingTowardCenter) {
                                (abs(centerY - markerY) / abs(vy)).toLong()
                            } else {
                                // Vai bater na extremidade e voltar ao centro
                                val distToEdge = if (vy > 0f) (maxTrackY - markerY) else (markerY - minTrackY)
                                val distBackToCenter = trackSpan * 0.5f
                                ((distToEdge + distBackToCenter) / abs(vy)).toLong()
                            }

                            val remainingWindow = observeDeadline - System.currentTimeMillis()
                            if (predictedWaitMs in 35L..remainingWindow) {
                                delay((predictedWaitMs - 25L).coerceAtLeast(10L))
                                gestureDriver.tap(targetPoint)
                                return
                            }
                        }
                    }
                }
            }
            delay(45L)
        }

        // Fallback ao encerrar a janela de 1.5s
        gestureDriver.tap(targetPoint)
    }

    private fun findPingPongMarkerY(bitmap: Bitmap): Float? {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= 0 || h <= 0) return null

        val xCenter = (0.585f * (w - 1)).toInt().coerceIn(0, w - 1)
        val xLeft = (0.578f * (w - 1)).toInt().coerceIn(0, w - 1)
        val xRight = (0.592f * (w - 1)).toInt().coerceIn(0, w - 1)

        var bestY = -1
        var bestScore = 0f

        val yStart = (0.285f * h).toInt().coerceIn(0, h - 1)
        val yEnd = (0.715f * h).toInt().coerceIn(0, h - 1)

        for (y in yStart..yEnd step 2) {
            var rowEnergy = 0f
            for (x in listOf(xLeft, xCenter, xRight)) {
                val c = bitmap[x, y]
                val r = Color.red(c) / 255f
                val g = Color.green(c) / 255f
                val b = Color.blue(c) / 255f
                // Marcador branco/ciano brilhante dentro do trilho escuro
                val lum = 0.299f * r + 0.587f * g + 0.114f * b
                val cyanBoost = (b - r).coerceAtLeast(0f) * 0.35f
                rowEnergy += lum + cyanBoost
            }
            if (rowEnergy > bestScore) {
                bestScore = rowEnergy
                bestY = y
            }
        }

        return if (bestY >= 0 && bestScore > 1.65f) {
            bestY.toFloat() / (h - 1).coerceAtLeast(1)
        } else {
            null
        }
    }

    private suspend fun executeArrowDynamic(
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
                        currentDir = detectArrowDirectionFromBitmap(bmp)
                    } finally {
                        if (!bmp.isRecycled) bmp.recycle()
                    }
                }
            }
            val (start, end) = arrowVector(currentDir)
            gestureDriver.swipe(start, end, durationMs = 60L)
            if (System.currentTimeMillis() < deadline) {
                delay(15L)
                gestureDriver.swipe(start, end, durationMs = 60L)
            }
            delay(20L)
        }
    }

    private fun detectArrowDirectionFromBitmap(bitmap: Bitmap): SwipeDirection {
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
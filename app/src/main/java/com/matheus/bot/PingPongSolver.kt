package com.matheus.bot

import android.graphics.Bitmap
import android.graphics.Color
import androidx.core.graphics.get
import kotlinx.coroutines.delay
import kotlin.math.abs

object PingPongSolver {
    suspend fun execute(
        targetPoint: NormPoint,
        gestureDriver: GestureDriver,
        captureFrame: (() -> Bitmap?)?
    ) {
        if (captureFrame == null) {
            delay(140L)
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
        var lastVySign = 0

        while (System.currentTimeMillis() < observeDeadline) {
            val bmp = captureFrame()
            val sampleTime = System.currentTimeMillis()
            if (bmp != null) {
                val markerY = try {
                    findMarkerY(bmp)
                } finally {
                    if (!bmp.isRecycled) bmp.recycle()
                }

                if (markerY != null) {
                    if (abs(markerY - centerY) <= 0.036f) {
                        gestureDriver.tap(targetPoint)
                        return
                    }

                    if (samples.isNotEmpty()) {
                        val (tPrev, yPrev) = samples.last()
                        val dt = (sampleTime - tPrev).coerceAtLeast(1L).toFloat()
                        val dy = markerY - yPrev
                        val vy = dy / dt
                        val vySign = when {
                            vy > 0.00012f -> 1
                            vy < -0.00012f -> -1
                            else -> 0
                        }

                        if (vySign != 0 && lastVySign != 0 && vySign != lastVySign) {
                            samples.clear()
                        }
                        if (vySign != 0) {
                            lastVySign = vySign
                        }

                        samples.add(sampleTime to markerY)
                        if (samples.size > 6) {
                            samples.removeAt(0)
                        }

                        if (samples.size >= 2 && abs(vy) in 0.00015f..0.0040f) {
                            val movingTowardCenter = (markerY < centerY && vy > 0f) || (markerY > centerY && vy < 0f)
                            val predictedWaitMs = if (movingTowardCenter) {
                                (abs(centerY - markerY) / abs(vy)).toLong()
                            } else {
                                val distToEdge = if (vy > 0f) (maxTrackY - markerY) else (markerY - minTrackY)
                                val distBackToCenter = trackSpan * 0.5f
                                ((distToEdge + distBackToCenter) / abs(vy)).toLong()
                            }

                            val remainingWindow = observeDeadline - System.currentTimeMillis()
                            if (predictedWaitMs in 22L..remainingWindow) {
                                delay((predictedWaitMs - 18L).coerceAtLeast(6L))
                                gestureDriver.tap(targetPoint)
                                return
                            }
                        }
                    } else {
                        samples.add(sampleTime to markerY)
                    }
                }
            }
            delay(12L)
        }

        gestureDriver.tap(targetPoint)
    }

    private fun findMarkerY(bitmap: Bitmap): Float? {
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
}

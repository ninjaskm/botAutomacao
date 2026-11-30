package com.matheus.bot

import kotlinx.coroutines.delay

/**
 * RF-12: Executa os 4 minigames calibrados pelos prints:
 * - BAR: toque rápido em (0.585, 0.62)
 * - TAP_CIRCLE: toque rápido no círculo (0.625, 0.49)
 * - PING_PONG: toque de precisão na barra central (0.585, 0.51)
 * - ARROW: arrasto rápido no eixo da seta (0.585, 0.28 -> 0.72)
 */
object MiniGameExecutor {

    suspend fun execute(
        hint: MiniGameHint,
        timeLimitMs: Long,
        gestureDriver: GestureDriver
    ) {
        val deadline = System.currentTimeMillis() + timeLimitMs.coerceAtMost(PowerPolicy.MINIGAME_EXECUTION_LIMIT_MS)
        when (hint.kind) {
            MiniGameKind.BAR,
            MiniGameKind.TAP_CIRCLE -> {
                while (System.currentTimeMillis() < deadline) {
                    gestureDriver.tap(hint.targetPoint)
                    delay(55L)
                }
            }
            MiniGameKind.PING_PONG -> {
                delay(180L)
                gestureDriver.tap(hint.targetPoint)
            }
            MiniGameKind.ARROW -> {
                val (start, end) = arrowVector(hint.arrowDirection)
                gestureDriver.swipe(start, end, durationMs = 110L)
            }
            MiniGameKind.NONE -> Unit
        }
    }

    private fun arrowVector(direction: SwipeDirection): Pair<NormPoint, NormPoint> {
        return when (direction) {
            SwipeDirection.DOWN -> NormPoint(0.585f, 0.28f) to NormPoint(0.585f, 0.72f)
            SwipeDirection.UP -> NormPoint(0.585f, 0.72f) to NormPoint(0.585f, 0.28f)
            SwipeDirection.LEFT -> NormPoint(0.72f, 0.50f) to NormPoint(0.42f, 0.50f)
            SwipeDirection.RIGHT -> NormPoint(0.42f, 0.50f) to NormPoint(0.72f, 0.50f)
        }
    }
}

package com.matheus.bot

import kotlinx.coroutines.delay

/**
 * Executa os 4 minigames calibrados pelos prints:
 * - BAR: toque rapido na base da barra vertical (0.585, 0.655)
 * - TAP_CIRCLE: toque rapido no circulo central (0.625, 0.490)
 * - PING_PONG: toque de precisao no alvo central (0.585, 0.500)
 * - ARROW: arrasto rapido na direcao da seta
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
                    delay(45L)
                }
            }
            MiniGameKind.PING_PONG -> {
                delay(160L)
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
            SwipeDirection.LEFT -> NormPoint(0.73f, 0.50f) to NormPoint(0.43f, 0.50f)
            SwipeDirection.RIGHT -> NormPoint(0.43f, 0.50f) to NormPoint(0.73f, 0.50f)
        }
    }
}
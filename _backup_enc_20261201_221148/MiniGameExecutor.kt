package com.matheus.bot

import android.graphics.Bitmap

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
            MiniGameKind.TAP_CIRCLE -> TapSpam.execute(hint.targetPoint, deadline, gestureDriver)
            MiniGameKind.PING_PONG -> PingPongSolver.execute(hint.targetPoint, gestureDriver, captureFrame)
            MiniGameKind.ARROW -> ArrowSolver.execute(hint.arrowDirection, deadline, gestureDriver, captureFrame)
            MiniGameKind.NONE -> Unit
        }
    }
}
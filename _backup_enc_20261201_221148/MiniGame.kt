package com.matheus.bot

enum class MiniGameKind {
    NONE,
    PING_PONG,
    ARROW,
    TAP_CIRCLE,
    BAR
}

enum class SwipeDirection {
    DOWN,
    UP,
    LEFT,
    RIGHT
}

data class MiniGameHint(
    val kind: MiniGameKind = MiniGameKind.NONE,
    val targetPoint: NormPoint = NormPoint(0.585f, 0.50f),
    val arrowDirection: SwipeDirection = SwipeDirection.DOWN
)
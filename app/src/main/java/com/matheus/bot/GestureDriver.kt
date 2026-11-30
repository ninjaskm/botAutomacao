package com.matheus.bot

/** Abstração de execução de gestos (implementada pelo BotAccessibilityService). */
interface GestureDriver {
    val lastGestureAtMs: Long
    fun isTargetGameForeground(): Boolean
    suspend fun tap(point: NormPoint): Boolean
    suspend fun swipe(start: NormPoint, end: NormPoint, durationMs: Long): Boolean
}

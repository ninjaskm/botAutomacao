package com.matheus.bot

/** Abstracao de execucao de gestos (implementada pelo BotAccessibilityService). */
interface GestureDriver {
    val lastGestureAtMs: Long
    fun isTargetGameForeground(): Boolean
    suspend fun tap(point: NormPoint): Boolean
    suspend fun swipe(start: NormPoint, end: NormPoint, durationMs: Long): Boolean
    suspend fun dragCard(start: NormPoint, end: NormPoint, holdMs: Long = 220L, moveMs: Long = 520L): Boolean
}
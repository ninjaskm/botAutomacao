package com.matheus.bot

import kotlinx.coroutines.delay

object TapSpam {
    suspend fun execute(
        targetPoint: NormPoint,
        deadline: Long,
        gestureDriver: GestureDriver,
        shouldContinue: (() -> Boolean)? = null
    ) {
        var checks = 0
        while (System.currentTimeMillis() < deadline) {
            if (checks > 2 && shouldContinue != null && !shouldContinue()) {
                break
            }
            gestureDriver.tap(targetPoint)
            if (System.currentTimeMillis() < deadline) {
                gestureDriver.tap(targetPoint)
            }
            checks++
            delay(1L)
        }
    }
}
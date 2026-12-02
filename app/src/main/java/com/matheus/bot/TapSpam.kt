package com.matheus.bot

import kotlinx.coroutines.delay

object TapSpam {
    suspend fun execute(
        targetPoint: NormPoint,
        deadline: Long,
        gestureDriver: GestureDriver
    ) {
        while (System.currentTimeMillis() < deadline) {
            gestureDriver.tap(targetPoint)
            if (System.currentTimeMillis() < deadline) {
                gestureDriver.tap(targetPoint)
            }
            delay(1L)
        }
    }
}
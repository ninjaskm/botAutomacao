package com.matheus.bot

sealed interface ScreenAction {
    data class Tap(val point: NormPoint, val label: String, val reason: String, val postDelayMs: Long = 280L) : ScreenAction
    data class Swipe(
        val start: NormPoint,
        val end: NormPoint,
        val durationMs: Long,
        val reason: String,
        val postDelayMs: Long = 300L,
        val isCardDrag: Boolean = false
    ) : ScreenAction
    data class RunComboCycle(val plan: ComboCyclePlan, val reason: String) : ScreenAction
    data class TriggerPower(val powerIndex: Int, val point: NormPoint, val reason: String) : ScreenAction
    data class RunMiniGame(val hint: MiniGameHint, val timeLimitMs: Long, val reason: String) : ScreenAction
    data class Wait(val reason: String, val delayMs: Long = 350L) : ScreenAction
    data class Stop(val uiMessage: String, val reason: String) : ScreenAction
}

interface ScreenModule {
    val id: Sc
    fun matches(screen: ScreenSnapshot): Boolean
    fun decide(screen: ScreenSnapshot, state: BotRuntimeState, config: BotConfig): ScreenAction
}
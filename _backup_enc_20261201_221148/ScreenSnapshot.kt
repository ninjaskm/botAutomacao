package com.matheus.bot

enum class TeamSlotState {
    EMPTY,
    ALIVE,
    DEAD
}

data class RosterCardInfo(
    val index: Int,
    val centerX: Float,
    val subName: String = "",
    val name: String,
    val fullText: String,
    val isAvailable: Boolean
)

data class GearCardInfo(
    val index: Int,
    val centerX: Float,
    val name: String
)

data class ScreenSnapshot(
    val timestampMs: Long,
    val words: List<OcrWord>,
    val isCombatHudDetected: Boolean = false,
    val isJokerLastLaughDetected: Boolean = false,
    val powerBrightness: FloatArray = floatArrayOf(0f, 0f, 0f),
    val miniGame: MiniGameHint = MiniGameHint(),
    val isConfirmButtonEnabled: Boolean = false,
    val emptySlotsCount: Int = 0,
    val teamSlots: List<TeamSlotState> = emptyList(),
    val topSlotHeroes: List<String> = emptyList(),
    val rosterCards: List<RosterCardInfo> = emptyList(),
    val equippedTopGears: List<String> = emptyList(),
    val gearCards: List<GearCardInfo> = emptyList()
) {
    val detectedMiniGame: MiniGameKind get() = miniGame.kind

    val hasOpenOrDeadTeamSlot: Boolean
        get() = teamSlots.any { it == TeamSlotState.EMPTY || it == TeamSlotState.DEAD }

    fun findWord(
        vararg keywords: String,
        xRange: ClosedFloatingPointRange<Float> = 0f..1f,
        yRange: ClosedFloatingPointRange<Float> = 0f..1f
    ): OcrWord? {
        val targets = keywords.map { OcrWord.normalizeText(it) }
        return words.firstOrNull { word ->
            word.bounds.centerX in xRange &&
                word.bounds.centerY in yRange &&
                targets.any { target -> word.normalized.contains(target) }
        }
    }

    fun hasWord(
        vararg keywords: String,
        xRange: ClosedFloatingPointRange<Float> = 0f..1f,
        yRange: ClosedFloatingPointRange<Float> = 0f..1f
    ): Boolean = findWord(*keywords, xRange = xRange, yRange = yRange) != null
}
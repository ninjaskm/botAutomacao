package com.matheus.bot

import java.text.Normalizer

enum class Sc {
    HOME,
    LOBBY_VIVO,
    LOBBY_MORTO,
    BATALHA_LUTAR,
    EQUIPE_VAZIA,
    SUBSTITUICOES,
    DETALHE,
    EQUIPAMENTO,
    CONFIRMA,
    AVANCAR,
    CONTINUAR,
    FECHAR,
    ZONA_FANTASMA,
    ROLETA,
    CORINGA_LAST_LAUGH,
    COMBATE,
    DESCONHECIDA
}

data class NormPoint(val x: Float, val y: Float)

data class NormRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
) {
    val centerX: Float get() = (left + right) / 2f
    val centerY: Float get() = (top + bottom) / 2f

    fun contains(x: Float, y: Float): Boolean =
        x in left..right && y in top..bottom
}

data class OcrWord(
    val rawText: String,
    val bounds: NormRect
) {
    val normalized: String = normalizeText(rawText)

    companion object {
        fun normalizeText(input: String): String {
            val noAccents = Normalizer.normalize(input, Normalizer.Form.NFD)
                .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
            return noAccents.uppercase().trim()
        }
    }
}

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

data class BotRuntimeState(
    val fightsStarted: Int = 0,
    val combatStartedAtMs: Long = 0L,
    val lastCombatSeenAtMs: Long = 0L,
    val evWindowUntilMs: Long = 0L,
    val hasBackupTeamAvailable: Boolean = true,
    val lastGestureAtMs: Long = 0L,
    val idleMarkAtMs: Long = 0L,
    val lastMenuTapLabel: String? = null,
    val lastMenuTapAtMs: Long = 0L,
    val ghostZoneSwipedThisEntry: Boolean = false,
    val needsEquipmentCheckInCycle: Boolean = true,
    val pendingEquipmentSlots: List<Int> = listOf(0, 1, 2),
    val activeEquipmentSlot: Int = -1,
    val usingBackupTeam: Boolean = false,
    val equipmentVisitedInCurrentDetail: Boolean = false,
    val lastDraggedCardIndex: Int = -1,
    val sameCardDragAttempts: Int = 0,
    val rosterSkipOffset: Int = 0,
    val sweepDirectionForward: Boolean = true,
    val sweepPhaseStartedAtMs: Long = 0L,
    val stopRequestedAfterCollect: Boolean = false,
    val isCycleFinished: Boolean = false,
    val statusMessage: String = "Aguardando inÃ­cio"
)

data class BrainDebugSnapshot(
    val currentScreen: Sc,
    val actionSummary: String,
    val fightsStarted: Int,
    val isPaused: Boolean,
    val statusMessage: String
)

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



package com.matheus.bot

data class BotRuntimeState(
    val fightsStarted: Int = 0,
    val combatStartedAtMs: Long = 0L,
    val lastCombatSeenAtMs: Long = 0L,
    val evWindowUntilMs: Long = 0L,
    // Ultima vez que o P2 disparou (ms). O relogio dos 30 s conta a
    // partir dai: P3 e P1 so entram depois de 30 s sem o P2.
    val lastPower2AtMs: Long = 0L,
    val hasBackupTeamAvailable: Boolean = true,
    val lastGestureAtMs: Long = 0L,
    val idleMarkAtMs: Long = 0L,
    val lastMenuTapLabel: String? = null,
    val lastMenuTapAtMs: Long = 0L,
    val ghostZoneSwipedThisEntry: Boolean = false,
    val needsEquipmentCheckInCycle: Boolean = true,
    val pendingEquipmentSlots: List<Int> = listOf(0, 1, 2),
    // Slots que sairam do equipar sem confirmar (gear configurado mas
    // nao equipado): cada um tem direito a uma segunda visita. Na
    // segunda desistência sai da lista para nao travar o ciclo.
    val equipmentGiveUps: List<Int> = emptyList(),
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
val statusMessage: String = "Aguardando inicio"
)


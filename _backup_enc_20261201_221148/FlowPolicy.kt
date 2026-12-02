package com.matheus.bot

object FlowPolicy {

    const val CYCLE_FINISHED_MESSAGE = "Ciclo encerrado. Clique em Play para começar de novo."

    fun hasReachedFightTarget(state: BotRuntimeState, config: BotConfig): Boolean {
        val target = config.validated().fightTarget
        return target > 0 && state.fightsStarted >= target
    }

    fun shouldStopAndCollect(state: BotRuntimeState, config: BotConfig, isTeamDead: Boolean): Boolean {
        if (hasReachedFightTarget(state, config)) return true
        return isTeamDead && !state.hasBackupTeamAvailable
    }
}

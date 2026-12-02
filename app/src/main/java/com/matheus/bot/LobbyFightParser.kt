package com.matheus.bot

object LobbyFightParser {
    fun syncFromLobby(screen: ScreenSnapshot, state: BotRuntimeState): BotRuntimeState {
        val fightHeader = screen.words.firstOrNull {
            it.bounds.centerY in 0.0f..0.18f && it.normalized.contains("LUTA DE")
        } ?: return state

        val parsedFightNum = Regex("SOBREVIVENTE\\s*(\\d+)").find(fightHeader.normalized)
            ?.groupValues?.getOrNull(1)?.toIntOrNull()
            ?: Regex("(\\d+)").find(fightHeader.normalized)?.groupValues?.getOrNull(1)?.toIntOrNull()
            ?: return state

        if (parsedFightNum < 1) return state

        val completedFights = (parsedFightNum - 1).coerceAtLeast(0)
        val advanced = completedFights > state.fightsStarted
        val newRunStarted = parsedFightNum == 1 && state.fightsStarted > 1
        if (!advanced && !newRunStarted) return state

        return state.copy(
            fightsStarted = completedFights,
            hasBackupTeamAvailable = if (newRunStarted) true else state.hasBackupTeamAvailable,
            usingBackupTeam = if (newRunStarted) false else state.usingBackupTeam
        )
    }
}

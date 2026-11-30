package com.matheus.bot

import com.matheus.bot.screens.*

class ScreenClassifier(
    private val modules: List<ScreenModule>,
    private val fallbackModule: ScreenModule = UnknownScreen()
) {
    private val moduleMap: Map<Sc, ScreenModule> = modules.associateBy { it.id }

    init {
        require(moduleMap.size == modules.size) {
            "IDs duplicados registrados no ScreenClassifier."
        }
    }

    fun classify(screen: ScreenSnapshot): ScreenModule {
        if (screen.words.isEmpty() &&
            !screen.isCombatHudDetected &&
            !screen.isJokerLastLaughDetected &&
            screen.detectedMiniGame == MiniGameKind.NONE
        ) {
            return fallbackModule
        }
        return modules.firstOrNull { it.matches(screen) } ?: fallbackModule
    }

    fun getById(id: Sc): ScreenModule = moduleMap[id] ?: fallbackModule

    companion object {
        fun createDefault(): ScreenClassifier {
            val ordered = listOf(
                CombatScreen(),
                ReplacementScreen(),
                HomeScreen(),
                SurvivalLobbyScreen(aliveMode = true),
                SurvivalLobbyScreen(aliveMode = false),
                BattleSelectScreen(),
                TeamScreen(emptyMode = true),
                TeamScreen(emptyMode = false),
                CharacterDetailScreen(),
                EquipmentScreen(),
                RouletteScreen(),
                JokerLastLaughScreen(),
                GhostZoneScreen(),
                ProgressScreens(Sc.AVANCAR),
                ProgressScreens(Sc.CONTINUAR),
                ProgressScreens(Sc.FECHAR)
            )
            return ScreenClassifier(ordered, UnknownScreen())
        }
    }
}


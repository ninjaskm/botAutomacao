package com.matheus.bot.screens

import com.matheus.bot.*

class SurvivalLobbyScreen(private val aliveMode: Boolean) : ScreenModule {
    override val id: Sc = if (aliveMode) Sc.LOBBY_VIVO else Sc.LOBBY_MORTO

    private fun isLobbyHeader(screen: ScreenSnapshot): Boolean {
        return screen.hasWord("SOBREVIVENTE", "SUBREVIVEN", "SUDNEVIVEN", "SUBKEYIVEN", "JUBREYIVEN", "LUTA DE", yRange = 0.0f..0.18f) ||
            screen.hasWord("PARAR E RECEBER", "AUMENTO DE SAUDE", yRange = 0.72f..0.92f) ||
            findFightButton(screen) != null
    }

    private fun findFightButton(screen: ScreenSnapshot): OcrWord? {
        return screen.findWord(
            "LUTAR", "REPETIR",
            xRange = 0.44f..0.80f,
            yRange = 0.28f..0.66f
        )
    }

    private fun isEntireTeamDead(screen: ScreenSnapshot): Boolean {
        if (findFightButton(screen) != null) return false
        if (screen.teamSlots.size == 3 && screen.teamSlots.all { it == TeamSlotState.DEAD }) return true
        return screen.hasWord("EQUIPE", xRange = 0.28f..0.55f, yRange = 0.75f..0.92f) &&
            screen.hasWord("PARAR E RECEBER", "AUMENTO DE SAUDE", yRange = 0.72f..0.92f)
    }

    override fun matches(screen: ScreenSnapshot): Boolean {
        if (!isLobbyHeader(screen)) return false
        val deadTeam = isEntireTeamDead(screen)
        return if (aliveMode) !deadTeam else deadTeam
    }

    override fun decide(screen: ScreenSnapshot, state: BotRuntimeState, config: BotConfig): ScreenAction {
        val isDead = !aliveMode

        if (FlowPolicy.shouldStopAndCollect(state, config, isTeamDead = isDead)) {
            val collectBtn = screen.findWord("PARAR", "RECEBER", xRange = 0.65f..0.92f, yRange = 0.75f..0.92f)
            val point = collectBtn?.let { NormPoint(it.bounds.centerX, it.bounds.centerY) }
                ?: NormPoint(0.80f, 0.84f)
            return ScreenAction.Tap(
                point = point,
                label = "PARAR_E_RECEBER",
                reason = if (isDead) "Equipe eliminada sem reservas" else "Meta de lutas atingida"
            )
        }

        if (isDead && state.hasBackupTeamAvailable) {
            val teamBtn = screen.findWord("EQUIPE", xRange = 0.28f..0.55f, yRange = 0.75f..0.92f)
            val point = teamBtn?.let { NormPoint(it.bounds.centerX, it.bounds.centerY) }
                ?: NormPoint(0.41f, 0.84f)
            return ScreenAction.Tap(point, label = "EQUIPE", reason = "Abrir equipe para substituir time nocauteado")
        }

        if (aliveMode) {
            LobbyEquipmentSelector.nextActionIfNeeded(screen, state, config)?.let { return it }
        }

        val fightBtn = findFightButton(screen)
        val fightPoint = fightBtn?.let { NormPoint(it.bounds.centerX, it.bounds.centerY) }
            ?: NormPoint(0.60f, 0.47f)
        // Pausa de 2 s: a luta demora ~1-2 s para comecar depois do
        // toque e sem ela o bot tocava LUTAR de novo (2-3 toques
        // seguidos no relatorio).
        return ScreenAction.Tap(fightPoint, label = "LUTAR", reason = "Iniciar luta #${state.fightsStarted + 1}", postDelayMs = 2000L)
    }
}

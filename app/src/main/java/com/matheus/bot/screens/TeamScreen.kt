package com.matheus.bot.screens

import com.matheus.bot.*

class TeamScreen(private val emptyMode: Boolean) : ScreenModule {
    override val id: Sc = if (emptyMode) Sc.EQUIPE_VAZIA else Sc.SUBSTITUICOES
    private var emptySweeps = 0

    companion object {
        val TEAM_SLOT_X = listOf(0.10f, 0.27f, 0.45f)
        const val TEAM_SLOT_Y = 0.20f
        const val ROSTER_ROW_Y = 0.64f

        const val SEARCH_SWIPE_FROM_X = 0.58f
        const val SEARCH_SWIPE_TO_X = 0.28f
        const val SEARCH_SWIPE_DURATION_MS = 300L
        const val SCROLL_SETTLE_MS = 550L
        const val EQUIP_PAUSE_MS = 1600L

        val CREATE_BUTTON_CRIE_POINT = NormPoint(0.600f, 0.335f)
        val CONFIRM_BUTTON_C_POINT = NormPoint(0.700f, 0.260f)
    }

    private fun isSortMenuOpen(screen: ScreenSnapshot): Boolean =
        screen.hasWord("PROMOCAO", "OURO PRIMEIRO", "PRATA PRIMEIRO", "BRONZE PRIMEIRO", xRange = 0.65f..0.98f, yRange = 0.25f..0.88f)

    private fun isCreateTeamScreen(screen: ScreenSnapshot): Boolean {
        if (screen.hasWord("SUBSTITUICOES", "CONFIRMAR", yRange = 0.0f..0.42f)) return false
        return screen.hasWord("CRIE SUA EQUIPE", yRange = 0.0f..0.42f) ||
            (isSortMenuOpen(screen) && screen.hasWord("VOLTAR", xRange = 0.0f..0.32f, yRange = 0.85f..1.0f))
    }

    private fun isSubstitutionsScreen(screen: ScreenSnapshot): Boolean {
        if (isCreateTeamScreen(screen)) return false
        if (screen.hasWord("REPETIR", "LUTAR", "PARAR E RECEBER", "AUMENTO DE SAUDE", "SOBREVIVENTE")) {
            return false
        }

        val hasSubstHeader = screen.hasWord(
            "SUBSTITUICOES",
            "CONFIRMAR",
            "PELO MENOS UM",
            "PERSONAGEM VIVO",
            yRange = 0.04f..0.40f
        )
        val hasCancelAndSort = screen.hasWord("CANCELAR", xRange = 0.0f..0.32f, yRange = 0.85f..1.0f) &&
            screen.hasWord("CLASSIFICAR", "NIVEL", "DANO", "SAUDE", xRange = 0.72f..0.95f, yRange = 0.24f..0.42f)

        return hasSubstHeader || hasCancelAndSort
    }

    override fun matches(screen: ScreenSnapshot): Boolean {
        return (emptyMode && isCreateTeamScreen(screen)) || (!emptyMode && isSubstitutionsScreen(screen))
    }

    private fun resolveConfirmCriePoint(screen: ScreenSnapshot): NormPoint {
        return if (emptyMode) {
            val btn = screen.findWord("CRIE SUA EQUIPE", xRange = 0.54f..0.85f, yRange = 0.28f..0.40f)
            if (btn != null) {
                NormPoint(
                    x = (btn.bounds.left - 0.030f).coerceIn(0.585f, 0.620f),
                    y = btn.bounds.centerY.coerceIn(0.32f, 0.35f)
                )
            } else {
                CREATE_BUTTON_CRIE_POINT
            }
        } else {
            val btn = screen.findWord("CONFIRMAR", xRange = 0.62f..0.89f, yRange = 0.22f..0.33f)
            if (btn != null) {
                NormPoint(
                    x = (btn.bounds.left + 0.045f).coerceIn(0.675f, 0.725f),
                    y = btn.bounds.centerY.coerceIn(0.245f, 0.275f)
                )
            } else {
                CONFIRM_BUTTON_C_POINT
            }
        }
    }

    private fun noSubstitutionsLeft(screen: ScreenSnapshot): Boolean =
        screen.words.any { w ->
            w.normalized == "0" && w.bounds.centerX in 0.55f..0.67f && w.bounds.centerY in 0.06f..0.22f
        }

    private fun confirmAction(screen: ScreenSnapshot, slots: List<TeamSlotState>, why: String): ScreenAction {
        emptySweeps = 0
        if (emptyMode && slots.all { it == TeamSlotState.EMPTY }) {
            return ScreenAction.Wait("Slots vazios; aguardando personagens antes de clicar em CRIE", delayMs = 350L)
        }
        val hasAnyAlive = slots.any { it == TeamSlotState.ALIVE }
        if (!emptyMode && (!screen.isConfirmButtonEnabled || !hasAnyAlive)) {
            val cancelBtn = screen.findWord("CANCELAR", "VOLTAR", xRange = 0.0f..0.34f, yRange = 0.85f..1.0f)
            val cancelPoint = cancelBtn?.let { NormPoint(it.bounds.centerX, it.bounds.centerY) }
                ?: NormPoint(0.16f, 0.945f)
            return ScreenAction.Tap(
                point = cancelPoint,
                label = "CANCELAR_SUBSTITUICOES",
                reason = "$why -> sair via CANCELAR",
                postDelayMs = 750L
            )
        }
        return ScreenAction.Tap(
            point = resolveConfirmCriePoint(screen),
            label = "CONFIRMAR_EQUIPE",
            reason = why
        )
    }

    override fun decide(screen: ScreenSnapshot, state: BotRuntimeState, config: BotConfig): ScreenAction {
        if (isSortMenuOpen(screen)) {
            return ScreenAction.Tap(
                NormPoint(0.30f, 0.945f),
                "FECHAR_CLASSIFICAR",
                "Fechar menu de classificacao em area segura",
                postDelayMs = 400L
            )
        }

        val sinceLastGesture = screen.timestampMs - state.lastGestureAtMs
        if (state.sameCardDragAttempts > 0 && state.lastGestureAtMs > 0L && sinceLastGesture < EQUIP_PAUSE_MS) {
            return ScreenAction.Wait(
                "Pausa de 1.6s consolidando personagem no slot",
                delayMs = (EQUIP_PAUSE_MS - sinceLastGesture).coerceAtLeast(150L)
            )
        }

        val slots = if (screen.teamSlots.size == 3) {
            screen.teamSlots
        } else {
            listOf(TeamSlotState.EMPTY, TeamSlotState.EMPTY, TeamSlotState.EMPTY)
        }

        if (!emptyMode && noSubstitutionsLeft(screen)) {
            if (state.lastMenuTapLabel == "CONFIRMAR_EQUIPE" && (screen.timestampMs - state.lastMenuTapAtMs) < 1500L) {
                return ScreenAction.Wait("Aguardando fechar tela de substituicoes", delayMs = 350L)
            }
            return confirmAction(screen, slots, "Sem substituicoes restantes; confirmar")
        }

        val valid = config.validated()
        val slotTargets = (if (emptyMode) valid.team1Specs() else valid.team2Specs())
            .map { HeroTarget(it) }

        val placedTexts = slots.indices
            .map { screen.topSlotHeroes.getOrNull(it).orEmpty() }

        val nonEmptyTargets = slotTargets.filter { !it.isEmpty }
        val allConfiguredHeroesInPlace = nonEmptyTargets.isNotEmpty() &&
            nonEmptyTargets.all { target -> placedTexts.any { HeroMatching.coversTarget(it, target) } }

        if (allConfiguredHeroesInPlace) {
            return confirmAction(screen, slots, "Todos os personagens da equipe estao nos slots; clicar em CRIE")
        }

        val openSlots = slots.indices.filter { slots[it] == TeamSlotState.EMPTY || slots[it] == TeamSlotState.DEAD }
        if (openSlots.isEmpty() || (emptyMode && screen.isConfirmButtonEnabled)) {
            return confirmAction(
                screen,
                slots,
                "Equipe pronta; tocar em ${if (emptyMode) "CRIE" else "CONFIRMAR"}"
            )
        }

        val activeOpen = openSlots.filter { i ->
            val target = slotTargets.getOrNull(i)
            target != null && !target.isEmpty && placedTexts.none { HeroMatching.coversTarget(it, target) }
        }
        if (activeOpen.isEmpty()) {
            return confirmAction(screen, slots, "Nada mais a preencher nos slots abertos; clicar em CRIE")
        }

        val alivePlacedTexts = slots.indices
            .filter { slots[it] == TeamSlotState.ALIVE }
            .map { screen.topSlotHeroes.getOrNull(it).orEmpty() }

        val pairs: List<Pair<Int, RosterCardInfo>> = activeOpen.flatMap { slotIndex ->
            val target = slotTargets[slotIndex]
            if (alivePlacedTexts.any { HeroMatching.coversTarget(it, target) }) {
                emptyList()
            } else {
                screen.rosterCards
                    .filter { card ->
                        card.name.isNotBlank() &&
                            card.isAvailable &&
                            alivePlacedTexts.none { placed -> HeroMatching.coversTarget(placed, target) }
                    }
                    .mapNotNull { card -> HeroMatching.matchScore(card, target)?.let { card to it } }
                    .sortedWith(
                        compareBy(
                            { it.second },
                            { it.first.centerX }
                        )
                    )
                    .map { slotIndex to it.first }
            }
        }

        if (pairs.isNotEmpty()) {
            emptySweeps = 0
            val (slotIndex, card) = pairs[state.rosterSkipOffset % pairs.size]
            val slotStateLabel = if (slots[slotIndex] == TeamSlotState.DEAD) "morto" else "vazio"

            return ScreenAction.Swipe(
                start = NormPoint(card.centerX, ROSTER_ROW_Y),
                end = NormPoint(TEAM_SLOT_X[slotIndex], TEAM_SLOT_Y),
                durationMs = 450L,
                reason = "Equipar [${card.subName}] ${card.name} -> slot ${slotIndex + 1} ($slotStateLabel)",
                postDelayMs = EQUIP_PAUSE_MS,
                isCardDrag = true
            )
        }
        emptySweeps++
        if (emptySweeps >= 10) {
            return confirmAction(screen, slots, "Limite de busca sem encontrar carta atingido")
        }

        val phaseMs = minOf(valid.phaseSec, 20) * 1000L
        val elapsedInPhase = if (state.sweepPhaseStartedAtMs > 0L) {
            screen.timestampMs - state.sweepPhaseStartedAtMs
        } else {
            0L
        }
        val forward = if (elapsedInPhase >= phaseMs) !state.sweepDirectionForward else state.sweepDirectionForward
        val startX = if (forward) SEARCH_SWIPE_FROM_X else SEARCH_SWIPE_TO_X
        val endX = if (forward) SEARCH_SWIPE_TO_X else SEARCH_SWIPE_FROM_X
        val missingPreview = activeOpen.take(3).joinToString("/") { i ->
            val t = slotTargets[i]
            "S${i + 1}:" + listOf(t.spec.subName, t.spec.mainName).filter { it.isNotBlank() }.joinToString(" ")
        }

        return ScreenAction.Swipe(
            start = NormPoint(startX, ROSTER_ROW_Y),
            end = NormPoint(endX, ROSTER_ROW_Y),
            durationMs = SEARCH_SWIPE_DURATION_MS,
            reason = "Procurar $missingPreview (${if (forward) "proximos" else "voltar"})",
            postDelayMs = SCROLL_SETTLE_MS,
            isCardDrag = false
        )
    }
}

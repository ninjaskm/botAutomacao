package com.matheus.bot.screens

import com.matheus.bot.*

private class HeroTarget(val spec: SlotHeroSpec) {
    val subTokens: List<String> = tokenizeHeroText(spec.subName)
    val mainTokens: List<String> = tokenizeHeroText(spec.mainName)
    val isEmpty: Boolean get() = subTokens.isEmpty() && mainTokens.isEmpty()
}

private fun tokenizeHeroText(text: String): List<String> =
    OcrWord.normalizeText(text)
        .replace(Regex("[^A-Z0-9 ]"), " ")
        .split(' ')
        .filter { it.length >= 3 && it.any { ch -> ch.isLetter() } }

private fun editDistance(a: String, b: String): Int {
    val dp = IntArray(b.length + 1) { it }
    for (i in 1..a.length) {
        var prev = dp[0]
        dp[0] = i
        for (j in 1..b.length) {
            val tmp = dp[j]
            dp[j] = minOf(dp[j] + 1, dp[j - 1] + 1, prev + if (a[i - 1] == b[j - 1]) 0 else 1)
            prev = tmp
        }
    }
    return dp[b.length]
}

private fun sameToken(a: String, b: String): Boolean {
    if (a == b) return true
    if (a.length < 5 || b.length < 5) return false
    return editDistance(a, b) <= 1
}

private fun tokensMatch(cardTokens: List<String>, targetTokens: List<String>): Boolean {
    if (targetTokens.isEmpty()) return true
    if (cardTokens.isEmpty()) return false
    return targetTokens.all { t -> cardTokens.any { c -> sameToken(c, t) } }
}

private fun matchScore(card: RosterCardInfo, target: HeroTarget): Int? {
    if (target.isEmpty) return null
    val cardSub = tokenizeHeroText(card.subName)
    val cardMain = tokenizeHeroText(card.name)
    if (cardMain.isEmpty()) return null

    // 1. Nome principal (linha de baixo) tem que bater
    if (target.mainTokens.isNotEmpty() && !tokensMatch(cardMain, target.mainTokens)) return null

    // 2. Se o usuario deixou Subnome vazio, exige carta sem subnome (ex: "NEVASCA" nao pega "Regime Nevasca")
    if (target.subTokens.isEmpty()) {
        if (cardSub.isNotEmpty()) return null
        return cardMain.count { c -> target.mainTokens.none { t -> sameToken(c, t) } }
    }

    // 3. Se o usuario preencheu Subnome, a linha de cima tem que bater com o Subnome
    if (!tokensMatch(cardSub, target.subTokens)) return null

    val extraSub = cardSub.count { c -> target.subTokens.none { t -> sameToken(c, t) } }
    val extraMain = cardMain.count { c -> target.mainTokens.none { t -> sameToken(c, t) } }
    return extraSub + extraMain
}

private fun coversTarget(placedText: String, target: HeroTarget): Boolean {
    if (target.isEmpty) return false
    val placed = tokenizeHeroText(placedText)
    if (placed.isEmpty()) return false
    val needed = target.subTokens + target.mainTokens
    return needed.all { t -> placed.any { p -> sameToken(p, t) } }
}

class TeamScreen(private val emptyMode: Boolean) : ScreenModule {
    override val id: Sc = if (emptyMode) Sc.EQUIPE_VAZIA else Sc.SUBSTITUICOES

    companion object {
        val TEAM_SLOT_X = listOf(0.10f, 0.27f, 0.45f)
        const val TEAM_SLOT_Y = 0.20f
        const val ROSTER_ROW_Y = 0.62f

        const val SEARCH_SWIPE_FROM_X = 0.54f
        const val SEARCH_SWIPE_TO_X = 0.36f
        const val SEARCH_SWIPE_DURATION_MS = 320L
        const val SCROLL_SETTLE_MS = 420L
        const val EQUIP_PAUSE_MS = 2000L

        val CREATE_BUTTON_C_POINT = NormPoint(0.690f, 0.340f)
        val CONFIRM_BUTTON_C_POINT = NormPoint(0.740f, 0.270f)
    }

    private fun isSortMenuOpen(screen: ScreenSnapshot): Boolean =
        screen.hasWord("OURO PRIMEIRO", "PRATA PRIMEIRO", "BRONZE PRIMEIRO", xRange = 0.70f..0.96f, yRange = 0.30f..0.85f)

    private fun isCreateTeamScreen(screen: ScreenSnapshot): Boolean {
        if (screen.hasWord("SUBSTITUICOES", "CONFIRMAR", yRange = 0.0f..0.42f)) return false
        return screen.hasWord("CRIE SUA EQUIPE", yRange = 0.0f..0.42f) ||
            (isSortMenuOpen(screen) && screen.hasWord("VOLTAR", xRange = 0.0f..0.32f, yRange = 0.85f..1.0f))
    }

    private fun isSubstitutionsScreen(screen: ScreenSnapshot): Boolean {
        if (isCreateTeamScreen(screen)) return false

        val hasSubstHeader = screen.hasWord(
            "SUBSTITUICOES",
            "CONFIRMAR",
            "PELO MENOS UM",
            "PERSONAGEM VIVO",
            yRange = 0.04f..0.40f
        )
        val hasCancelAndSort = screen.hasWord("CANCELAR", xRange = 0.0f..0.32f, yRange = 0.85f..1.0f) &&
            screen.hasWord("CLASSIFICAR", "NIVEL", "DANO", "SAUDE", xRange = 0.72f..0.95f, yRange = 0.24f..0.42f)
        val hasDeadSlotsWithCancel = screen.hasWord("CANCELAR", xRange = 0.0f..0.32f, yRange = 0.85f..1.0f) &&
            screen.teamSlots.any { it == TeamSlotState.DEAD }

        return hasSubstHeader || hasCancelAndSort || hasDeadSlotsWithCancel
    }

    override fun matches(screen: ScreenSnapshot): Boolean {
        return if (emptyMode) isCreateTeamScreen(screen) else isSubstitutionsScreen(screen)
    }

    private fun resolveConfirmLetterCPoint(screen: ScreenSnapshot): NormPoint {
        return if (emptyMode) {
            val btn = screen.findWord("CRIE SUA EQUIPE", xRange = 0.54f..0.85f, yRange = 0.28f..0.40f)
            if (btn != null) {
                NormPoint(
                    x = btn.bounds.centerX.coerceIn(0.60f, 0.78f),
                    y = btn.bounds.centerY.coerceIn(0.31f, 0.37f)
                )
            } else {
                CREATE_BUTTON_C_POINT
            }
        } else {
            val btn = screen.findWord("CONFIRMAR", xRange = 0.62f..0.89f, yRange = 0.22f..0.33f)
            if (btn != null) {
                NormPoint(
                    x = btn.bounds.centerX.coerceIn(0.66f, 0.82f),
                    y = btn.bounds.centerY.coerceIn(0.24f, 0.30f)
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

    private fun confirmAction(screen: ScreenSnapshot, why: String): ScreenAction {
        return ScreenAction.Tap(
            point = resolveConfirmLetterCPoint(screen),
            label = "CONFIRMAR_EQUIPE",
            reason = why
        )
    }

    override fun decide(screen: ScreenSnapshot, state: BotRuntimeState, config: BotConfig): ScreenAction {
        if (isSortMenuOpen(screen)) {
            return ScreenAction.Tap(NormPoint(0.50f, 0.20f), "FECHAR_CLASSIFICAR", "Fechar menu de classificacao aberto")
        }

        val sinceLastGesture = screen.timestampMs - state.lastGestureAtMs
        if (state.sameCardDragAttempts > 0 && state.lastGestureAtMs > 0L && sinceLastGesture < EQUIP_PAUSE_MS) {
            return ScreenAction.Wait(
                "Pausa de 2s consolidando personagem no slot",
                delayMs = (EQUIP_PAUSE_MS - sinceLastGesture).coerceAtLeast(150L)
            )
        }

        val slots = if (screen.teamSlots.size == 3) {
            screen.teamSlots
        } else {
            listOf(TeamSlotState.EMPTY, TeamSlotState.EMPTY, TeamSlotState.EMPTY)
        }

        if (!emptyMode && noSubstitutionsLeft(screen)) {
            return confirmAction(screen, "Sem substituicoes restantes; confirmar")
        }

        val valid = config.validated()
        val slotTargets = (if (emptyMode) valid.team1Specs() else valid.team2Specs())
            .map { HeroTarget(it) }

        val placedTexts = slots.indices
            .map { screen.topSlotHeroes.getOrNull(it).orEmpty() }

        // Se todos os personagens configurados ja aparecem nos 3 slots superiores, confirma direto
        val nonEmptyTargets = slotTargets.filter { !it.isEmpty }
        val allConfiguredHeroesInPlace = nonEmptyTargets.isNotEmpty() &&
            nonEmptyTargets.all { target -> placedTexts.any { coversTarget(it, target) } }

        if (allConfiguredHeroesInPlace) {
            return confirmAction(screen, "Todos os personagens da equipe estao nos slots; confirmar")
        }

        val openSlots = slots.indices.filter { slots[it] == TeamSlotState.EMPTY || slots[it] == TeamSlotState.DEAD }
        if (openSlots.isEmpty()) {
            return confirmAction(
                screen,
                "Equipe pronta; tocar em ${if (emptyMode) "CRIE SUA EQUIPE" else "CONFIRMAR"}"
            )
        }

        val activeOpen = openSlots.filter { i ->
            val target = slotTargets.getOrNull(i)
            target != null && !target.isEmpty && placedTexts.none { coversTarget(it, target) }
        }
        if (activeOpen.isEmpty()) {
            return confirmAction(screen, "Nada mais a preencher nos slots abertos; confirmar")
        }

        val pairs: List<Pair<Int, RosterCardInfo>> = activeOpen.flatMap { slotIndex ->
            val target = slotTargets[slotIndex]
            screen.rosterCards
                .filter { it.name.isNotBlank() && it.isAvailable }
                .mapNotNull { card -> matchScore(card, target)?.let { card to it } }
                .sortedWith(
                    compareBy<Pair<RosterCardInfo, Int>>(
                        { it.second },
                        { it.first.centerX }
                    )
                )
                .map { slotIndex to it.first }
        }

        if (pairs.isNotEmpty()) {
            val (slotIndex, card) = pairs[state.rosterSkipOffset % pairs.size]
            val slotStateLabel = if (slots[slotIndex] == TeamSlotState.DEAD) "morto" else "vazio"

            return ScreenAction.Swipe(
                start = NormPoint(card.centerX, ROSTER_ROW_Y),
                end = NormPoint(TEAM_SLOT_X[slotIndex], TEAM_SLOT_Y),
                durationMs = 520L,
                reason = "Equipar [${card.subName}] ${card.name} -> slot ${slotIndex + 1} ($slotStateLabel)",
                postDelayMs = EQUIP_PAUSE_MS,
                isCardDrag = true
            )
        }

        val phaseMs = valid.phaseSec * 1000L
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
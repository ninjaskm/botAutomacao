package com.matheus.bot.screens

import com.matheus.bot.*

private class HeroTarget(raw: String) {
    val exact: Boolean = raw.trim().startsWith("=")
    val tokens: List<String> = tokenizeHeroText(raw)
}

private fun tokenizeHeroText(text: String): List<String> =
    text.uppercase()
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

private fun matchScore(card: RosterCardInfo, target: HeroTarget): Int? {
    val all = tokenizeHeroText(card.fullText)
    val nameTokens = tokenizeHeroText(OcrWord.normalizeText(card.name))
    if (all.isEmpty() || nameTokens.isEmpty() || target.tokens.isEmpty()) return null
    if (!target.tokens.all { t -> all.any { c -> sameToken(c, t) } }) return null
    val touchesName = nameTokens.any { n -> target.tokens.any { t -> sameToken(n, t) } }
    if (!touchesName) return null
    val extra = all.count { c -> target.tokens.none { t -> sameToken(c, t) } }
    if ((target.exact || target.tokens.size == 1) && extra > 0) return null
    return extra
}

private fun coversTarget(placedText: String, target: HeroTarget): Boolean {
    val placed = tokenizeHeroText(placedText)
    if (placed.isEmpty() || target.tokens.isEmpty()) return false
    return target.tokens.all { t -> placed.any { p -> sameToken(p, t) } }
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

        // Tempo para inercia da lista parar antes de ler o OCR
        const val SCROLL_SETTLE_MS = 420L

        // Pausa de 2s ao achar e equipar personagem no slot
        const val EQUIP_PAUSE_MS = 2000L

        val CREATE_BUTTON_C_POINT = NormPoint(0.580f, 0.340f)
        val CONFIRM_BUTTON_C_POINT = NormPoint(0.635f, 0.270f)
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
            val btn = screen.findWord("CRIE SUA EQUIPE", xRange = 0.54f..0.84f, yRange = 0.28f..0.40f)
            if (btn != null) {
                NormPoint(
                    x = (btn.bounds.left - 0.045f).coerceIn(0.572f, 0.595f),
                    y = btn.bounds.centerY.coerceIn(0.32f, 0.36f)
                )
            } else {
                CREATE_BUTTON_C_POINT
            }
        } else {
            val btn = screen.findWord("CONFIRMAR", xRange = 0.62f..0.89f, yRange = 0.22f..0.33f)
            if (btn != null) {
                NormPoint(
                    x = (btn.bounds.left - 0.035f).coerceIn(0.625f, 0.650f),
                    y = btn.bounds.centerY.coerceIn(0.25f, 0.29f)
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

        val openSlots = slots.indices.filter { slots[it] == TeamSlotState.EMPTY || slots[it] == TeamSlotState.DEAD }
        if (openSlots.isEmpty()) {
            return confirmAction(
                screen,
                "Equipe pronta; tocar no C de ${if (emptyMode) "CRIE SUA EQUIPE" else "CONFIRMAR"}"
            )
        }

        val valid = config.validated()
        val slotTargets = (if (emptyMode) valid.team1Slots() else valid.team2Slots())
            .map { HeroTarget(it) }

        val placedTexts = slots.indices
            .filter { slots[it] == TeamSlotState.ALIVE }
            .map { screen.topSlotHeroes.getOrNull(it).orEmpty() }

        val activeOpen = openSlots.filter { i ->
            val target = slotTargets.getOrNull(i)
            target != null && target.tokens.isNotEmpty() && placedTexts.none { coversTarget(it, target) }
        }
        if (activeOpen.isEmpty()) {
            return confirmAction(screen, "Nada mais a preencher nos slots abertos; confirmar")
        }

        val pairs: List<Pair<Int, RosterCardInfo>> = activeOpen.flatMap { slotIndex ->
            val target = slotTargets[slotIndex]
            screen.rosterCards
                .filter { it.fullText.isNotBlank() && it.isAvailable }
                .mapNotNull { card -> matchScore(card, target)?.let { card to it } }
                .sortedWith(
                    compareBy<Pair<RosterCardInfo, Int>>(
                        { !it.first.isAvailable },
                        { it.second },
                        { it.first.centerX }
                    )
                )
                .map { slotIndex to it.first }
        }

        // Achou o personagem: para imediatamente e arrasta (hold + move) com pausa de 2s
        if (pairs.isNotEmpty()) {
            val (slotIndex, card) = pairs[state.rosterSkipOffset % pairs.size]
            val slotStateLabel = if (slots[slotIndex] == TeamSlotState.DEAD) "morto" else "vazio"

            return ScreenAction.Swipe(
                start = NormPoint(card.centerX, ROSTER_ROW_Y),
                end = NormPoint(TEAM_SLOT_X[slotIndex], TEAM_SLOT_Y),
                durationMs = 520L,
                reason = "Equipar ${card.fullText} -> slot ${slotIndex + 1} ($slotStateLabel) [pausa 2s]",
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
            "S${i + 1}:" + slotTargets[i].tokens.joinToString(" ")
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
package com.matheus.bot.screens

import com.matheus.bot.*

/**
 * Personagem configurado pelo usuário.
 * Todas as palavras digitadas precisam aparecer na carta (variante + nome, em qualquer ordem).
 * - "BATMAN": qualquer Batman (prefere o sem variante).
 * - "BATMAN NINJA": só o Batman da variante Batman Ninja.
 * - "=BATMAN": só o Batman sem variante nenhuma.
 */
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

// Tolera 1 letra errada do OCR em palavras longas
private fun sameToken(a: String, b: String): Boolean {
    if (a == b) return true
    if (a.length < 6 || b.length < 6) return false
    return editDistance(a, b) <= 1
}

/**
 * null = a carta não é esse personagem; menor = mais exato.
 * Regras: (1) toda palavra digitada tem de aparecer na carta;
 * (2) o NOME da carta (última linha) tem de estar inteiro no que foi digitado,
 * assim "BATMAN NINJA" não pega a Asa Noturna da variante Batman Ninja.
 * A pontuação é o número de palavras de variante que o usuário não digitou.
 */
private fun matchScore(card: RosterCardInfo, target: HeroTarget): Int? {
    val all = tokenizeHeroText(card.fullText)
    val nameTokens = tokenizeHeroText(OcrWord.normalizeText(card.name))
    if (all.isEmpty() || nameTokens.isEmpty() || target.tokens.isEmpty()) return null
    if (!target.tokens.all { t -> all.any { c -> sameToken(c, t) } }) return null
    if (!nameTokens.all { n -> target.tokens.any { t -> sameToken(n, t) } }) return null
    val extra = all.count { c -> target.tokens.none { t -> sameToken(c, t) } }
    if (target.exact && extra > 0) return null
    return extra
}

/** Carta já no time (texto do slot de cima) cobre o alvo se tiver todas as palavras dele. */
private fun coversTarget(placedText: String, target: HeroTarget): Boolean {
    val placed = tokenizeHeroText(placedText)
    if (placed.isEmpty() || target.tokens.isEmpty()) return false
    return target.tokens.all { t -> placed.any { p -> sameToken(p, t) } }
}

/** Cada carta já colocada no time cobre no máximo um alvo (evita contar o mesmo personagem duas vezes). */
private fun remainingTargets(targets: List<HeroTarget>, placedTexts: List<String>): List<HeroTarget> {
    val remaining = targets.toMutableList()
    val unusedPlaced = placedTexts.toMutableList()
    for (t in targets.sortedByDescending { it.tokens.size }) {
        val idx = unusedPlaced.indexOfFirst { coversTarget(it, t) }
        if (idx >= 0) {
            unusedPlaced.removeAt(idx)
            remaining.remove(t)
        }
    }
    return remaining
}

class TeamScreen(private val emptyMode: Boolean) : ScreenModule {
    override val id: Sc = if (emptyMode) Sc.EQUIPE_VAZIA else Sc.SUBSTITUICOES

    companion object {
        val TEAM_SLOT_X = listOf(0.10f, 0.27f, 0.45f)
        const val TEAM_SLOT_Y = 0.20f
        const val ROSTER_ROW_Y = 0.62f

        // Pausa minima entre dois arrastos de busca (rolagem da barra de personagens)
        const val SEARCH_PAUSE_MS = 1000L

        // Forca do arrasto de busca: menor distancia e mais lento = rola menos
        const val SEARCH_SWIPE_FROM_X = 0.66f
        const val SEARCH_SWIPE_TO_X = 0.30f
        const val SEARCH_SWIPE_DURATION_MS = 450L

        val CREATE_BUTTON_C_POINT = NormPoint(0.640f, 0.340f)
        val CONFIRM_BUTTON_C_POINT = NormPoint(0.685f, 0.270f)
    }

    private fun isCreateTeamScreen(screen: ScreenSnapshot): Boolean {
        return screen.hasWord("CRIE SUA EQUIPE", yRange = 0.0f..0.42f) &&
            !screen.hasWord("SUBSTITUICOES", "CONFIRMAR", yRange = 0.0f..0.42f)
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
                    x = (btn.bounds.left + 0.025f).coerceIn(0.61f, 0.67f),
                    y = btn.bounds.centerY.coerceIn(0.32f, 0.36f)
                )
            } else {
                CREATE_BUTTON_C_POINT
            }
        } else {
            val btn = screen.findWord("CONFIRMAR", xRange = 0.62f..0.89f, yRange = 0.22f..0.33f)
            if (btn != null) {
                NormPoint(
                    x = (btn.bounds.left + 0.025f).coerceIn(0.66f, 0.71f),
                    y = btn.bounds.centerY.coerceIn(0.25f, 0.29f)
                )
            } else {
                CONFIRM_BUTTON_C_POINT
            }
        }
    }

    // Contador grande "N substituições de personagens restantes" (círculo ao lado do título)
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
        if ((screen.timestampMs - state.lastGestureAtMs) < 750L) {
            return ScreenAction.Wait("Aguardando encaixe da carta no slot", delayMs = 300L)
        }

        val slots = if (screen.teamSlots.size == 3) {
            screen.teamSlots
        } else {
            listOf(TeamSlotState.EMPTY, TeamSlotState.EMPTY, TeamSlotState.EMPTY)
        }

        // O jogo não aceita mais trocas quando o contador mostra 0: só confirmar
        if (!emptyMode && noSubstitutionsLeft(screen)) {
            return confirmAction(screen, "Sem substituições restantes; confirmar")
        }

        val openSlots = slots.indices.filter { slots[it] == TeamSlotState.EMPTY || slots[it] == TeamSlotState.DEAD }
        if (openSlots.isEmpty()) {
            return confirmAction(
                screen,
                "Equipe pronta; tocar no C de ${if (emptyMode) "CRIE SUA EQUIPE" else "CONFIRMAR"}"
            )
        }

        val valid = config.validated()
        // Um personagem por slot: Personagem 1 -> slot 1, 2 -> slot 2, 3 -> slot 3 (vazio = nao preenche)
        val slotTargets = (if (emptyMode) valid.team1Slots() else valid.team2Slots())
            .map { HeroTarget(it) }

        // Cartas vivas ja no time (so elas ficam; slot vivo nunca e trocado)
        val placedTexts = slots.indices
            .filter { slots[it] == TeamSlotState.ALIVE }
            .map { screen.topSlotHeroes.getOrNull(it).orEmpty() }

        // Slots abertos que tem personagem configurado e cujo personagem ainda nao esta no time
        val activeOpen = openSlots.filter { i ->
            val target = slotTargets.getOrNull(i)
            target != null && target.tokens.isNotEmpty() && placedTexts.none { coversTarget(it, target) }
        }
        if (activeOpen.isEmpty()) {
            return confirmAction(screen, "Nada mais a preencher nos slots abertos; confirmar")
        }

        // Para cada slot aberto (em ordem), as cartas visiveis que casam com o personagem DAQUELE slot.
        // Disponiveis primeiro, depois as mais exatas, depois da esquerda p/ direita.
        // (Disponibilidade e so preferencia: retrato escuro nao some da lista.)
        val pairs: List<Pair<Int, RosterCardInfo>> = activeOpen.flatMap { slotIndex ->
            val target = slotTargets[slotIndex]
            screen.rosterCards
                .filter { it.fullText.isNotBlank() }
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

        // NUNCA rola se um alvo estiver visivel
        if (pairs.isNotEmpty()) {
            // Se o arrasto falhar 3x, o Brain aumenta rosterSkipOffset: passa para o proximo par (carta/slot)
            val (slotIndex, card) = pairs[state.rosterSkipOffset % pairs.size]
            val slotStateLabel = if (slots[slotIndex] == TeamSlotState.DEAD) "morto" else "vazio"

            return ScreenAction.Swipe(
                start = NormPoint(card.centerX, ROSTER_ROW_Y),
                end = NormPoint(TEAM_SLOT_X[slotIndex], TEAM_SLOT_Y),
                durationMs = 580L,
                reason = "Arrastar ${card.fullText} -> slot ${slotIndex + 1} ($slotStateLabel)"
            )
        }

        // Nenhum personagem alvo está visível -> rolar a barra inferior para procurar
        val sinceLastGesture = screen.timestampMs - state.lastGestureAtMs
        if (state.lastGestureAtMs > 0L && sinceLastGesture < SEARCH_PAUSE_MS) {
            return ScreenAction.Wait(
                "Pausa entre buscas",
                delayMs = (SEARCH_PAUSE_MS - sinceLastGesture).coerceAtLeast(200L)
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
            reason = "Procurar $missingPreview (${if (forward) "próximos" else "voltar"})"
        )
    }
}


package com.matheus.bot.screens

import com.matheus.bot.*

class EquipmentScreen : ScreenModule {
    override val id: Sc = Sc.EQUIPAMENTO

    companion object {
        @Volatile private var globalResetGeneration: Int = 0
        fun resetCounters() {
            globalResetGeneration++
        }

        const val SEARCH_SWIPE_FROM_X = 0.53f
        const val SEARCH_SWIPE_TO_X = 0.32f
        const val GEAR_ROW_Y = 0.680f
        const val TOP_SLOT_Y = 0.315f

        const val EQUIP_DRAG_DURATION_MS = 520L
        const val EQUIP_PAUSE_MS = 1600L
        const val SEARCH_SWIPE_DURATION_MS = 300L
        const val SCROLL_SETTLE_MS = 650L
    }

    @Volatile private var actionAttempts: Int = 0
    @Volatile private var lastStepAtMs: Long = 0L
    @Volatile private var waitingPostDrag: Boolean = false
    @Volatile private var lastTrackedSlot: Int = -1
    @Volatile private var localSearchStartedAtMs: Long = 0L
    @Volatile private var localSearchForward: Boolean = true
    @Volatile private var sweepDirectionFlips: Int = 0
    // Voltas completas de procura ja feitas nesta visita. Quando a
    // procura acaba sem achar a carta, procura de novo (mais uma volta)
    // antes de desistir.
    @Volatile private var searchRounds: Int = 0
    @Volatile private var seenGeneration: Int = 0

    private fun isOtherScreen(screen: ScreenSnapshot): Boolean {
        return screen.hasWord("SOBREVIVENTE", yRange = 0.0f..0.15f) ||
            screen.hasWord("PARAR E RECEBER", yRange = 0.75f..0.92f) ||
            screen.hasWord("CRIE SUA EQUIPE", yRange = 0.0f..0.42f) ||
            screen.hasWord("SUBSTITUICOES", "CONFIRMAR ALTERACOES", yRange = 0.0f..0.42f) ||
            screen.hasWord("MELHORIAS DE SUPORTE", yRange = 0.0f..0.20f) ||
            screen.hasWord("CHANCE DE CRITICO", yRange = 0.45f..0.75f) ||
            screen.hasWord("BATALHA", yRange = 0.0f..0.12f)
    }

    override fun matches(screen: ScreenSnapshot): Boolean {
        if (isOtherScreen(screen)) return false

        val hasPontuacao = screen.hasWord("PONTUACAO", xRange = 0.70f..0.96f, yRange = 0.20f..0.45f)
        val hasClassificar = screen.hasWord("CLASSIFICAR", xRange = 0.76f..0.98f, yRange = 0.44f..0.60f)
        val hasEstrela = screen.hasWord("ESTRELA MAIS ALTA", xRange = 0.65f..0.98f, yRange = 0.44f..0.62f)
        val hasConjunto = screen.hasWord("CONJUNTO", xRange = 0.30f..0.72f, yRange = 0.40f..0.52f)
        val hasBottomLeftExit = screen.hasWord("VOLTAR", "CANCELAR", xRange = 0.0f..0.34f, yRange = 0.85f..1.0f)

        return (hasPontuacao && hasBottomLeftExit) ||
            (hasClassificar && hasBottomLeftExit) ||
            (hasPontuacao && hasClassificar) ||
            hasEstrela ||
            hasConjunto
    }

    private fun resolveActiveTeamAndSlot(
        screen: ScreenSnapshot,
        state: BotRuntimeState,
        valid: BotConfig
    ): Pair<Boolean, Int> {
        val fallbackSlot = state.activeEquipmentSlot.coerceIn(0, 2)
        val leftPanelText = screen.words
            .filter { w -> w.bounds.centerX in 0.0f..0.38f && w.bounds.centerY in 0.05f..0.85f }
            .sortedWith(compareBy({ it.bounds.centerY }, { it.bounds.centerX }))
            .joinToString(" ") { it.normalized }

        if (leftPanelText.isNotBlank()) {
            val t1Targets = valid.team1Specs().map { HeroTarget(it) }
            val t2Targets = valid.team2Specs().map { HeroTarget(it) }

            val t2MatchedSlot = t2Targets.indexOfFirst { !it.isEmpty && HeroMatching.coversTarget(leftPanelText, it) }
            val t1MatchedSlot = t1Targets.indexOfFirst { !it.isEmpty && HeroMatching.coversTarget(leftPanelText, it) }

            if (t2MatchedSlot >= 0 && t1MatchedSlot < 0) {
                return true to t2MatchedSlot
            }
            if (t1MatchedSlot >= 0 && t2MatchedSlot < 0) {
                return false to t1MatchedSlot
            }
            if (t2MatchedSlot >= 0 && state.usingBackupTeam) {
                return true to t2MatchedSlot
            }
            if (t1MatchedSlot >= 0 && !state.usingBackupTeam) {
                return false to t1MatchedSlot
            }
        }

        return state.usingBackupTeam to fallbackSlot
    }

    override fun decide(screen: ScreenSnapshot, state: BotRuntimeState, config: BotConfig): ScreenAction {
        if (seenGeneration != globalResetGeneration) {
            seenGeneration = globalResetGeneration
            actionAttempts = 0
            lastStepAtMs = 0L
            waitingPostDrag = false
            lastTrackedSlot = -1
            localSearchStartedAtMs = 0L
            localSearchForward = true
            sweepDirectionFlips = 0
            searchRounds = 0
        }
        if (lastTrackedSlot != state.activeEquipmentSlot ||
            (lastStepAtMs > 0L && (screen.timestampMs - lastStepAtMs) > 7000L)
        ) {
            actionAttempts = 0
            waitingPostDrag = false
            lastTrackedSlot = state.activeEquipmentSlot
            localSearchStartedAtMs = 0L
            localSearchForward = true
            sweepDirectionFlips = 0
            searchRounds = 0
        }

        val sinceLastGesture = screen.timestampMs - state.lastGestureAtMs
        if (waitingPostDrag && state.lastGestureAtMs > 0L && sinceLastGesture < EQUIP_PAUSE_MS) {
            return ScreenAction.Wait(
                "Pausa de 1.6s consolidando equipamento no slot",
                delayMs = (EQUIP_PAUSE_MS - sinceLastGesture).coerceAtLeast(150L)
            )
        }
        waitingPostDrag = false

        if ((screen.timestampMs - state.lastMenuTapAtMs) < 700L) {
            return ScreenAction.Wait("Aguardando atualizacao de equipamentos", delayMs = 250L)
        }

        val valid = config.validated()
        val (useTeam2, charSlot) = resolveActiveTeamAndSlot(screen, state, valid)
        val teamGears = if (useTeam2) valid.team2GearSpecs() else valid.team1GearSpecs()
        val rawSlotSpecs: List<String> = teamGears.getOrNull(charSlot).orEmpty().take(3)
        val desiredGears: List<String> = rawSlotSpecs.map { it.trim() }.filter { it.isNotEmpty() }

        val slotTexts = GearCardLocator.slotCentersX.map { GearCardLocator.readTopSlotText(screen, it) }

        if (desiredGears.isNotEmpty()) {
            val missingBySlot: List<Pair<Int, String>> = rawSlotSpecs.mapIndexedNotNull { slotIdx, gear ->
                val clean = gear.trim()
                if (clean.isEmpty()) {
                    null
                } else {
                    val alreadyEquipped = slotTexts.any { txt -> txt.isNotBlank() && GearMatching.matchesGearName(txt, clean) }
                    if (alreadyEquipped) null else (slotIdx to clean)
                }
            }

            if (missingBySlot.isEmpty()) {
                actionAttempts = 0
                lastStepAtMs = 0L
                waitingPostDrag = false
                sweepDirectionFlips = 0
                searchRounds = 0
                val exitBtn = screen.findWord("VOLTAR", "CANCELAR", xRange = 0.0f..0.34f, yRange = 0.85f..1.0f)
                val exitPoint = exitBtn?.let { NormPoint(it.bounds.centerX, it.bounds.centerY) }
                    ?: NormPoint(0.16f, 0.94f)
                return ScreenAction.Tap(
                    point = exitPoint,
                    label = "EQUIP_CONCLUIR_VOLTAR",
                    reason = "Equipamentos do personagem ${charSlot + 1} (${if (useTeam2) "Eq2" else "Eq1"}) concluidos; voltar",
                    postDelayMs = 600L
                )
            }

            val foundCard = GearCardLocator.findVisibleTargetForSlot(screen, missingBySlot)
            if (foundCard != null && actionAttempts < 15) {
                val (designatedSlotIdx, gearName, cardX) = foundCard
                val designatedText = slotTexts.getOrNull(designatedSlotIdx).orEmpty()
                val designatedHasDesired = designatedText.isNotBlank() &&
                    desiredGears.any { GearMatching.matchesGearName(designatedText, it) }

                val destSlotIdx = if (!designatedHasDesired) {
                    designatedSlotIdx
                } else {
                    slotTexts.indices.firstOrNull { idx ->
                        val t = slotTexts[idx]
                        t.isBlank() || desiredGears.none { GearMatching.matchesGearName(t, it) }
                    } ?: designatedSlotIdx
                }

                actionAttempts += 1
                lastStepAtMs = screen.timestampMs
                waitingPostDrag = true
                return ScreenAction.Swipe(
                    start = NormPoint(cardX, GEAR_ROW_Y),
                    end = NormPoint(GearCardLocator.slotCentersX[destSlotIdx], TOP_SLOT_Y),
                    durationMs = EQUIP_DRAG_DURATION_MS,
                    reason = "Equipar '$gearName' -> slot ${destSlotIdx + 1}",
                    postDelayMs = EQUIP_PAUSE_MS,
                    isCardDrag = true
                )
            }

            val phaseMs = minOf(valid.equipmentPhaseSec, 20) * 1000L
            if (localSearchStartedAtMs == 0L) {
                localSearchStartedAtMs = screen.timestampMs
            }
            if ((screen.timestampMs - localSearchStartedAtMs) >= phaseMs) {
                localSearchForward = !localSearchForward
                localSearchStartedAtMs = screen.timestampMs
                sweepDirectionFlips += 1
            }

            if (sweepDirectionFlips >= 3 && searchRounds < 1) {
                // Procura de novo: mais uma volta completa antes de desistir.
                searchRounds += 1
                sweepDirectionFlips = 0
                localSearchStartedAtMs = 0L
            }

            if (sweepDirectionFlips < 3) {
                val forward = localSearchForward
                val startX = if (forward) SEARCH_SWIPE_FROM_X else SEARCH_SWIPE_TO_X
                val endX = if (forward) SEARCH_SWIPE_TO_X else SEARCH_SWIPE_FROM_X
                lastStepAtMs = screen.timestampMs

                return ScreenAction.Swipe(
                    start = NormPoint(startX, GEAR_ROW_Y),
                    end = NormPoint(endX, GEAR_ROW_Y),
                    durationMs = SEARCH_SWIPE_DURATION_MS,
                    reason = "Procurar ${missingBySlot.joinToString("/") { it.second }} (${if (forward) "proximos" else "voltar"})",
                    postDelayMs = SCROLL_SETTLE_MS,
                    isCardDrag = false
                )
            }
        } else {
            val emptySlotIndices = slotTexts.indices.filter { slotTexts[it].isBlank() }
            if (emptySlotIndices.isNotEmpty() && actionAttempts < 5) {
                val targetSlotIdx = emptySlotIndices.first()
                val cardCentersX = listOf(0.110f, 0.235f, 0.365f, 0.490f, 0.615f)
                val cardX = cardCentersX[actionAttempts % cardCentersX.size]
                actionAttempts += 1
                lastStepAtMs = screen.timestampMs
                waitingPostDrag = true
                return ScreenAction.Swipe(
                    start = NormPoint(cardX, GEAR_ROW_Y),
                    end = NormPoint(GearCardLocator.slotCentersX[targetSlotIdx], TOP_SLOT_Y),
                    durationMs = EQUIP_DRAG_DURATION_MS,
                    reason = "Equipar artefato -> caixa ${targetSlotIdx + 1}",
                    postDelayMs = EQUIP_PAUSE_MS,
                    isCardDrag = true
                )
            }
        }

        actionAttempts = 0
        lastStepAtMs = 0L
        waitingPostDrag = false
        sweepDirectionFlips = 0
        searchRounds = 0
        val backBtn = screen.findWord("VOLTAR", "CANCELAR", xRange = 0.0f..0.34f, yRange = 0.85f..1.0f)
        val backPoint = backBtn?.let { NormPoint(it.bounds.centerX, it.bounds.centerY) }
            ?: NormPoint(0.16f, 0.94f)

        return ScreenAction.Tap(
            point = backPoint,
            label = "EQUIP_VOLTAR",
            reason = "Concluir equipamentos e voltar",
            postDelayMs = 600L
        )
    }
}


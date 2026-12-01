package com.matheus.bot.screens

import com.matheus.bot.*
import kotlin.math.abs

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

    private val slotCentersX = listOf(0.340f, 0.510f, 0.680f)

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

    private fun normalizeLabel(raw: String): String {
        return OcrWord.normalizeText(raw)
            .replace(Regex("[^A-Z0-9 ]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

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

    private fun sameGearToken(ocrTok: String, targetTok: String): Boolean {
        if (ocrTok == targetTok) return true
        if (ocrTok.length >= 4 && targetTok.startsWith(ocrTok)) return true
        if (targetTok.length >= 4 && ocrTok.startsWith(targetTok)) return true
        val minLen = minOf(ocrTok.length, targetTok.length)
        val maxLen = maxOf(ocrTok.length, targetTok.length)
        if (minLen < 4 || (maxLen - minLen) > 2) return false
        val dist = editDistance(ocrTok, targetTok)
        if (dist <= 1) return true
        return minLen >= 5 && ocrTok.first() == targetTok.first() && dist <= 2
    }

    private fun matchesGearName(ocrText: String, targetGear: String): Boolean {
        val ocrTokens = normalizeLabel(ocrText)
            .split(" ")
            .filter { it.length >= 3 }
        val targetTokens = normalizeLabel(targetGear)
            .split(" ")
            .filter { it.length >= 3 && it !in setOf("DOS", "DAS", "COM", "PARA", "POR") }
        if (ocrTokens.isEmpty() || targetTokens.isEmpty()) return false
        val hits = targetTokens.count { t -> ocrTokens.any { o -> sameGearToken(o, t) } }
        return hits >= maxOf(1, (targetTokens.size + 1) / 2)
    }

    private fun readTopSlotText(screen: ScreenSnapshot, slotCx: Float): String {
        val fromSnapshot = screen.equippedTopGears.getOrNull(slotCentersX.indexOf(slotCx)).orEmpty()
        if (fromSnapshot.isNotBlank()) return fromSnapshot

        return screen.words
            .filter { w ->
                abs(w.bounds.centerX - slotCx) <= 0.070f &&
                    w.bounds.centerY in 0.20f..0.47f &&
                    w.normalized.length >= 2
            }
            .sortedWith(compareBy({ it.bounds.centerY }, { it.bounds.centerX }))
            .joinToString(" ") { it.normalized }
    }

    private fun findVisibleTargetForSlot(
        screen: ScreenSnapshot,
        missingBySlot: List<Pair<Int, String>>
    ): Triple<Int, String, Float>? {
        // 1. Verifica primeiro as cartas ja agrupadas no ScreenSnapshot
        for ((designatedSlotIdx, targetName) in missingBySlot) {
            val card = screen.gearCards.firstOrNull { c ->
                c.name.isNotBlank() && matchesGearName(c.name, targetName)
            }
            if (card != null) {
                return Triple(designatedSlotIdx, targetName, card.centerX.coerceIn(0.09f, 0.89f))
            }
        }

        // 2. Fallback por agrupamento horizontal das palavras na faixa inferior
        val bottomWords = screen.words
            .filter { it.bounds.centerY in 0.60f..0.86f && it.bounds.centerX in 0.06f..0.93f }
            .sortedBy { it.bounds.centerX }
        if (bottomWords.isEmpty()) return null

        val clusters = mutableListOf<MutableList<OcrWord>>()
        for (word in bottomWords) {
            val lastCluster = clusters.lastOrNull()
            if (lastCluster != null && abs(word.bounds.centerX - lastCluster.last().bounds.centerX) <= 0.080f) {
                lastCluster.add(word)
            } else {
                clusters.add(mutableListOf(word))
            }
        }

        for ((designatedSlotIdx, targetName) in missingBySlot) {
            for (cluster in clusters) {
                val cardText = cluster.joinToString(" ") { it.normalized }
                if (matchesGearName(cardText, targetName)) {
                    val avgX = cluster.map { it.bounds.centerX }.average().toFloat().coerceIn(0.09f, 0.89f)
                    return Triple(designatedSlotIdx, targetName, avgX)
                }
            }
        }
        return null
    }

    override fun decide(screen: ScreenSnapshot, state: BotRuntimeState, config: BotConfig): ScreenAction {
        if (lastTrackedSlot != state.activeEquipmentSlot ||
            (lastStepAtMs > 0L && (screen.timestampMs - lastStepAtMs) > 7000L)
        ) {
            actionAttempts = 0
            waitingPostDrag = false
            lastTrackedSlot = state.activeEquipmentSlot
            localSearchStartedAtMs = 0L
            localSearchForward = true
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
        val charSlot = state.activeEquipmentSlot.coerceIn(0, 2)
        val t2Hero = valid.team2Specs().getOrNull(charSlot)
        val isT2HeroOnScreen = t2Hero != null &&
            t2Hero.mainName.isNotBlank() &&
            screen.hasWord(t2Hero.mainName, xRange = 0.0f..0.40f, yRange = 0.05f..0.85f)
        val useTeam2 = state.usingBackupTeam || isT2HeroOnScreen
        val teamGears = if (useTeam2) valid.team2GearSpecs() else valid.team1GearSpecs()
        val rawSlotSpecs: List<String> = teamGears.getOrNull(charSlot).orEmpty().take(3)
        val desiredGears: List<String> = rawSlotSpecs.map { it.trim() }.filter { it.isNotEmpty() }

        val slotTexts = slotCentersX.map { readTopSlotText(screen, it) }

        if (desiredGears.isNotEmpty()) {
            // 1. Mapeia cada equipamento faltante ao seu slot designado (indice 0, 1 ou 2)
            val missingBySlot: List<Pair<Int, String>> = rawSlotSpecs.mapIndexedNotNull { slotIdx, gear ->
                val clean = gear.trim()
                if (clean.isEmpty()) {
                    null
                } else {
                    val alreadyEquipped = slotTexts.any { txt -> txt.isNotBlank() && matchesGearName(txt, clean) }
                    if (alreadyEquipped) null else (slotIdx to clean)
                }
            }

            if (missingBySlot.isEmpty()) {
                actionAttempts = 0
                lastStepAtMs = 0L
                waitingPostDrag = false
                val exitBtn = screen.findWord("VOLTAR", "CANCELAR", xRange = 0.0f..0.34f, yRange = 0.85f..1.0f)
                val exitPoint = exitBtn?.let { NormPoint(it.bounds.centerX, it.bounds.centerY) }
                    ?: NormPoint(0.16f, 0.94f)
                return ScreenAction.Tap(
                    point = exitPoint,
                    label = "EQUIP_CONCLUIR_VOLTAR",
                    reason = "Equipamentos do personagem ${charSlot + 1} concluidos; voltar",
                    postDelayMs = 600L
                )
            }

            // 2. Leu um equipamento procurado: arrasta direto para o slot designado (sobrescrevendo se houver item errado)
            val foundCard = findVisibleTargetForSlot(screen, missingBySlot)
            if (foundCard != null && actionAttempts < 15) {
                val (designatedSlotIdx, gearName, cardX) = foundCard
                val designatedText = slotTexts.getOrNull(designatedSlotIdx).orEmpty()
                val designatedHasDesired = designatedText.isNotBlank() &&
                    desiredGears.any { matchesGearName(designatedText, it) }

                val destSlotIdx = if (!designatedHasDesired) {
                    designatedSlotIdx
                } else {
                    slotTexts.indices.firstOrNull { idx ->
                        val t = slotTexts[idx]
                        t.isBlank() || desiredGears.none { matchesGearName(t, it) }
                    } ?: designatedSlotIdx
                }

                actionAttempts += 1
                lastStepAtMs = screen.timestampMs
                waitingPostDrag = true
                return ScreenAction.Swipe(
                    start = NormPoint(cardX, GEAR_ROW_Y),
                    end = NormPoint(slotCentersX[destSlotIdx], TOP_SLOT_Y),
                    durationMs = EQUIP_DRAG_DURATION_MS,
                    reason = "Equipar '$gearName' -> slot ${destSlotIdx + 1}",
                    postDelayMs = EQUIP_PAUSE_MS,
                    isCardDrag = true
                )
            }

            // 4. Continua procurando na barra inferior se nenhum alvo estiver visivel
            val phaseMs = minOf(valid.equipmentPhaseSec, 20) * 1000L
            if (localSearchStartedAtMs == 0L) {
                localSearchStartedAtMs = screen.timestampMs
            }
            if ((screen.timestampMs - localSearchStartedAtMs) >= phaseMs) {
                localSearchForward = !localSearchForward
                localSearchStartedAtMs = screen.timestampMs
            }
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
                    end = NormPoint(slotCentersX[targetSlotIdx], TOP_SLOT_Y),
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
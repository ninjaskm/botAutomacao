package com.matheus.bot.screens

import com.matheus.bot.*
import kotlin.math.abs

class EquipmentScreen : ScreenModule {
    override val id: Sc = Sc.EQUIPAMENTO

    private var scrollSteps: Int = 0
    private var actionAttempts: Int = 0
    private var lastStepAtMs: Long = 0L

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
        return raw.uppercase()
            .replace(Regex("[^A-Z0-9 ]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun matchesGearName(ocrText: String, targetGear: String): Boolean {
        val normOcr = normalizeLabel(ocrText)
        val tokens = normalizeLabel(targetGear)
            .split(" ")
            .filter { it.length >= 3 && it !in setOf("DOS", "DAS", "COM", "PARA", "POR") }
        if (tokens.isEmpty()) return false
        val hits = tokens.count { normOcr.contains(it) }
        return hits >= maxOf(1, (tokens.size + 1) / 2)
    }

    private fun readTopSlotText(screen: ScreenSnapshot, slotCx: Float): String {
        return screen.words
            .filter { w ->
                abs(w.bounds.centerX - slotCx) <= 0.070f &&
                    w.bounds.centerY in 0.20f..0.43f &&
                    w.normalized.length >= 2
            }
            .sortedWith(compareBy({ it.bounds.centerY }, { it.bounds.centerX }))
            .joinToString(" ") { it.normalized }
    }

    private fun findVisibleTargetCardX(
        screen: ScreenSnapshot,
        missingTargets: List<String>
    ): Pair<String, Float>? {
        val bottomWords = screen.words
            .filter { it.bounds.centerY in 0.60f..0.85f && it.bounds.centerX in 0.07f..0.92f }
            .sortedBy { it.bounds.centerX }
        if (bottomWords.isEmpty()) return null

        // Agrupa palavras proximas horizontalmente (mesma carta) independente da posicao de rolagem
        val clusters = mutableListOf<MutableList<OcrWord>>()
        for (word in bottomWords) {
            val lastCluster = clusters.lastOrNull()
            if (lastCluster != null && abs(word.bounds.centerX - lastCluster.last().bounds.centerX) <= 0.075f) {
                lastCluster.add(word)
            } else {
                clusters.add(mutableListOf(word))
            }
        }

        for (target in missingTargets) {
            for (cluster in clusters) {
                val cardText = cluster.joinToString(" ") { it.normalized }
                if (matchesGearName(cardText, target)) {
                    val avgX = cluster.map { it.bounds.centerX }.average().toFloat().coerceIn(0.09f, 0.89f)
                    return target to avgX
                }
            }
        }
        return null
    }

    override fun decide(screen: ScreenSnapshot, state: BotRuntimeState, config: BotConfig): ScreenAction {
        if (lastStepAtMs > 0L && (screen.timestampMs - lastStepAtMs) > 7000L) {
            scrollSteps = 0
            actionAttempts = 0
        }

        if ((screen.timestampMs - state.lastMenuTapAtMs) < 700L) {
            return ScreenAction.Wait("Aguardando atualizacao de equipamentos", delayMs = 250L)
        }

        val desiredGears: List<String> = (config.team1Gears.split(',', ';').map { it.trim() }.filter { it.isNotEmpty() })
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .take(3)

        val slotTexts = slotCentersX.map { readTopSlotText(screen, it) }

        if (desiredGears.isNotEmpty()) {
            // 1. Se algum slot ocupado estiver com equipamento ERRADO, ARRASTA da caixa para baixo para remover
            for (i in slotCentersX.indices) {
                val txt = slotTexts[i]
                if (txt.isNotBlank()) {
                    val isDesired = desiredGears.any { matchesGearName(txt, it) }
                    if (!isDesired && actionAttempts < 10) {
                        actionAttempts += 1
                        lastStepAtMs = screen.timestampMs
                        return ScreenAction.Swipe(
                            start = NormPoint(slotCentersX[i], 0.325f),
                            end = NormPoint(slotCentersX[i], 0.720f),
                            durationMs = 450L,
                            reason = "Arrastar equipamento errado da caixa  para remover",
                            postDelayMs = 600L
                        )
                    }
                }
            }

            // 2. Verifica quais equipamentos desejados ainda faltam equipar
            val missingGears = desiredGears.filter { target ->
                slotTexts.none { txt -> txt.isNotBlank() && matchesGearName(txt, target) }
            }
            val emptySlotIndices = slotTexts.indices.filter { slotTexts[it].isBlank() }

            // 3. Confirma os 3 artefatos: somente aqui clica em VOLTAR / CANCELAR
            if (missingGears.isEmpty() || emptySlotIndices.isEmpty()) {
                scrollSteps = 0
                actionAttempts = 0
                lastStepAtMs = 0L
                val exitBtn = screen.findWord("VOLTAR", "CANCELAR", xRange = 0.0f..0.34f, yRange = 0.85f..1.0f)
                val exitPoint = exitBtn?.let { NormPoint(it.bounds.centerX, it.bounds.centerY) }
                    ?: NormPoint(0.16f, 0.94f)
                return ScreenAction.Tap(
                    point = exitPoint,
                    label = "EQUIP_CONCLUIR_VOLTAR",
                    reason = "3 artefatos confirmados; clicando em voltar",
                    postDelayMs = 600L
                )
            }

            // 4. Achou 1 equipamento alvo na tela: PARA a rolagem e ARRASTA para a caixa vazia
            val foundCard = findVisibleTargetCardX(screen, missingGears)
            if (foundCard != null && actionAttempts < 12) {
                val (gearName, cardX) = foundCard
                val targetSlotIdx = emptySlotIndices.first()
                actionAttempts += 1
                lastStepAtMs = screen.timestampMs
                return ScreenAction.Swipe(
                    start = NormPoint(cardX, 0.720f),
                    end = NormPoint(slotCentersX[targetSlotIdx], 0.325f),
                    durationMs = 500L,
                    reason = "Arrastar '' para caixa ",
                    postDelayMs = 650L
                )
            }

            // 5. Ainda faltam artefatos e nenhum esta visivel: ARRASTA horizontalmente para procurar
            if (scrollSteps < 12) {
                scrollSteps += 1
                lastStepAtMs = screen.timestampMs
                return ScreenAction.Swipe(
                    start = NormPoint(0.78f, 0.720f),
                    end = NormPoint(0.26f, 0.720f),
                    durationMs = 360L,
                    reason = "Rolar artefatos para procurar: ",
                    postDelayMs = 550L
                )
            }
        } else {
            // Sem lista configurada: preenche apenas caixas vazias por arraste e clica em voltar ao concluir
            val emptySlotIndices = slotTexts.indices.filter { slotTexts[it].isBlank() }
            if (emptySlotIndices.isNotEmpty() && actionAttempts < 5) {
                val targetSlotIdx = emptySlotIndices.first()
                val cardCentersX = listOf(0.110f, 0.235f, 0.365f, 0.490f, 0.615f)
                val cardX = cardCentersX[actionAttempts % cardCentersX.size]
                actionAttempts += 1
                lastStepAtMs = screen.timestampMs
                return ScreenAction.Swipe(
                    start = NormPoint(cardX, 0.720f),
                    end = NormPoint(slotCentersX[targetSlotIdx], 0.325f),
                    durationMs = 500L,
                    reason = "Arrastar artefato para caixa ",
                    postDelayMs = 650L
                )
            }
        }

        scrollSteps = 0
        actionAttempts = 0
        lastStepAtMs = 0L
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

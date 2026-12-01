package com.matheus.bot.screens

import com.matheus.bot.*

private fun tokenizeGear(text: String): List<String> =
    OcrWord.normalizeText(text)
        .replace(Regex("[^A-Z0-9 ]"), " ")
        .split(' ')
        .filter { it.length >= 3 && it.any { ch -> ch.isLetter() } }

private fun gearEditDistance(a: String, b: String): Int {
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

private fun sameGearToken(a: String, b: String): Boolean {
    if (a == b) return true
    if (a.length < 5 || b.length < 5) return false
    return gearEditDistance(a, b) <= 1
}

private fun gearMatches(cardText: String, targetText: String): Boolean {
    val targetTokens = tokenizeGear(targetText)
    if (targetTokens.isEmpty()) return false
    val cardTokens = tokenizeGear(cardText)
    if (cardTokens.isEmpty()) return false
    return targetTokens.all { t -> cardTokens.any { c -> sameGearToken(c, t) } }
}

class EquipmentScreen : ScreenModule {
    override val id: Sc = Sc.EQUIPAMENTO

    companion object {
        val GEAR_ITEM_X = listOf(0.115f, 0.240f, 0.365f, 0.490f, 0.615f, 0.740f, 0.865f)
        const val GEAR_ROW_Y = 0.730f
    }

    override fun matches(screen: ScreenSnapshot): Boolean {
        return screen.hasWord("PONTUACAO", xRange = 0.70f..0.90f, yRange = 0.24f..0.42f) ||
            screen.hasWord("ESTRELA MAIS ALTA", yRange = 0.48f..0.58f)
    }

    override fun decide(screen: ScreenSnapshot, state: BotRuntimeState, config: BotConfig): ScreenAction {
        val valid = config.validated()
        val slotIdx = state.activeEquipmentSlot.coerceIn(0, 2)
        val teamGears = if (state.usingBackupTeam) valid.team2GearSpecs() else valid.team1GearSpecs()
        val wantedGears = teamGears.getOrNull(slotIdx).orEmpty().filter { it.isNotBlank() }

        // Se nenhum equipamento foi configurado para este personagem, volta direto
        if (wantedGears.isEmpty()) {
            return BackNavigation.findBackAction(screen)
                ?: ScreenAction.Tap(NormPoint(0.140f, 0.945f), "BACK_VOLTAR", "Sem equipamentos definidos para slot ${slotIdx + 1}; voltar")
        }

        // Filtra apenas os itens desejados que ainda nao estao nos 3 slots superiores
        val missingGears = wantedGears.filter { target ->
            screen.equippedTopGears.none { equipped -> gearMatches(equipped, target) }
        }

        if (missingGears.isEmpty() || screen.emptySlotsCount == 0) {
            return BackNavigation.findBackAction(screen)
                ?: ScreenAction.Tap(NormPoint(0.140f, 0.945f), "BACK_VOLTAR", "Equipamentos do personagem ${slotIdx + 1} concluidos; voltar")
        }

        // Procura algum dos equipamentos faltantes nas 7 cartas visiveis embaixo
        for (target in missingGears) {
            val matchCard = screen.gearCards.firstOrNull { card ->
                card.name.isNotBlank() && gearMatches(card.name, target)
            }
            if (matchCard != null) {
                return ScreenAction.Tap(
                    point = NormPoint(matchCard.centerX, GEAR_ROW_Y),
                    label = "EQUIP_GEAR_${matchCard.index}",
                    reason = "Equipar '${target}' no slot ${slotIdx + 1}",
                    postDelayMs = 450L
                )
            }
        }

        val phaseMs = valid.equipmentPhaseSec * 1000L
        val elapsedInPhase = if (state.sweepPhaseStartedAtMs > 0L) {
            screen.timestampMs - state.sweepPhaseStartedAtMs
        } else {
            0L
        }

        // Se ja varreu ida e volta pelo tempo limite e nao achou (ou esta em uso), volta para nao travar
        if (state.sweepPhaseStartedAtMs > 0L && elapsedInPhase >= phaseMs * 2L) {
            return BackNavigation.findBackAction(screen)
                ?: ScreenAction.Tap(NormPoint(0.140f, 0.945f), "BACK_VOLTAR", "Tempo limite de busca de equipamento; voltar")
        }

        val forward = if (elapsedInPhase >= phaseMs) !state.sweepDirectionForward else state.sweepDirectionForward
        val startX = if (forward) 0.84f else 0.14f
        val endX = if (forward) 0.14f else 0.84f
        return ScreenAction.Swipe(
            start = NormPoint(startX, GEAR_ROW_Y),
            end = NormPoint(endX, GEAR_ROW_Y),
            durationMs = 280L,
            reason = "Procurar ${missingGears.joinToString("/")} (${if (forward) "avancar" else "voltar"})",
            postDelayMs = 420L
        )
    }
}
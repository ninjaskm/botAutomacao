package com.matheus.bot

data class BotConfig(
    val fightTarget: Int = 0,
    val power1AfterSec: Int = 0,
    val usePower1: Boolean = true,
    val usePower2: Boolean = true,
    val usePower3: Boolean = true,
    val powerPct: Int = 55,
    val comboSwipesPerCycle: Int = 8,
    val comboSwipeDurationMs: Int = 180,
    val comboSwipeIntervalMs: Int = 250,
    val comboCycleMs: Int = 1700,
    val phaseSec: Int = 25,
    val equipmentPhaseSec: Int = 30,
    val captureScalePct: Int = 100,
    val barGame: Boolean = true,
    val record: Boolean = false,
    // 3 personagens por time, na ordem dos slots, separados por "|" (vazio = nao preencher o slot)
    val team1Heroes: String = DEFAULT_TEAM1,
    val team2Heroes: String = DEFAULT_TEAM2
) {
    companion object {
        const val DEFAULT_TEAM1 = "APOCALIPSE|FLASH|NEVASCA"
        const val DEFAULT_TEAM2 = "BATMAN|CAVALEIRO ARKHAM|CACADOR DE MARTE"

        /** Sempre devolve 3 itens (pode haver vazios). Aceita "|" e tambem o formato antigo com virgula. */
        fun splitSlots(raw: String): List<String> {
            val parts = raw.split("|", ",", ";", "\n").map { it.trim() }
            return List(3) { parts.getOrNull(it).orEmpty() }
        }

        fun joinSlots(raw: String, default: String): String {
            val slots = splitSlots(raw)
            return if (slots.all { it.isBlank() }) default else slots.joinToString("|")
        }
    }

    fun validated(): BotConfig {
        val validDuration = comboSwipeDurationMs.coerceIn(20, 500)
        return copy(
            fightTarget = fightTarget.coerceIn(0, 1000),
            power1AfterSec = power1AfterSec.coerceIn(0, 3600),
            powerPct = powerPct.coerceIn(1, 100),
            comboSwipesPerCycle = comboSwipesPerCycle.coerceIn(1, 20),
            comboSwipeDurationMs = validDuration,
            comboSwipeIntervalMs = comboSwipeIntervalMs.coerceIn(validDuration, 2000),
            comboCycleMs = comboCycleMs.coerceIn(300, 10000),
            phaseSec = phaseSec.coerceIn(3, 120),
            equipmentPhaseSec = equipmentPhaseSec.coerceIn(3, 120),
            captureScalePct = captureScalePct.coerceIn(30, 100),
            team1Heroes = joinSlots(team1Heroes, DEFAULT_TEAM1),
            team2Heroes = joinSlots(team2Heroes, DEFAULT_TEAM2)
        )
    }

    /** Personagem de cada slot (1, 2 e 3), normalizado; vazio = sem preferencia para o slot. */
    fun team1Slots(): List<String> = splitSlots(team1Heroes).map { OcrWord.normalizeText(it) }
    fun team2Slots(): List<String> = splitSlots(team2Heroes).map { OcrWord.normalizeText(it) }

    fun parsedTeam1(): List<String> = team1Slots().filter { it.isNotBlank() }
    fun parsedTeam2(): List<String> = team2Slots().filter { it.isNotBlank() }
}

package com.matheus.bot

data class SlotHeroSpec(
    val subName: String = "",
    val mainName: String = ""
) {
    val isBlank: Boolean get() = subName.isBlank() && mainName.isBlank()

    fun encode(): String {
        val sub = subName.replace("|", " ").replace("::", " ").trim()
        val main = mainName.replace("|", " ").replace("::", " ").trim()
        return if (sub.isBlank() && main.isBlank()) "" else "$sub::$main"
    }

    fun normalized(): SlotHeroSpec = SlotHeroSpec(
        subName = OcrWord.normalizeText(subName),
        mainName = OcrWord.normalizeText(mainName)
    )

    companion object {
        fun decode(raw: String): SlotHeroSpec {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return SlotHeroSpec()
            return if (trimmed.contains("::")) {
                val idx = trimmed.indexOf("::")
                SlotHeroSpec(
                    subName = trimmed.substring(0, idx).trim(),
                    mainName = trimmed.substring(idx + 2).trim()
                )
            } else {
                SlotHeroSpec(subName = "", mainName = trimmed)
            }
        }
    }
}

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
    val team1Heroes: String = DEFAULT_TEAM1,
    val team2Heroes: String = DEFAULT_TEAM2,
    val team1Gears: String = DEFAULT_TEAM_GEARS,
    val team2Gears: String = DEFAULT_TEAM_GEARS
) {
    companion object {
        const val DEFAULT_TEAM1 = "CONTENCAO::APOCALIPSE|::FLASH REVERSO|::NEVASCA"
        const val DEFAULT_TEAM2 = "BATMAN NINJA::BATMAN|ARKHAM KNIGHT::CAVALEIRO ARKHAM|NOITE MAIS DENSA::CACADOR DE MARTE"
        const val DEFAULT_TEAM_GEARS = ";;|;;|;;"

        fun splitSpecs(raw: String): List<SlotHeroSpec> {
            val parts = raw.split("|", ",", "\n").map { it.trim() }
            return List(3) { SlotHeroSpec.decode(parts.getOrNull(it).orEmpty()) }
        }

        fun encodeSpecs(specs: List<SlotHeroSpec>): String =
            List(3) { specs.getOrNull(it)?.encode().orEmpty() }.joinToString("|")

        fun joinSlots(raw: String, default: String): String {
            val specs = splitSpecs(raw)
            return if (specs.all { it.isBlank }) default else encodeSpecs(specs)
        }

        fun splitGearSlots(raw: String): List<List<String>> {
            val slotBlocks = raw.split("|")
            return List(3) { slotIdx ->
                val items = slotBlocks.getOrNull(slotIdx).orEmpty().split(";")
                List(3) { gearIdx -> items.getOrNull(gearIdx).orEmpty().trim() }
            }
        }

        fun encodeGearSlots(slots: List<List<String>>): String =
            List(3) { s ->
                List(3) { g ->
                    slots.getOrNull(s)?.getOrNull(g).orEmpty().replace("|", " ").replace(";", " ").trim()
                }.joinToString(";")
            }.joinToString("|")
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
            team2Heroes = joinSlots(team2Heroes, DEFAULT_TEAM2),
            team1Gears = encodeGearSlots(splitGearSlots(team1Gears)),
            team2Gears = encodeGearSlots(splitGearSlots(team2Gears))
        )
    }

    fun team1Specs(): List<SlotHeroSpec> = splitSpecs(team1Heroes).map { it.normalized() }
    fun team2Specs(): List<SlotHeroSpec> = splitSpecs(team2Heroes).map { it.normalized() }

    fun team1GearSpecs(): List<List<String>> = splitGearSlots(team1Gears).map { list -> list.map { OcrWord.normalizeText(it) } }
    fun team2GearSpecs(): List<List<String>> = splitGearSlots(team2Gears).map { list -> list.map { OcrWord.normalizeText(it) } }

    fun parsedTeam1(): List<String> = team1Specs().filterNot { it.isBlank }.map { "${it.subName} ${it.mainName}".trim() }
    fun parsedTeam2(): List<String> = team2Specs().filterNot { it.isBlank }.map { "${it.subName} ${it.mainName}".trim() }
}
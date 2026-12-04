package com.matheus.bot

data class BotConfig(
    // Objetivo: 9 lutas por ciclo, por palavra dele.
    val fightTarget: Int = 9,
    // Atraso do P1: segundos sem o P2 antes de usar o Especial 1.
    // Antes o campo nao decidia nada (o P1 usava 30 s fixos) e so
    // controlava o rotulo "Ult. esp" do overlay; agora ele decide.
    // Padrao 30 = igual ao comportamento de antes. 0 = usar assim
    // que carregar.
    val power1AfterSec: Int = 30,
    val usePower1: Boolean = true,
    val usePower2: Boolean = true,
    val usePower3: Boolean = true,
    val comboSwipesPerCycle: Int = 8,
    val comboSwipeDurationMs: Int = 130,
    // Intervalo entre os golpes: 200 ms (folga de 70 ms entre um golpe
    // e o outro). Era 159 (folga de 29 ms) e o jogo nao reconhecia o
    // combo 2: o 2o golpe vinha rapido demais. Mais relaxado agora.
    val comboSwipeIntervalMs: Int = 200,
    // Ciclo total: combo de 8 swipes (~1,53 s) + pausa de ~0,25 s.
    // O especial so e tentado na pausa (pos-combo e no decide antes do
    // proximo combo). Pausa de 250 ms por palavra dele.
    val comboCycleMs: Int = 1780,
    val phaseSec: Int = 25,
    val equipmentPhaseSec: Int = 30,
    val captureScalePct: Int = 100,
    val record: Boolean = false,
    val team1Heroes: String = DEFAULT_TEAM1,
    val team2Heroes: String = DEFAULT_TEAM2,
    val team1Gears: String = DEFAULT_TEAM_GEARS,
    val team2Gears: String = DEFAULT_TEAM_GEARS
) {
    companion object {
        const val DEFAULT_TEAM1 = "||"
        const val DEFAULT_TEAM2 = "||"
        const val DEFAULT_TEAM_GEARS = ";;|;;|;;"

        fun splitSpecs(raw: String): List<SlotHeroSpec> = TeamCodec.splitSpecs(raw)
        fun encodeSpecs(specs: List<SlotHeroSpec>): String = TeamCodec.encodeSpecs(specs)
        fun joinSlots(raw: String, default: String): String = TeamCodec.joinSlots(raw, default)
        fun splitGearSlots(raw: String): List<List<String>> = TeamCodec.splitGearSlots(raw)
        fun encodeGearSlots(slots: List<List<String>>): String = TeamCodec.encodeGearSlots(slots)
    }

    fun validated(): BotConfig {
        val validDuration = comboSwipeDurationMs.coerceIn(20, 500)
        return copy(
            fightTarget = fightTarget.coerceIn(0, 1000),
            power1AfterSec = power1AfterSec.coerceIn(0, 3600),
            comboSwipesPerCycle = comboSwipesPerCycle.coerceIn(1, 20),
            comboSwipeDurationMs = validDuration,
            comboSwipeIntervalMs = comboSwipeIntervalMs.coerceIn(validDuration, 2000),
            comboCycleMs = comboCycleMs.coerceIn(300, 10000),
            phaseSec = phaseSec.coerceIn(3, 120),
            equipmentPhaseSec = equipmentPhaseSec.coerceIn(3, 120),
            captureScalePct = captureScalePct.coerceIn(30, 100),
            team1Heroes = TeamCodec.joinSlots(team1Heroes, DEFAULT_TEAM1),
            team2Heroes = TeamCodec.joinSlots(team2Heroes, DEFAULT_TEAM2),
            team1Gears = TeamCodec.encodeGearSlots(TeamCodec.splitGearSlots(team1Gears)),
            team2Gears = TeamCodec.encodeGearSlots(TeamCodec.splitGearSlots(team2Gears))
        )
    }

    fun team1Specs(): List<SlotHeroSpec> = TeamCodec.splitSpecs(team1Heroes).map { it.normalized() }
    fun team2Specs(): List<SlotHeroSpec> = TeamCodec.splitSpecs(team2Heroes).map { it.normalized() }

    fun parsedTeam1(): List<String> = team1Specs().filterNot { it.isBlank }.map { "${it.subName} ${it.mainName}".trim() }
    fun parsedTeam2(): List<String> = team2Specs().filterNot { it.isBlank }.map { "${it.subName} ${it.mainName}".trim() }

    fun team1GearSpecs(): List<List<String>> = TeamCodec.splitGearSlots(team1Gears).map { list -> list.map { OcrWord.normalizeText(it) } }
    fun team2GearSpecs(): List<List<String>> = TeamCodec.splitGearSlots(team2Gears).map { list -> list.map { OcrWord.normalizeText(it) } }
}

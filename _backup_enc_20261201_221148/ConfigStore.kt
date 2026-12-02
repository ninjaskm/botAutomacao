package com.matheus.bot

import android.content.Context
import androidx.core.content.edit

object ConfigStore {
    private const val PREFS = "bot_config_prefs"

    fun save(context: Context, config: BotConfig) {
        val v = config.validated()
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit(commit = true) {
            putInt("fightTarget", v.fightTarget)
            putInt("power1AfterSec", v.power1AfterSec)
            putBoolean("usePower1", v.usePower1)
            putBoolean("usePower2", v.usePower2)
            putBoolean("usePower3", v.usePower3)
            putInt("powerPct", v.powerPct)
            putInt("comboSwipesPerCycle", v.comboSwipesPerCycle)
            putInt("comboSwipeDurationMs", v.comboSwipeDurationMs)
            putInt("comboSwipeIntervalMs", v.comboSwipeIntervalMs)
            putInt("comboCycleMs", v.comboCycleMs)
            putInt("phaseSec", v.phaseSec)
            putInt("equipmentPhaseSec", v.equipmentPhaseSec)
            putBoolean("barGame", v.barGame)
            putString("team1Heroes", v.team1Heroes)
            putString("team2Heroes", v.team2Heroes)
            putString("team1Gears", v.team1Gears)
            putString("team2Gears", v.team2Gears)
        }
    }

    fun load(context: Context): BotConfig {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return BotConfig(
            fightTarget = p.getInt("fightTarget", 0),
            power1AfterSec = p.getInt("power1AfterSec", 0),
            usePower1 = p.getBoolean("usePower1", true),
            usePower2 = p.getBoolean("usePower2", true),
            usePower3 = p.getBoolean("usePower3", true),
            powerPct = p.getInt("powerPct", 55),
            comboSwipesPerCycle = p.getInt("comboSwipesPerCycle", 8),
            comboSwipeDurationMs = p.getInt("comboSwipeDurationMs", 130),
            comboSwipeIntervalMs = p.getInt("comboSwipeIntervalMs", 159),
            comboCycleMs = p.getInt("comboCycleMs", 1250),
            phaseSec = p.getInt("phaseSec", 25),
            equipmentPhaseSec = p.getInt("equipmentPhaseSec", 30),
            barGame = p.getBoolean("barGame", true),
            team1Heroes = p.getString("team1Heroes", null) ?: BotConfig().team1Heroes,
            team2Heroes = p.getString("team2Heroes", null) ?: BotConfig().team2Heroes,
            team1Gears = p.getString("team1Gears", null) ?: "BASTOES DE ESGRIMA ENERGIZADOS;ESTRELA DA MANHA DE METAL ENESIMO;KAMA DO REINO INFERIOR|RIFLE PERSONALIZADO;ARMADURA PEITORAL LEXCORP V1;TRAJE DO CACADOR DE MARTE|PLACA PEITORAL DIVINA DO QUARTO MUNDO;MACA DIVINA DO QUARTO MUNDO;MANOPLAS LEXCORP V2",
            team2Gears = p.getString("team2Gears", null) ?: "PLACA PEITORAL DIVINA DO QUARTO MUNDO;MACA DIVINA DO QUARTO MUNDO;ARMADURA PEITORAL LEXCORP V1|RIFLE PERSONALIZADO;KAMA DO REINO INFERIOR;ESTRELA DA MANHA DE METAL ENESIMO|BASTOES DE ESGRIMA ENERGIZADOS;TRAJE DO CACADOR DE MARTE;MARCA DE LADY SHIVA"
        ).validated()
    }
}
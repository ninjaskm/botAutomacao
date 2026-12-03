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
            // O objetivo e 9 lutas por ciclo. 0 era "sem objetivo"
            // (lutar para sempre); quem nunca mexeu passa a 9.
            fightTarget = p.getInt("fightTarget", 9).let { if (it == 0) 9 else it },
            power1AfterSec = p.getInt("power1AfterSec", 0),
            usePower1 = p.getBoolean("usePower1", true),
            usePower2 = p.getBoolean("usePower2", true),
            usePower3 = p.getBoolean("usePower3", true),
            powerPct = p.getInt("powerPct", 55),
            comboSwipesPerCycle = p.getInt("comboSwipesPerCycle", 8),
            comboSwipeDurationMs = p.getInt("comboSwipeDurationMs", 130),
            // Migracao do intervalo: era 159 e passou a 200 (combo 2 nao
            // era reconhecido com a folga de 29 ms). Valor diferente foi
            // escolha dele e nao muda.
            comboSwipeIntervalMs = p.getInt("comboSwipeIntervalMs", 200).let { if (it == 159) 200 else it },
            // Migracao unica: o padrao antigo era 1250 (combo de 1,25 s sem
            // pausa) e passou por 1550 (pausa 0,30 s). Agora 1780 (combo
            // 1,53 s com intervalo de 200 ms + pausa 0,25 s, por palavra
            // dele). Valor diferente foi escolha dele e nao muda.
            comboCycleMs = p.getInt("comboCycleMs", 1780).let { if (it == 1250 || it == 1550 || it == 2000) 1780 else it },
            phaseSec = p.getInt("phaseSec", 25),
            equipmentPhaseSec = p.getInt("equipmentPhaseSec", 30),
            barGame = p.getBoolean("barGame", true),
            team1Heroes = p.getString("team1Heroes", null) ?: BotConfig().team1Heroes,
            team2Heroes = p.getString("team2Heroes", null) ?: BotConfig().team2Heroes,
            team1Gears = p.getString("team1Gears", null) ?: BotConfig.DEFAULT_TEAM_GEARS,
            team2Gears = p.getString("team2Gears", null) ?: BotConfig.DEFAULT_TEAM_GEARS
        ).validated()
    }
}

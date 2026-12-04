package com.matheus.bot

import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object BotTraceLogger {
    private val fmt = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
    private var lastLineHash: Int = 0
    private var repeatCount: Int = 0

    private fun logFile(): File? {
        val ctx = BotAccessibilityService.instance ?: return null
        val dir = ctx.getExternalFilesDir(null) ?: return null
        if (!dir.exists()) dir.mkdirs()
        return File(dir, "bot_relatorio.txt")
    }

    fun clear() {
        try {
            lastLineHash = 0
            repeatCount = 0
            logFile()?.writeText("=== INICIO DO RELATORIO (${fmt.format(Date())}) ===\n")
        } catch (_: Throwable) {
        }
    }

    // Decisao de poder: e aqui que o especial vive ou morre. Uma linha
    // por tentativa, com o quadro que decidiu e o motivo — antes so
    // havia o PWR, e um P1=100 sem disparo nao dizia por que. A origem
    // diz onde a decisao foi tomada: PRE-COMBO (no decide, antes do
    // combo) ou POS-COMBO (no intervalo, depois do combo). MG_APOS e
    // o resultado da sonda de minigame depois do disparo (so existe
    // quando um poder disparou no pos-combo).
    fun logPowerCheck(
        hudDetected: Boolean,
        powerBrightness: FloatArray?,
        latchedPower: List<Float>,
        selected: Int?,
        guardAllowed: Boolean?,
        motivo: PowerDecisionReason? = null,
        miniGameApos: Boolean? = null,
        origem: String = "POS-COMBO"
    ) {
        try {
            val file = logFile() ?: return
            val p = powerBrightness
            val pwr = if (p == null) "[-,-,-]" else "[${((p.getOrNull(0) ?: 0f) * 100).toInt()},${((p.getOrNull(1) ?: 0f) * 100).toInt()},${((p.getOrNull(2) ?: 0f) * 100).toInt()}]"
            val latch = "[${((latchedPower.getOrNull(0) ?: 0f) * 100).toInt()},${((latchedPower.getOrNull(1) ?: 0f) * 100).toInt()},${((latchedPower.getOrNull(2) ?: 0f) * 100).toInt()}]"
            val guard = when (guardAllowed) {
                true -> "ok"
                false -> "bloqueada"
                null -> "-"
            }
            val motivoTxt = motivo?.name ?: "-"
            val mgApos = when (miniGameApos) {
                true -> "sim"
                false -> "nao"
                null -> "-"
            }
            file.appendText("[${fmt.format(Date())}] $origem HUD=${if (hudDetected) "sim" else "nao"} PWR=$pwr LATCH=$latch SEL=${selected?.let { "P$it" } ?: "nenhum"} GUARDA=$guard MOTIVO=$motivoTxt MG_APOS=$mgApos\n")
        } catch (_: Throwable) {
        }
    }

    fun logStep(
        rawModule: Sc,
        effectiveModule: Sc,
        screen: ScreenSnapshot,
        state: BotRuntimeState,
        action: ScreenAction
    ) {
        try {
            val file = logFile() ?: return
            if (file.length() > 2_000_000L) file.writeText("=== RELATORIO TRUNCADO ===\n")
            val actionDesc = when (action) {
                is ScreenAction.Tap -> "TAP[${action.label}] (${"%.3f".format(Locale.US, action.point.x)}, ${"%.3f".format(Locale.US, action.point.y)}) | ${action.reason}"
                is ScreenAction.Swipe -> "SWIPE (${"%.3f".format(Locale.US, action.start.x)},${"%.3f".format(Locale.US, action.start.y)})->(${"%.3f".format(Locale.US, action.end.x)},${"%.3f".format(Locale.US, action.end.y)}) drag=${action.isCardDrag} | ${action.reason}"
                is ScreenAction.Wait -> "WAIT(${action.delayMs}ms) | ${action.reason}"
                is ScreenAction.TriggerPower -> "POWER_${action.powerIndex}"
                is ScreenAction.RunMiniGame -> "MINIGAME_${action.hint.kind}"
                is ScreenAction.RunComboCycle -> "COMBO"
                is ScreenAction.Stop -> "STOP | ${action.reason}"
            }

            val ocrSummary = screen.words.take(28).joinToString(" ; ") { w ->
                "${w.normalized}@(${"%.2f".format(Locale.US, w.bounds.centerX)},${"%.2f".format(Locale.US, w.bounds.centerY)})"
            }

            val signature = "$rawModule|$effectiveModule|${screen.teamSlots}|$actionDesc".hashCode()
            if (signature == lastLineHash && action is ScreenAction.Wait) {
                repeatCount++
                return
            }
            if (repeatCount > 0) {
                file.appendText("   ... (Wait repetido ${repeatCount}x)\n")
                repeatCount = 0
            }
            lastLineHash = signature

            val line = buildString {
                append("[${fmt.format(Date())}] ")
                append("TELA=${effectiveModule.name}")
                if (rawModule != effectiveModule) append("(raw=${rawModule.name})")
                append(" | SLOTS=${screen.teamSlots}")
                append(" | TOPO=${screen.topSlotHeroes}")
                // Poder lido no HUD (0 ou 100, so numeros): mostra se o P2
                // foi detectado como pronto nos momentos de decisao.
                val p = screen.powerBrightness
                append(" | PWR=[${((p.getOrNull(0) ?: 0f) * 100).toInt()},${((p.getOrNull(1) ?: 0f) * 100).toInt()},${((p.getOrNull(2) ?: 0f) * 100).toInt()}]")
                append(" | STATE(backup=${state.hasBackupTeamAvailable}, usingBkp=${state.usingBackupTeam}, needEq=${state.needsEquipmentCheckInCycle}, pendEq=${state.pendingEquipmentSlots}, actEq=${state.activeEquipmentSlot})")
                append("\n   ACAO: $actionDesc")
                append("\n   OCR: $ocrSummary\n")
            }
            file.appendText(line)
        } catch (_: Throwable) {
        }
    }
}

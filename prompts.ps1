$proj = "C:\Users\teteu\Desktop\bot2"
Set-Location $proj

# 1. BotConfig.kt: adiciona lista de personagens da Equipe 1 e Equipe 2
$configCode = @'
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
    val comboCycleMs: Int = 1800,
    val phaseSec: Int = 25,
    val equipmentPhaseSec: Int = 30,
    val captureScalePct: Int = 100,
    val barGame: Boolean = true,
    val record: Boolean = false,
    val team1Heroes: String = "APOCALIPSE, FLASH, NEVASCA",
    val team2Heroes: String = "BATMAN, CAVALEIRO ARKHAM, CACADOR DE MARTE"
) {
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
            team1Heroes = team1Heroes.trim().ifEmpty { "APOCALIPSE, FLASH, NEVASCA" },
            team2Heroes = team2Heroes.trim().ifEmpty { "BATMAN, CAVALEIRO ARKHAM, CACADOR DE MARTE" }
        )
    }

    fun parsedTeam1(): List<String> = parseHeroList(team1Heroes)
    fun parsedTeam2(): List<String> = parseHeroList(team2Heroes)

    private fun parseHeroList(raw: String): List<String> {
        return raw.split(",", ";", "\n")
            .map { OcrWord.normalizeText(it) }
            .filter { it.isNotBlank() }
    }
}
'@
[System.IO.File]::WriteAllText("$proj\app\src\main\java\com\matheus\bot\BotConfig.kt", ($configCode.Trim() + "`n"), [System.Text.UTF8Encoding]::new($false))

# 2. ConfigStore.kt: salva e carrega team1Heroes e team2Heroes
$storeCode = @'
package com.matheus.bot

import android.content.Context

object ConfigStore {
    private const val PREFS = "bot_config_prefs"

    fun save(context: Context, config: BotConfig) {
        val v = config.validated()
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putInt("fightTarget", v.fightTarget)
            .putInt("power1AfterSec", v.power1AfterSec)
            .putBoolean("usePower1", v.usePower1)
            .putBoolean("usePower2", v.usePower2)
            .putBoolean("usePower3", v.usePower3)
            .putInt("powerPct", v.powerPct)
            .putInt("comboSwipesPerCycle", v.comboSwipesPerCycle)
            .putInt("comboSwipeDurationMs", v.comboSwipeDurationMs)
            .putInt("comboSwipeIntervalMs", v.comboSwipeIntervalMs)
            .putInt("comboCycleMs", v.comboCycleMs)
            .putInt("phaseSec", v.phaseSec)
            .putInt("equipmentPhaseSec", v.equipmentPhaseSec)
            .putBoolean("barGame", v.barGame)
            .putString("team1Heroes", v.team1Heroes)
            .putString("team2Heroes", v.team2Heroes)
            .apply()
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
            comboSwipeDurationMs = p.getInt("comboSwipeDurationMs", 180),
            comboSwipeIntervalMs = p.getInt("comboSwipeIntervalMs", 250),
            comboCycleMs = p.getInt("comboCycleMs", 1800),
            phaseSec = p.getInt("phaseSec", 25),
            equipmentPhaseSec = p.getInt("equipmentPhaseSec", 30),
            barGame = p.getBoolean("barGame", true),
            team1Heroes = p.getString("team1Heroes", "APOCALIPSE, FLASH, NEVASCA") ?: "APOCALIPSE, FLASH, NEVASCA",
            team2Heroes = p.getString("team2Heroes", "BATMAN, CAVALEIRO ARKHAM, CACADOR DE MARTE") ?: "BATMAN, CAVALEIRO ARKHAM, CACADOR DE MARTE"
        ).validated()
    }
}
'@
[System.IO.File]::WriteAllText("$proj\app\src\main\java\com\matheus\bot\ConfigStore.kt", ($storeCode.Trim() + "`n"), [System.Text.UTF8Encoding]::new($false))

# 3. ScreenModels.kt: inclui fullText na carta e topSlotHeroes no snapshot
$modelsFile = "$proj\app\src\main\java\com\matheus\bot\ScreenModels.kt"
$modelsCode = [System.IO.File]::ReadAllText($modelsFile)
$modelsCode = $modelsCode.Replace(
@'
data class RosterCardInfo(
    val index: Int,
    val centerX: Float,
    val name: String,
    val isAvailable: Boolean
)
'@,
@'
data class RosterCardInfo(
    val index: Int,
    val centerX: Float,
    val name: String,
    val fullText: String,
    val isAvailable: Boolean
)
'@
).Replace(
    "    val teamSlots: List<TeamSlotState> = emptyList(),",
    "    val teamSlots: List<TeamSlotState> = emptyList(),`n    val topSlotHeroes: List<String> = emptyList(),"
)
[System.IO.File]::WriteAllText($modelsFile, $modelsCode, [System.Text.UTF8Encoding]::new($false))

# 4. ScreenCaptureAnalyzer.kt: extrai texto completo das cartas inferiores e dos 3 slots superiores
$analyzerFile = "$proj\app\src\main\java\com\matheus\bot\ScreenCaptureAnalyzer.kt"
$analyzerCode = [System.IO.File]::ReadAllText($analyzerFile)

$analyzerCode = $analyzerCode.Replace(
    "        val teamSlots = inspectTopTeamSlots(bitmap, words)",
    "        val teamSlots = inspectTopTeamSlots(bitmap, words)`n        val topSlotHeroes = inspectTopSlotHeroes(words)"
).Replace(
    "            teamSlots = teamSlots,",
    "            teamSlots = teamSlots,`n            topSlotHeroes = topSlotHeroes,"
)

$oldRosterFn = @'
    private fun inspectBottomRosterCards(bitmap: Bitmap, words: List<OcrWord>): List<RosterCardInfo> {
        val cardCentersX = listOf(0.105f, 0.245f, 0.385f, 0.525f, 0.665f, 0.805f)
        val portraitYs = listOf(0.55f, 0.63f, 0.71f)

        return cardCentersX.mapIndexed { idx, cx ->
            var sumLum = 0f
            for (py in portraitYs) {
                sumLum += sampleLuminance(bitmap, cx, py)
            }
            val avgPortraitLum = sumLum / portraitYs.size

            var hasYellowEnergyBar = false
            for (dx in listOf(-0.025f, 0f, 0.025f)) {
                val c = samplePixel(bitmap, cx + dx, 0.834f)
                val r = Color.red(c) / 255f
                val g = Color.green(c) / 255f
                val b = Color.blue(c) / 255f
                if (r > 0.65f && g > 0.45f && (r - b) > 0.25f) {
                    hasYellowEnergyBar = true
                    break
                }
            }

            val cardWords = words
                .filter { w ->
                    w.bounds.centerX in (cx - 0.068f)..(cx + 0.068f) &&
                        w.bounds.centerY in 0.70f..0.82f &&
                        !w.normalized.endsWith("K")
                }
                .sortedBy { it.bounds.centerY }

            val heroName = cardWords.lastOrNull()?.rawText?.trim()
                ?: cardWords.firstOrNull()?.rawText?.trim()
                ?: "Carta #${idx + 1}"

            val available = hasYellowEnergyBar || avgPortraitLum > 0.26f
            RosterCardInfo(
                index = idx,
                centerX = cx,
                name = heroName,
                isAvailable = available
            )
        }
    }
'@

$newRosterFn = @'
    private fun inspectTopSlotHeroes(words: List<OcrWord>): List<String> {
        val slotCentersX = listOf(0.10f, 0.27f, 0.45f)
        return slotCentersX.map { cx ->
            words.filter { w ->
                w.bounds.centerX in (cx - 0.075f)..(cx + 0.075f) &&
                    w.bounds.centerY in 0.16f..0.35f &&
                    !w.normalized.endsWith("K")
            }
                .sortedBy { it.bounds.centerY }
                .joinToString(" ") { it.normalized }
        }
    }

    private fun inspectBottomRosterCards(bitmap: Bitmap, words: List<OcrWord>): List<RosterCardInfo> {
        val cardCentersX = listOf(0.105f, 0.245f, 0.385f, 0.525f, 0.665f, 0.805f)
        val portraitYs = listOf(0.55f, 0.63f, 0.71f)

        return cardCentersX.mapIndexed { idx, cx ->
            var sumLum = 0f
            for (py in portraitYs) {
                sumLum += sampleLuminance(bitmap, cx, py)
            }
            val avgPortraitLum = sumLum / portraitYs.size

            var hasYellowEnergyBar = false
            for (dx in listOf(-0.025f, 0f, 0.025f)) {
                for (ey in listOf(0.830f, 0.836f, 0.842f)) {
                    val c = samplePixel(bitmap, cx + dx, ey)
                    val r = Color.red(c) / 255f
                    val g = Color.green(c) / 255f
                    val b = Color.blue(c) / 255f
                    if (r > 0.62f && g > 0.42f && (r - b) > 0.22f) {
                        hasYellowEnergyBar = true
                        break
                    }
                }
            }

            val cardWords = words
                .filter { w ->
                    w.bounds.centerX in (cx - 0.068f)..(cx + 0.068f) &&
                        w.bounds.centerY in 0.67f..0.83f &&
                        !w.normalized.endsWith("K") &&
                        w.normalized.any { it.isLetter() }
                }
                .sortedBy { it.bounds.centerY }

            val heroName = cardWords.lastOrNull()?.rawText?.trim()
                ?: cardWords.firstOrNull()?.rawText?.trim()
                ?: "Carta #${idx + 1}"

            val fullText = cardWords.joinToString(" ") { it.normalized }
            val available = hasYellowEnergyBar || avgPortraitLum > 0.22f

            RosterCardInfo(
                index = idx,
                centerX = cx,
                name = heroName,
                fullText = fullText,
                isAvailable = available
            )
        }
    }
'@

if (-not $analyzerCode.Contains($oldRosterFn)) {
    throw "inspectBottomRosterCards nao encontrado em ScreenCaptureAnalyzer.kt."
}
$analyzerCode = $analyzerCode.Replace($oldRosterFn, $newRosterFn)
[System.IO.File]::WriteAllText($analyzerFile, $analyzerCode, [System.Text.UTF8Encoding]::new($false))

# 5. TeamScreen.kt: seleciona somente os personagens da equipe alvo e nunca rola enquanto um alvo estiver visível
$teamCode = @'
package com.matheus.bot.screens

import com.matheus.bot.*

class TeamScreen(private val emptyMode: Boolean) : ScreenModule {
    override val id: Sc = if (emptyMode) Sc.EQUIPE_VAZIA else Sc.SUBSTITUICOES

    companion object {
        val TEAM_SLOT_X = listOf(0.10f, 0.27f, 0.45f)
        const val TEAM_SLOT_Y = 0.20f
        const val ROSTER_ROW_Y = 0.62f

        val CREATE_BUTTON_C_POINT = NormPoint(0.640f, 0.340f)
        val CONFIRM_BUTTON_C_POINT = NormPoint(0.685f, 0.270f)
    }

    private fun isCreateTeamScreen(screen: ScreenSnapshot): Boolean {
        return screen.hasWord("CRIE SUA EQUIPE", yRange = 0.0f..0.42f) &&
            !screen.hasWord("SUBSTITUICOES", "CONFIRMAR", yRange = 0.0f..0.42f)
    }

    private fun isSubstitutionsScreen(screen: ScreenSnapshot): Boolean {
        if (isCreateTeamScreen(screen)) return false

        val hasSubstHeader = screen.hasWord(
            "SUBSTITUICOES",
            "CONFIRMAR",
            "PELO MENOS UM",
            "PERSONAGEM VIVO",
            yRange = 0.04f..0.40f
        )
        val hasCancelAndSort = screen.hasWord("CANCELAR", xRange = 0.0f..0.32f, yRange = 0.85f..1.0f) &&
            screen.hasWord("CLASSIFICAR", "NIVEL", "DANO", "SAUDE", xRange = 0.72f..0.95f, yRange = 0.24f..0.42f)
        val hasDeadSlotsWithCancel = screen.hasWord("CANCELAR", xRange = 0.0f..0.32f, yRange = 0.85f..1.0f) &&
            screen.teamSlots.any { it == TeamSlotState.DEAD }

        return hasSubstHeader || hasCancelAndSort || hasDeadSlotsWithCancel
    }

    override fun matches(screen: ScreenSnapshot): Boolean {
        return if (emptyMode) isCreateTeamScreen(screen) else isSubstitutionsScreen(screen)
    }

    private fun resolveConfirmLetterCPoint(screen: ScreenSnapshot): NormPoint {
        return if (emptyMode) {
            val btn = screen.findWord("CRIE SUA EQUIPE", xRange = 0.54f..0.84f, yRange = 0.28f..0.40f)
            if (btn != null) {
                NormPoint(
                    x = (btn.bounds.left + 0.025f).coerceIn(0.61f, 0.67f),
                    y = btn.bounds.centerY.coerceIn(0.32f, 0.36f)
                )
            } else {
                CREATE_BUTTON_C_POINT
            }
        } else {
            val btn = screen.findWord("CONFIRMAR", xRange = 0.62f..0.89f, yRange = 0.22f..0.33f)
            if (btn != null) {
                NormPoint(
                    x = (btn.bounds.left + 0.025f).coerceIn(0.66f, 0.71f),
                    y = btn.bounds.centerY.coerceIn(0.25f, 0.29f)
                )
            } else {
                CONFIRM_BUTTON_C_POINT
            }
        }
    }

    private fun matchesHeroName(cardText: String, targetHero: String): Boolean {
        if (cardText.isBlank() || targetHero.isBlank()) return false
        if (cardText.contains(targetHero)) return true
        val tokens = targetHero.split(" ").filter { it.length >= 4 }
        return tokens.isNotEmpty() && tokens.all { token -> cardText.contains(token) }
    }

    override fun decide(screen: ScreenSnapshot, state: BotRuntimeState, config: BotConfig): ScreenAction {
        if ((screen.timestampMs - state.lastGestureAtMs) < 750L) {
            return ScreenAction.Wait("Aguardando encaixe da carta no slot", delayMs = 300L)
        }

        val slots = if (screen.teamSlots.size == 3) {
            screen.teamSlots
        } else {
            listOf(TeamSlotState.EMPTY, TeamSlotState.EMPTY, TeamSlotState.EMPTY)
        }

        val targetSlotIndex = slots.indexOfFirst { it == TeamSlotState.EMPTY || it == TeamSlotState.DEAD }
        if (targetSlotIndex == -1) {
            val confirmPoint = resolveConfirmLetterCPoint(screen)
            return ScreenAction.Tap(
                point = confirmPoint,
                label = "CONFIRMAR_EQUIPE",
                reason = "Equipe pronta; tocar no C de ${if (emptyMode) "CRIE SUA EQUIPE" else "CONFIRMAR"}"
            )
        }

        val valid = config.validated()
        val desiredHeroes = if (emptyMode) valid.parsedTeam1() else valid.parsedTeam2()

        // Filtra os personagens desejados que ainda não estão vivos nos slots superiores
        val alreadyAliveTexts = slots.mapIndexedNotNull { idx, slotState ->
            if (slotState == TeamSlotState.ALIVE) screen.topSlotHeroes.getOrNull(idx).orEmpty() else null
        }

        val missingHeroes = desiredHeroes.filter { target ->
            alreadyAliveTexts.none { placedText -> matchesHeroName(placedText, target) }
        }
        val searchPool = if (missingHeroes.isNotEmpty()) missingHeroes else desiredHeroes

        // Procura primeiro entre as cartas atualmente visíveis na tela (NUNCA rola se um alvo estiver visível!)
        val matchingVisibleCard = screen.rosterCards.firstOrNull { card ->
            card.isAvailable &&
                card.fullText.isNotBlank() &&
                searchPool.any { target -> matchesHeroName(card.fullText, target) }
        }

        val slotStateLabel = if (slots[targetSlotIndex] == TeamSlotState.DEAD) "morto" else "vazio"
        val targetSlotPoint = NormPoint(TEAM_SLOT_X[targetSlotIndex], TEAM_SLOT_Y)

        if (matchingVisibleCard != null) {
            return ScreenAction.Swipe(
                start = NormPoint(matchingVisibleCard.centerX, ROSTER_ROW_Y),
                end = targetSlotPoint,
                durationMs = 580L,
                reason = "Arrastar ${matchingVisibleCard.name} -> slot ${targetSlotIndex + 1} ($slotStateLabel)"
            )
        }

        // Nenhum personagem alvo está visível na tela atual -> rolar a barra inferior para procurar
        val phaseMs = valid.phaseSec * 1000L
        val elapsedInPhase = if (state.sweepPhaseStartedAtMs > 0L) {
            screen.timestampMs - state.sweepPhaseStartedAtMs
        } else {
            0L
        }
        val forward = if (elapsedInPhase >= phaseMs) !state.sweepDirectionForward else state.sweepDirectionForward
        val startX = if (forward) 0.78f else 0.16f
        val endX = if (forward) 0.16f else 0.78f
        val missingPreview = searchPool.take(2).joinToString("/")

        return ScreenAction.Swipe(
            start = NormPoint(startX, ROSTER_ROW_Y),
            end = NormPoint(endX, ROSTER_ROW_Y),
            durationMs = 320L,
            reason = "Procurar $missingPreview (${if (forward) "próximos" else "voltar"})"
        )
    }
}
'@
[System.IO.File]::WriteAllText("$proj\app\src\main\java\com\matheus\bot\screens\TeamScreen.kt", ($teamCode.Trim() + "`n"), [System.Text.UTF8Encoding]::new($false))

# 6. Brain.kt: reinicia o cronômetro de varredura sempre que arrastar um personagem alvo
$brainFile = "$proj\app\src\main\java\com\matheus\bot\Brain.kt"
$brainCode = [System.IO.File]::ReadAllText($brainFile)
$oldSweepReset = "sweepPhaseStartedAtMs = if (isSweep && (state.sweepPhaseStartedAtMs == 0L || invert)) nowMs else state.sweepPhaseStartedAtMs,"
$newSweepReset = "sweepPhaseStartedAtMs = if (isVerticalCardDrag || (isSweep && (state.sweepPhaseStartedAtMs == 0L || invert))) nowMs else state.sweepPhaseStartedAtMs,"
if ($brainCode.Contains($oldSweepReset)) {
    $brainCode = $brainCode.Replace($oldSweepReset, $newSweepReset)
    [System.IO.File]::WriteAllText($brainFile, $brainCode, [System.Text.UTF8Encoding]::new($false))
}

# 7. MainActivity.kt: adiciona campos editáveis para Equipe 1 e Equipe 2 na tela de configuração
$mainFile = "$proj\app\src\main\java\com\matheus\bot\MainActivity.kt"
$mainCode = [System.IO.File]::ReadAllText($mainFile)
if (-not $mainCode.Contains("team1Input")) {
    $mainCode = $mainCode.Replace(
        "    private lateinit var fightTargetInput: EditText",
        "    private lateinit var fightTargetInput: EditText`n    private lateinit var team1Input: EditText`n    private lateinit var team2Input: EditText"
    ).Replace(
@'
        fightTargetInput = createNumberInput(saved.fightTarget, bgInput, textPrimary)
        matchCard.addView(
            labeledField(
                title = "Meta de lutas por ciclo",
                description = "Quantas lutas vencer antes de parar e coletar (0 = jogar até toda a equipe morrer).",
                input = fightTargetInput,
                titleColor = textPrimary,
                descColor = textSecondary
            )
        )
'@,
@'
        fightTargetInput = createNumberInput(saved.fightTarget, bgInput, textPrimary)
        matchCard.addView(
            labeledField(
                title = "Meta de lutas por ciclo",
                description = "Quantas lutas vencer antes de parar e coletar (0 = jogar até toda a equipe morrer).",
                input = fightTargetInput,
                titleColor = textPrimary,
                descColor = textSecondary
            )
        )

        team1Input = EditText(this).apply {
            setText(saved.team1Heroes)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
            setTextColor(textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            background = roundRect(bgInput, dp(8))
            setPadding(dp(14), dp(10), dp(14), dp(10))
        }
        matchCard.addView(
            labeledField(
                title = "Personagens da Equipe 1",
                description = "Nomes separados por vírgula para montar o time inicial.",
                input = team1Input,
                titleColor = textPrimary,
                descColor = textSecondary
            )
        )

        team2Input = EditText(this).apply {
            setText(saved.team2Heroes)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
            setTextColor(textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            background = roundRect(bgInput, dp(8))
            setPadding(dp(14), dp(10), dp(14), dp(10))
        }
        matchCard.addView(
            labeledField(
                title = "Personagens da Equipe 2 (Reserva)",
                description = "Nomes separados por vírgula para substituir quando a Equipe 1 morrer.",
                input = team2Input,
                titleColor = textPrimary,
                descColor = textSecondary
            )
        )
'@
    ).Replace(
@'
                val updated = ConfigStore.load(this@MainActivity).copy(
                    fightTarget = fightTargetInput.text.toString().toIntOrNull() ?: 0,
                    powerPct = powerPctInput.text.toString().toIntOrNull() ?: 55,
                    power1AfterSec = power1AfterInput.text.toString().toIntOrNull() ?: 0,
                    usePower1 = useP1Check.isChecked,
                    usePower2 = useP2Check.isChecked,
                    usePower3 = useP3Check.isChecked,
                    barGame = barGameCheck.isChecked
                ).validated()
                ConfigStore.save(this@MainActivity, updated)
                fightTargetInput.setText(updated.fightTarget.toString())
                powerPctInput.setText(updated.powerPct.toString())
                power1AfterInput.setText(updated.power1AfterSec.toString())
'@,
@'
                val updated = ConfigStore.load(this@MainActivity).copy(
                    fightTarget = fightTargetInput.text.toString().toIntOrNull() ?: 0,
                    team1Heroes = team1Input.text.toString(),
                    team2Heroes = team2Input.text.toString(),
                    powerPct = powerPctInput.text.toString().toIntOrNull() ?: 55,
                    power1AfterSec = power1AfterInput.text.toString().toIntOrNull() ?: 0,
                    usePower1 = useP1Check.isChecked,
                    usePower2 = useP2Check.isChecked,
                    usePower3 = useP3Check.isChecked,
                    barGame = barGameCheck.isChecked
                ).validated()
                ConfigStore.save(this@MainActivity, updated)
                fightTargetInput.setText(updated.fightTarget.toString())
                team1Input.setText(updated.team1Heroes)
                team2Input.setText(updated.team2Heroes)
                powerPctInput.setText(updated.powerPct.toString())
                power1AfterInput.setText(updated.power1AfterSec.toString())
'@
    )
    [System.IO.File]::WriteAllText($mainFile, $mainCode, [System.Text.UTF8Encoding]::new($false))
}

.\bot.ps1 start
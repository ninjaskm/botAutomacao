package com.matheus.bot

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import androidx.core.graphics.toColorInt
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.projection.MediaProjectionConfig
import android.media.projection.MediaProjectionManager
import androidx.core.net.toUri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import com.matheus.bot.screens.MissingPermissionStep
import com.matheus.bot.screens.SetupGuide

class MainActivity : ComponentActivity() {

    private data class SlotUiInputs(
        val subName: EditText,
        val mainName: EditText,
        val gears: List<EditText>
    )

    private lateinit var stepBadge: TextView
    private lateinit var statusLabel: TextView
    private lateinit var setupButton: Button
    private lateinit var fightTargetInput: EditText
    private lateinit var team1SlotInputs: List<SlotUiInputs>
    private lateinit var team2SlotInputs: List<SlotUiInputs>
    private lateinit var powerPctInput: EditText
    private lateinit var power1AfterInput: EditText
    private lateinit var useP1Check: CheckBox
    private lateinit var useP2Check: CheckBox
    private lateinit var useP3Check: CheckBox
    private lateinit var barGameCheck: CheckBox

    private val captureLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            val serviceIntent = Intent(this, FloatingOverlayService::class.java).apply {
                putExtra(FloatingOverlayService.EXTRA_RESULT_CODE, result.resultCode)
                putExtra(FloatingOverlayService.EXTRA_RESULT_DATA, result.data)
            }
            startForegroundService(serviceIntent)
            stepBadge.text = "ATIVO"
            statusLabel.text = "Painel flutuante iniciado! Abra o jogo para rodar."
        } else {
            statusLabel.text = "Permissao de captura de tela negada."
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val saved = ConfigStore.load(this)

        val bgPage = "#121318".toColorInt()
        val bgCard = "#1C1E26".toColorInt()
        val bgInput = "#262934".toColorInt()
        val textPrimary = "#F3F4F6".toColorInt()
        val textSecondary = "#9CA3AF".toColorInt()
        val accentBlue = "#3B82F6".toColorInt()
        val accentGreen = "#10B981".toColorInt()

        val scroll = ScrollView(this).apply {
            setBackgroundColor(bgPage)
            isFillViewport = true
            fitsSystemWindows = true
        }

        val outerContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(18), dp(20), dp(18), dp(28))
        }

        scroll.setOnApplyWindowInsetsListener { _, insets ->
            val sysBars = insets.getInsets(WindowInsets.Type.systemBars())
            outerContainer.setPadding(
                dp(18) + sysBars.left,
                dp(16) + sysBars.top,
                dp(18) + sysBars.right,
                dp(28) + sysBars.bottom
            )
            insets
        }

        val contentColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        val headerTitle = TextView(this).apply {
            text = "Bot Sobrevivente"
            setTextColor(textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
        }
        val headerSub = TextView(this).apply {
            text = "Configuracao de permissoes e regras de combate"
            setTextColor(textSecondary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            gravity = Gravity.CENTER
            setPadding(0, dp(4), 0, dp(16))
        }
        contentColumn.addView(headerTitle)
        contentColumn.addView(headerSub)

        val permCard = createCard(bgCard)
        stepBadge = TextView(this).apply {
            setTextColor("#93C5FD".toColorInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
        }
        statusLabel = TextView(this).apply {
            setTextColor(textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            gravity = Gravity.CENTER
            setPadding(0, dp(6), 0, dp(14))
        }
        setupButton = Button(this).apply {
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Typeface.DEFAULT_BOLD
            isAllCaps = false
            background = roundRect(accentBlue, dp(10))
            setPadding(dp(16), dp(14), dp(16), dp(14))
            setOnClickListener { handleSetupOrStart() }
        }
        permCard.addView(stepBadge)
        permCard.addView(statusLabel)
        permCard.addView(setupButton)
        contentColumn.addView(permCard)

        val matchCard = createCard(bgCard)
        matchCard.addView(sectionTitle("Controle de Partidas", textPrimary))

        fightTargetInput = createNumberInput(saved.fightTarget, bgInput, textPrimary)
        matchCard.addView(
            labeledField(
                title = "Meta de lutas por ciclo",
                description = "Quantas lutas vencer antes de parar e coletar (0 = jogar ate toda a equipe morrer).",
                input = fightTargetInput,
                titleColor = textPrimary,
                descColor = textSecondary
            )
        )

        val team1Saved = BotConfig.splitSpecs(saved.team1Heroes)
        val team2Saved = BotConfig.splitSpecs(saved.team2Heroes)
        val team1GearsSaved = BotConfig.splitGearSlots(saved.team1Gears)
        val team2GearsSaved = BotConfig.splitGearSlots(saved.team2Gears)

        matchCard.addView(sectionTitle("Equipe 1 (time inicial)", textPrimary))
        team1SlotInputs = List(3) { i ->
            createSlotFullInput(
                container = matchCard,
                slotNumber = i + 1,
                spec = team1Saved[i],
                gears = team1GearsSaved[i],
                helper = if (i == 0) {
                    "Subnome = linha de cima (ex: CONTENCAO). Deixe vazio se nao tiver variante. Abaixo, os 3 equipamentos."
                } else {
                    "Entra no slot ${i + 1} e seus 3 equipamentos."
                },
                bgInput = bgInput,
                textPrimary = textPrimary,
                textSecondary = textSecondary
            )
        }

        matchCard.addView(sectionTitle("Equipe 2 (reserva)", textPrimary))
        team2SlotInputs = List(3) { i ->
            createSlotFullInput(
                container = matchCard,
                slotNumber = i + 1,
                spec = team2Saved[i],
                gears = team2GearsSaved[i],
                helper = if (i == 0) {
                    "Substitui o slot ${i + 1} quando morrer e equipa os 3 itens abaixo."
                } else {
                    "Substitui o slot ${i + 1} quando morrer e seus 3 equipamentos."
                },
                bgInput = bgInput,
                textPrimary = textPrimary,
                textSecondary = textSecondary
            )
        }
        contentColumn.addView(matchCard)

        val combatCard = createCard(bgCard)
        combatCard.addView(sectionTitle("Poderes e Minigames", textPrimary))

        powerPctInput = createNumberInput(saved.powerPct, bgInput, textPrimary)
        combatCard.addView(
            labeledField(
                title = "Brilho minimo da barra de poder (1 a 100%)",
                description = "Nivel de brilho para detectar quando o especial esta pronto para uso (padrao: 55).",
                input = powerPctInput,
                titleColor = textPrimary,
                descColor = textSecondary
            )
        )

        power1AfterInput = createNumberInput(saved.power1AfterSec, bgInput, textPrimary)
        combatCard.addView(
            labeledField(
                title = "Atraso para liberar o Poder 1 (segundos)",
                description = "Tempo de espera no inicio da luta antes de usar o Especial 1 (0 = usar assim que carregar).",
                input = power1AfterInput,
                titleColor = textPrimary,
                descColor = textSecondary
            )
        )

        useP1Check = styledCheckBox("Usar Poder 1 (Especial 1)", saved.usePower1, textPrimary)
        useP2Check = styledCheckBox("Usar Poder 2 (Especial 2)", saved.usePower2, textPrimary)
        useP3Check = styledCheckBox("Usar Poder 3 (Super)", saved.usePower3, textPrimary)
        barGameCheck = styledCheckBox("Ativar minigame de barra (Toque Rapido)", saved.barGame, textPrimary)

        combatCard.addView(useP1Check)
        combatCard.addView(useP2Check)
        combatCard.addView(useP3Check)
        combatCard.addView(barGameCheck)
        contentColumn.addView(combatCard)

        val saveBtn = Button(this).apply {
            text = "Salvar Configuracoes"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Typeface.DEFAULT_BOLD
            isAllCaps = false
            background = roundRect(accentGreen, dp(10))
            setPadding(dp(16), dp(14), dp(16), dp(14))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(6) }
            setOnClickListener {
                val t1Specs = team1SlotInputs.map { SlotHeroSpec(it.subName.text.toString(), it.mainName.text.toString()) }
                val t2Specs = team2SlotInputs.map { SlotHeroSpec(it.subName.text.toString(), it.mainName.text.toString()) }
                val t1Gears = team1SlotInputs.map { slot -> slot.gears.map { it.text.toString() } }
                val t2Gears = team2SlotInputs.map { slot -> slot.gears.map { it.text.toString() } }

                val updated = ConfigStore.load(this@MainActivity).copy(
                    fightTarget = fightTargetInput.text.toString().toIntOrNull() ?: 0,
                    team1Heroes = BotConfig.encodeSpecs(t1Specs),
                    team2Heroes = BotConfig.encodeSpecs(t2Specs),
                    team1Gears = BotConfig.encodeGearSlots(t1Gears),
                    team2Gears = BotConfig.encodeGearSlots(t2Gears),
                    powerPct = powerPctInput.text.toString().toIntOrNull() ?: 55,
                    power1AfterSec = power1AfterInput.text.toString().toIntOrNull() ?: 0,
                    usePower1 = useP1Check.isChecked,
                    usePower2 = useP2Check.isChecked,
                    usePower3 = useP3Check.isChecked,
                    barGame = barGameCheck.isChecked
                ).validated()
                ConfigStore.save(this@MainActivity, updated)
                fightTargetInput.setText(updated.fightTarget.toString())
                BotConfig.splitSpecs(updated.team1Heroes).forEachIndexed { i, s ->
                    team1SlotInputs[i].subName.setText(s.subName)
                    team1SlotInputs[i].mainName.setText(s.mainName)
                }
                BotConfig.splitSpecs(updated.team2Heroes).forEachIndexed { i, s ->
                    team2SlotInputs[i].subName.setText(s.subName)
                    team2SlotInputs[i].mainName.setText(s.mainName)
                }
                BotConfig.splitGearSlots(updated.team1Gears).forEachIndexed { i, gList ->
                    gList.forEachIndexed { g, valText -> team1SlotInputs[i].gears[g].setText(valText) }
                }
                BotConfig.splitGearSlots(updated.team2Gears).forEachIndexed { i, gList ->
                    gList.forEachIndexed { g, valText -> team2SlotInputs[i].gears[g].setText(valText) }
                }
                powerPctInput.setText(updated.powerPct.toString())
                power1AfterInput.setText(updated.power1AfterSec.toString())
                Toast.makeText(this@MainActivity, "Configuracoes salvas!", Toast.LENGTH_SHORT).show()
            }
        }
        contentColumn.addView(saveBtn)

        outerContainer.addView(contentColumn)
        scroll.addView(outerContainer)
        setContentView(scroll)
    }

    private fun createSlotFullInput(
        container: LinearLayout,
        slotNumber: Int,
        spec: SlotHeroSpec,
        gears: List<String>,
        helper: String,
        bgInput: Int,
        textPrimary: Int,
        textSecondary: Int
    ): SlotUiInputs {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(4), 0, dp(14))
        }
        val titleTv = TextView(this).apply {
            text = "Personagem $slotNumber (slot $slotNumber)"
            setTextColor(textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Typeface.DEFAULT_BOLD
        }
        val descTv = TextView(this).apply {
            text = helper
            setTextColor(textSecondary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setPadding(0, dp(2), 0, dp(6))
        }
        val subInput = createTextInput(spec.subName, "Subnome / variante (ex: NOITE MAIS DENSA)", bgInput, textSecondary, textPrimary)
        val mainInput = createTextInput(spec.mainName, "Nome principal (ex: CACADOR DE MARTE)", bgInput, textSecondary, textPrimary).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(6) }
        }
        box.addView(titleTv)
        box.addView(descTv)
        box.addView(subInput)
        box.addView(mainInput)

        val gearInputs = List(3) { gIdx ->
            createTextInput(
                value = gears.getOrNull(gIdx).orEmpty(),
                hintText = "Equipamento ${gIdx + 1} (ex: BASTOES DE ESCRIMA)",
                bgColor = bgInput,
                hintColor = textSecondary,
                textColor = textPrimary
            ).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(5) }
                box.addView(this)
            }
        }

        container.addView(box)
        return SlotUiInputs(subName = subInput, mainName = mainInput, gears = gearInputs)
    }

    override fun onResume() {
        super.onResume()
        BotAccessibilityService.onConnectionChanged = {
            if (!isFinishing && !isDestroyed) {
                refreshPermissionUi()
            }
        }
        refreshPermissionUi()
    }

    override fun onPause() {
        BotAccessibilityService.onConnectionChanged = null
        super.onPause()
    }

    private fun nextStep(): MissingPermissionStep {
        return SetupGuide.nextMissingStep(
            canDrawOverlays = Settings.canDrawOverlays(this),
            isAccessibilityEnabled = BotAccessibilityService.instance != null,
            hasMediaProjection = false
        )
    }

    private fun refreshPermissionUi() {
        when (nextStep()) {
            MissingPermissionStep.OVERLAY -> {
                stepBadge.text = "ETAPA 1 DE 3"
                statusLabel.text = "Permita que o bot desenhe o painel flutuante por cima do jogo."
                setupButton.text = "1. Conceder Sobreposicao"
            }
            MissingPermissionStep.ACCESSIBILITY -> {
                stepBadge.text = "ETAPA 2 DE 3"
                statusLabel.text = "Ative a chave 'Usar Bot Sobrevivente' na tela que vai abrir."
                setupButton.text = "2. Ativar Acessibilidade"
            }
            MissingPermissionStep.SCREEN_CAPTURE,
            MissingPermissionStep.ALL_READY -> {
                stepBadge.text = "PRONTO PARA INICIAR"
                statusLabel.text = "Permissoes liberadas. Inicie a captura de tela cheia para abrir o painel."
                setupButton.text = "Iniciar Painel Flutuante"
            }
        }
    }

    private fun handleSetupOrStart() {
        when (nextStep()) {
            MissingPermissionStep.OVERLAY -> {
                val intent = Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    "package:$packageName".toUri()
                )
                startActivity(intent)
            }
            MissingPermissionStep.ACCESSIBILITY -> {
                openAccessibilityDirect()
            }
            MissingPermissionStep.SCREEN_CAPTURE,
            MissingPermissionStep.ALL_READY -> {
                val mgr = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                val captureIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    mgr.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay())
                } else {
                    mgr.createScreenCaptureIntent()
                }
                captureLauncher.launch(captureIntent)
            }
        }
    }

    private fun openAccessibilityDirect() {
        val componentName = ComponentName(this, BotAccessibilityService::class.java)
        val flattened = componentName.flattenToString()

        val fragmentArgs = Bundle().apply {
            putString("preference_key", flattened)
            putParcelable("component_name", componentName)
            putString("title", "Bot Sobrevivente")
            putBoolean("checked", BotAccessibilityService.instance != null)
        }

        val candidates = listOf(
            Intent("android.settings.ACCESSIBILITY_DETAILS_SETTINGS").apply {
                putExtra(Intent.EXTRA_COMPONENT_NAME, componentName)
            },
            Intent("android.settings.ACCESSIBILITY_DETAILS_SETTINGS").apply {
                setPackage("com.android.settings")
                putExtra(Intent.EXTRA_COMPONENT_NAME, componentName)
            },
            Intent().apply {
                component = ComponentName(
                    "com.android.settings",
                    "com.android.settings.Settings\$AccessibilityDetailsSettingsActivity"
                )
                putExtra(Intent.EXTRA_COMPONENT_NAME, componentName)
            },
            Intent().apply {
                component = ComponentName("com.android.settings", "com.android.settings.SubSettings")
                putExtra(
                    ":settings:show_fragment",
                    "com.android.settings.accessibility.ToggleAccessibilityServicePreferenceFragment"
                )
                putExtra(":settings:show_fragment_args", fragmentArgs)
                putExtra(":settings:fragment_args_key", flattened)
            },
            Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                putExtra(":settings:fragment_args_key", flattened)
                putExtra(":settings:show_fragment_args", Bundle().apply {
                    putString(":settings:fragment_args_key", flattened)
                })
            }
        )

        for (intent in candidates) {
            try {
                startActivity(intent)
                return
            } catch (_: Exception) {
            }
        }
    }

    private fun createCard(bgColor: Int): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundRect(bgColor, dp(14))
            setPadding(dp(16), dp(16), dp(16), dp(16))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(14) }
        }
    }

    private fun sectionTitle(text: String, color: Int): TextView {
        return TextView(this).apply {
            this.text = text
            setTextColor(color)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(0, 0, 0, dp(10))
        }
    }

    private fun labeledField(
        title: String,
        description: String,
        input: EditText,
        titleColor: Int,
        descColor: Int
    ): View {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(4), 0, dp(12))
        }
        val titleTv = TextView(this).apply {
            text = title
            setTextColor(titleColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Typeface.DEFAULT_BOLD
        }
        val descTv = TextView(this).apply {
            text = description
            setTextColor(descColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setPadding(0, dp(2), 0, dp(8))
        }
        box.addView(titleTv)
        box.addView(descTv)
        box.addView(input)
        return box
    }

    private fun createNumberInput(value: Int, bgColor: Int, textColor: Int): EditText {
        return EditText(this).apply {
            setText(value.toString())
            inputType = InputType.TYPE_CLASS_NUMBER
            setTextColor(textColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            background = roundRect(bgColor, dp(8))
            setPadding(dp(14), dp(10), dp(14), dp(10))
        }
    }

    private fun createTextInput(
        value: String,
        hintText: String,
        bgColor: Int,
        hintColor: Int,
        textColor: Int
    ): EditText {
        return EditText(this).apply {
            setText(value)
            hint = hintText
            setHintTextColor(hintColor)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
            setTextColor(textColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            background = roundRect(bgColor, dp(8))
            setPadding(dp(14), dp(10), dp(14), dp(10))
        }
    }

    private fun styledCheckBox(label: String, checked: Boolean, textColor: Int): CheckBox {
        return CheckBox(this).apply {
            text = label
            isChecked = checked
            setTextColor(textColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setPadding(dp(6), dp(8), 0, dp(8))
        }
    }

    private fun roundRect(color: Int, radiusPx: Int): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusPx.toFloat()
            setColor(color)
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
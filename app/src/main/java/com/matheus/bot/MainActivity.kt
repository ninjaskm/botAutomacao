package com.matheus.bot

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.projection.MediaProjectionConfig
import android.media.projection.MediaProjectionManager
import android.net.Uri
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

    private lateinit var stepBadge: TextView
    private lateinit var statusLabel: TextView
    private lateinit var setupButton: Button
    private lateinit var fightTargetInput: EditText
    private lateinit var team1Inputs: List<EditText>
    private lateinit var team2Inputs: List<EditText>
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
            statusLabel.text = "Permissão de captura de tela negada."
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val saved = ConfigStore.load(this)

        val bgPage = Color.parseColor("#121318")
        val bgCard = Color.parseColor("#1C1E26")
        val bgInput = Color.parseColor("#262934")
        val textPrimary = Color.parseColor("#F3F4F6")
        val textSecondary = Color.parseColor("#9CA3AF")
        val accentBlue = Color.parseColor("#3B82F6")
        val accentGreen = Color.parseColor("#10B981")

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
            text = "Configuração de permissões e regras de combate"
            setTextColor(textSecondary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            gravity = Gravity.CENTER
            setPadding(0, dp(4), 0, dp(16))
        }
        contentColumn.addView(headerTitle)
        contentColumn.addView(headerSub)

        val permCard = createCard(bgCard)
        stepBadge = TextView(this).apply {
            setTextColor(Color.parseColor("#93C5FD"))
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
                description = "Quantas lutas vencer antes de parar e coletar (0 = jogar até toda a equipe morrer).",
                input = fightTargetInput,
                titleColor = textPrimary,
                descColor = textSecondary
            )
        )

        val team1Saved = BotConfig.splitSlots(saved.team1Heroes)
        val team2Saved = BotConfig.splitSlots(saved.team2Heroes)

        matchCard.addView(sectionTitle("Equipe 1 (time inicial)", textPrimary))
        team1Inputs = List(3) { i ->
            createTextInput(team1Saved[i], bgInput, textPrimary).also { input ->
                matchCard.addView(
                    labeledField(
                        title = "Personagem ${i + 1} (slot ${i + 1})",
                        description = if (i == 0) {
                            "Entra no slot ${i + 1}. Ex.: BATMAN NINJA, CACADOR DE MARTE, =BATMAN (sem variante). Vazio = não preencher."
                        } else {
                            "Entra no slot ${i + 1}."
                        },
                        input = input,
                        titleColor = textPrimary,
                        descColor = textSecondary
                    )
                )
            }
        }

        matchCard.addView(sectionTitle("Equipe 2 (reserva)", textPrimary))
        team2Inputs = List(3) { i ->
            createTextInput(team2Saved[i], bgInput, textPrimary).also { input ->
                matchCard.addView(
                    labeledField(
                        title = "Personagem ${i + 1} (slot ${i + 1})",
                        description = if (i == 0) {
                            "Substitui o slot ${i + 1} quando o personagem morrer. Só slots mortos são trocados; vivos ficam."
                        } else {
                            "Substitui o slot ${i + 1} quando morrer."
                        },
                        input = input,
                        titleColor = textPrimary,
                        descColor = textSecondary
                    )
                )
            }
        }
        contentColumn.addView(matchCard)

        val combatCard = createCard(bgCard)
        combatCard.addView(sectionTitle("Poderes e Minigames", textPrimary))

        powerPctInput = createNumberInput(saved.powerPct, bgInput, textPrimary)
        combatCard.addView(
            labeledField(
                title = "Brilho mínimo da barra de poder (1 a 100%)",
                description = "Nível de brilho para detectar quando o especial está pronto para uso (padrão: 55).",
                input = powerPctInput,
                titleColor = textPrimary,
                descColor = textSecondary
            )
        )

        power1AfterInput = createNumberInput(saved.power1AfterSec, bgInput, textPrimary)
        combatCard.addView(
            labeledField(
                title = "Atraso para liberar o Poder 1 (segundos)",
                description = "Tempo de espera no início da luta antes de usar o Especial 1 (0 = usar assim que carregar).",
                input = power1AfterInput,
                titleColor = textPrimary,
                descColor = textSecondary
            )
        )

        useP1Check = styledCheckBox("Usar Poder 1 (Especial 1)", saved.usePower1, textPrimary)
        useP2Check = styledCheckBox("Usar Poder 2 (Especial 2)", saved.usePower2, textPrimary)
        useP3Check = styledCheckBox("Usar Poder 3 (Super)", saved.usePower3, textPrimary)
        barGameCheck = styledCheckBox("Ativar minigame de barra (Toque Rápido)", saved.barGame, textPrimary)

        combatCard.addView(useP1Check)
        combatCard.addView(useP2Check)
        combatCard.addView(useP3Check)
        combatCard.addView(barGameCheck)
        contentColumn.addView(combatCard)

        val saveBtn = Button(this).apply {
            text = "Salvar Configurações"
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
                val updated = ConfigStore.load(this@MainActivity).copy(
                    fightTarget = fightTargetInput.text.toString().toIntOrNull() ?: 0,
                    team1Heroes = team1Inputs.joinToString("|") { it.text.toString().replace("|", " ").trim() },
                    team2Heroes = team2Inputs.joinToString("|") { it.text.toString().replace("|", " ").trim() },
                    powerPct = powerPctInput.text.toString().toIntOrNull() ?: 55,
                    power1AfterSec = power1AfterInput.text.toString().toIntOrNull() ?: 0,
                    usePower1 = useP1Check.isChecked,
                    usePower2 = useP2Check.isChecked,
                    usePower3 = useP3Check.isChecked,
                    barGame = barGameCheck.isChecked
                ).validated()
                ConfigStore.save(this@MainActivity, updated)
                fightTargetInput.setText(updated.fightTarget.toString())
                BotConfig.splitSlots(updated.team1Heroes).forEachIndexed { i, s -> team1Inputs[i].setText(s) }
                BotConfig.splitSlots(updated.team2Heroes).forEachIndexed { i, s -> team2Inputs[i].setText(s) }
                powerPctInput.setText(updated.powerPct.toString())
                power1AfterInput.setText(updated.power1AfterSec.toString())
                Toast.makeText(this@MainActivity, "Configurações salvas!", Toast.LENGTH_SHORT).show()
            }
        }
        contentColumn.addView(saveBtn)

        outerContainer.addView(contentColumn)
        scroll.addView(outerContainer)
        setContentView(scroll)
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
                setupButton.text = "1. Conceder Sobreposição"
            }
            MissingPermissionStep.ACCESSIBILITY -> {
                stepBadge.text = "ETAPA 2 DE 3"
                statusLabel.text = "Ative a chave 'Usar Bot Sobrevivente' na tela que vai abrir."
                setupButton.text = "2. Ativar Acessibilidade"
            }
            MissingPermissionStep.SCREEN_CAPTURE,
            MissingPermissionStep.ALL_READY -> {
                stepBadge.text = "PRONTO PARA INICIAR"
                statusLabel.text = "Permissões liberadas. Inicie a captura de tela cheia para abrir o painel."
                setupButton.text = "Iniciar Painel Flutuante"
            }
        }
    }

    private fun handleSetupOrStart() {
        when (nextStep()) {
            MissingPermissionStep.OVERLAY -> {
                val intent = Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:$packageName")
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
            // 1. Intent padrão do Android 12+ para detalhes do serviço
            Intent("android.settings.ACCESSIBILITY_DETAILS_SETTINGS").apply {
                putExtra(Intent.EXTRA_COMPONENT_NAME, componentName)
            },
            // 2. Mesma action forçando o pacote Settings do sistema
            Intent("android.settings.ACCESSIBILITY_DETAILS_SETTINGS").apply {
                setPackage("com.android.settings")
                putExtra(Intent.EXTRA_COMPONENT_NAME, componentName)
            },
            // 3. Activity direta de detalhes do serviço (AOSP / HyperOS)
            Intent().apply {
                component = ComponentName(
                    "com.android.settings",
                    "com.android.settings.Settings\$AccessibilityDetailsSettingsActivity"
                )
                putExtra(Intent.EXTRA_COMPONENT_NAME, componentName)
            },
            // 4. Fragmento direto da chave "Usar Bot Sobrevivente"
            Intent().apply {
                component = ComponentName("com.android.settings", "com.android.settings.SubSettings")
                putExtra(
                    ":settings:show_fragment",
                    "com.android.settings.accessibility.ToggleAccessibilityServicePreferenceFragment"
                )
                putExtra(":settings:show_fragment_args", fragmentArgs)
                putExtra(":settings:fragment_args_key", flattened)
            },
            // 5. Fallback: menu geral de Acessibilidade com destaque no serviço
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
                // Tenta o próximo alvo suportado pela ROM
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

    private fun createTextInput(value: String, bgColor: Int, textColor: Int): EditText {
        return EditText(this).apply {
            setText(value)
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

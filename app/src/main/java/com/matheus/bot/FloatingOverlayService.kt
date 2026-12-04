
package com.matheus.bot

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import androidx.core.graphics.createBitmap
import android.graphics.Color
import androidx.core.graphics.toColorInt
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.text.TextUtils
import android.util.TypedValue
import java.util.Locale
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import kotlinx.coroutines.*
import kotlin.time.Duration.Companion.milliseconds

class FloatingOverlayService : Service() {

    companion object {
        const val CHANNEL_ID = "bot_overlay_channel"
        const val EXTRA_RESULT_CODE = "result_code"
        const val EXTRA_RESULT_DATA = "result_data"
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val brain = Brain()
    private val analyzer = ScreenCaptureAnalyzer()

    private var windowManager: WindowManager? = null
    private var overlayView: LinearLayout? = null
    private var statusText: TextView? = null
    private var lastSpecialText: TextView? = null
    private var playPauseBtn: TextView? = null

    @Volatile
    private var lastSpecialTriggeredAtMs: Long = 0L

    private var debugOverlayView: LinearLayout? = null
    private var debugBodyView: LinearLayout? = null
    private var debugHeaderLabel: TextView? = null
    private var debugScreenText: TextView? = null
    private var debugActionText: TextView? = null
    private var debugOcrText: TextView? = null
    private var debugSensorsText: TextView? = null
    private var isDebugExpanded: Boolean = true

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var captureWidth: Int = 0
    private var captureHeight: Int = 0

    @Volatile
    private var isPaused: Boolean = true

    @Volatile
    private var pendingSnapshot: ScreenSnapshot? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        setupOverlayWindow()
        setupDebugCornerTab()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(
            101,
            buildNotification(),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
        )

        val code = intent?.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
            ?: Activity.RESULT_CANCELED
        val data: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent?.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent?.getParcelableExtra(EXTRA_RESULT_DATA)
        }

        if (code == Activity.RESULT_OK && data != null && mediaProjection == null) {
            val mgr = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            val projection = mgr.getMediaProjection(code, data)
            projection.registerCallback(
                object : MediaProjection.Callback() {
                    override fun onStop() {
                        stopSelf()
                    }
                },
                Handler(Looper.getMainLooper())
            )
            mediaProjection = projection
            setupVirtualDisplay()
            startBotLoop()
        } else if (mediaProjection == null) {
            stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun setupOverlayWindow() {
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager

        val bg = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(6).toFloat()
            setColor(Color.argb(200, 18, 20, 26))
            setStroke(dp(1), Color.argb(90, 255, 255, 255))
        }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = bg
            setPadding(dp(6), dp(4), dp(6), dp(4))
        }

        val info = TextView(this).apply {
            text = "Pronto | Play"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 7.2f)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            maxWidth = dp(143)
            setPadding(0, 0, 0, dp(1))
        }
        statusText = info

        val specialTimer = TextView(this).apply {
            text = "Ult. esp: -"
            setTextColor("#93C5FD".toColorInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 6.6f)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            maxWidth = dp(143)
            setPadding(0, 0, 0, dp(3))
        }
        lastSpecialText = specialTimer

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val toggleBtn = createMiniPill("Play", "#2563EB".toColorInt()).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = dp(4) }
            setOnClickListener {
                if (isPaused) {
                    if (brain.state.isCycleFinished || brain.state.idleMarkAtMs == 0L) {
                        brain.resetForNewCycle(System.currentTimeMillis())
                        lastSpecialTriggeredAtMs = 0L
                        lastSpecialText?.text = "Ult. esp: -"
                    }
                    isPaused = false
                    text = "Pausa"
                    background = pillBg("#D97706".toColorInt())
                    info.text = "Lendo tela..."
                } else {
                    isPaused = true
                    text = "Play"
                    background = pillBg("#2563EB".toColorInt())
                    info.text = "Pausado (${brain.state.fightsStarted})"
                    updateDebugHud(
                        screen = "Pausado (${brain.state.fightsStarted})",
                        action = "Aguardando Play",
                        ocr = "-",
                        sensors = "-"
                    )
                }
            }
        }
        playPauseBtn = toggleBtn

        val exitBtn = createMiniPill("Sair", "#374151".toColorInt()).apply {
            setOnClickListener { stopSelf() }
        }

        row.addView(toggleBtn)
        row.addView(exitBtn)
        container.addView(info)
        container.addView(specialTimer)
        container.addView(row)
        overlayView = container

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(6)
            y = dp(6)
            layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        windowManager?.addView(container, params)
    }

    private fun createMiniPill(label: String, bgColor: Int): TextView {
        return TextView(this).apply {
            text = label
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 7.2f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            background = pillBg(bgColor)
            setPadding(dp(8), dp(2), dp(8), dp(2))
            isClickable = true
        }
    }

    private fun pillBg(color: Int): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(4).toFloat()
            setColor(color)
        }
    }

    private fun setupDebugCornerTab() {
        val bgShape = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(Color.argb(205, 12, 14, 20))
            setStroke(dp(1), Color.argb(140, 59, 130, 246))
            cornerRadius = dp(6).toFloat()
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = bgShape
            setPadding(dp(6), dp(3), dp(6), dp(4))
            isClickable = true
        }

        val header = TextView(this).apply {
            text = "BOT ▼"
            setTextColor("#93C5FD".toColorInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 7.2f)
            typeface = Typeface.MONOSPACE
            setTypeface(typeface, Typeface.BOLD)
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            minHeight = dp(18)
            setPadding(dp(2), 0, dp(2), 0)
        }
        debugHeaderLabel = header

        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(2), 0, 0)
        }
        debugBodyView = body

        debugScreenText = createDebugLine("Tela: Aguardando", "#F9FAFB")
        debugActionText = createDebugLine("Acao: Parado", "#34D399")
        debugOcrText = createDebugLine("OCR: -", "#D1D5DB")
        debugSensorsText = createDebugLine("HUD: -", "#FBBF24")

        body.addView(debugScreenText)
        body.addView(debugActionText)
        body.addView(debugOcrText)
        body.addView(debugSensorsText)

        root.addView(header)
        root.addView(body)
        debugOverlayView = root

        val expandedWidth = dp(196)
        val debugParams = WindowManager.LayoutParams(
            expandedWidth,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = dp(6)
            y = dp(6)
            layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }

        val toggleDebugTab = {
            isDebugExpanded = !isDebugExpanded
            body.visibility = if (isDebugExpanded) View.VISIBLE else View.GONE
            header.text = if (isDebugExpanded) "BOT ▼" else "◀ BOT"
            debugParams.width = if (isDebugExpanded) expandedWidth else WindowManager.LayoutParams.WRAP_CONTENT
            runCatching { windowManager?.updateViewLayout(root, debugParams) }
        }

        root.setOnClickListener { toggleDebugTab() }
        header.setOnClickListener { toggleDebugTab() }
        body.setOnClickListener { toggleDebugTab() }

        windowManager?.addView(root, debugParams)
    }

    private fun createDebugLine(initial: String, hexColor: String): TextView {
        return TextView(this).apply {
            text = initial
            setTextColor(hexColor.toColorInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 6.4f)
            typeface = Typeface.MONOSPACE
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
    }

    private fun setupVirtualDisplay() {
        val bounds = windowManager?.currentWindowMetrics?.bounds ?: return
        val w = bounds.width().coerceAtLeast(360)
        val h = bounds.height().coerceAtLeast(360)
        if (w == captureWidth && h == captureHeight && virtualDisplay != null && imageReader != null) return

        val dpi = resources.displayMetrics.densityDpi
        val oldReader = imageReader
        val newReader = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 2)

        val existingDisplay = virtualDisplay
        if (existingDisplay != null) {
            existingDisplay.setSurface(newReader.surface)
            existingDisplay.resize(w, h, dpi)
        } else {
            virtualDisplay = mediaProjection?.createVirtualDisplay(
                "BotScreenCapture",
                w, h, dpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                newReader.surface,
                null,
                null
            )
        }

        imageReader = newReader
        captureWidth = w
        captureHeight = h
        oldReader?.close()
    }

    private fun startBotLoop() {
        scope.launch {
            while (isActive) {
                try {
                    if (isPaused) {
                        delay(250.milliseconds)
                        continue
                    }

                    val bounds = windowManager?.currentWindowMetrics?.bounds
                    if (bounds != null && (bounds.width() != captureWidth || bounds.height() != captureHeight)) {
                        withContext(Dispatchers.Main) { setupVirtualDisplay() }
                        delay(250.milliseconds)
                        continue
                    }

                    val driver = BotAccessibilityService.instance
                    if (driver == null) {
                        updateHud("Sem acessibilidade")
                        updateDebugHud(
                            screen = "Sem Acessibilidade",
                            action = "Ative o servico",
                            ocr = "-",
                            sensors = "-"
                        )
                        delay(600.milliseconds)
                        continue
                    }

                    if (!driver.isTargetGameForeground()) {
                        updateHud("Abra o jogo...")
                        updateDebugHud(
                            screen = "Fora do jogo",
                            action = "Aguardando jogo",
                            ocr = "-",
                            sensors = "-"
                        )
                        delay(500.milliseconds)
                        continue
                    }

                    val config = ConfigStore.load(this@FloatingOverlayService)
                    val queued = pendingSnapshot
                    val snapshot = if (queued != null) {
                        pendingSnapshot = null
                        queued
                    } else {
                        val bitmap = acquireLatestBitmap()
                        if (bitmap == null) {
                            delay(35.milliseconds)
                            continue
                        }
                        val now = System.currentTimeMillis()
                        try {
                            analyzer.analyze(bitmap, now)
                        } finally {
                            if (!bitmap.isRecycled) bitmap.recycle()
                        }
                    }

                    val action = brain.step(snapshot, config)
                    if (brain.state.combatStartedAtMs == 0L && lastSpecialTriggeredAtMs != 0L) {
                        lastSpecialTriggeredAtMs = 0L
                    }
                    val screenInfo = "L:${brain.state.fightsStarted} | ${brain.state.statusMessage}"
                    val actionInfo = describeAction(action)
                    val ocrWords = snapshot.words
                        .map { it.rawText.trim() }
                        .filter { it.isNotEmpty() }
                        .take(6)
                        .joinToString("|")
                        .ifEmpty { "(vazio)" }

                    val p = snapshot.powerBrightness
                    val p1 = ((p.getOrNull(0) ?: 0f) * 100).toInt()
                    val p2 = ((p.getOrNull(1) ?: 0f) * 100).toInt()
                    val ult = ((p.getOrNull(2) ?: 0f) * 100).toInt()
                    val mg = if (snapshot.miniGame.kind != MiniGameKind.NONE) " MG:${snapshot.miniGame.kind}" else ""
                    val sensorsInfo = "Ult:$ult | P2:$p2 | P1:$p1$mg"

                    updateHud(screenInfo)
                    updateDebugHud(screenInfo, actionInfo, ocrWords, sensorsInfo)

                    executeAction(action, driver, config)
                } catch (ce: CancellationException) {
                    throw ce
                } catch (t: Throwable) {
                    val errMsg = "${t.javaClass.simpleName}: ${t.message ?: "erro"}"
                    updateHud("Erro: $errMsg")
                    updateDebugHud(
                        screen = "Erro interno",
                        action = errMsg,
                        ocr = "-",
                        sensors = "-"
                    )
                    delay(800.milliseconds)
                }
            }
        }
    }

    private fun describeAction(action: ScreenAction): String {
        return when (action) {
            is ScreenAction.Tap -> "Tap ${action.point.toString().removePrefix("NormPoint")}"
            is ScreenAction.Swipe -> "Swipe ${action.start.toString().removePrefix("NormPoint")}->${action.end.toString().removePrefix("NormPoint")}"
            is ScreenAction.TriggerPower -> "Poder ${action.point.toString().removePrefix("NormPoint")}"
            is ScreenAction.RunMiniGame -> "Minigame ${action.hint.kind}"
            is ScreenAction.RunComboCycle -> "Combo (${action.plan.swipesInCycle}x)"
            is ScreenAction.Wait -> "Aguardar ${action.delayMs}ms"
            is ScreenAction.Stop -> "Parar: ${action.uiMessage}"
        }
    }

    private suspend fun captureSnapshot(): ScreenSnapshot? {
        val bitmap = acquireLatestBitmap() ?: return null
        val now = System.currentTimeMillis()
        return try {
            analyzer.analyze(bitmap, now)
        } finally {
            if (!bitmap.isRecycled) bitmap.recycle()
        }
    }

    private suspend fun executeAction(action: ScreenAction, driver: GestureDriver, config: BotConfig) {
        when (action) {
            is ScreenAction.Tap -> {
                driver.tap(action.point)
                delay(action.postDelayMs.milliseconds)
            }
            is ScreenAction.Swipe -> {
                if (action.isCardDrag) {
                    driver.dragCard(action.start, action.end, holdMs = 220L, moveMs = action.durationMs)
                } else {
                    driver.swipe(action.start, action.end, action.durationMs)
                }
                delay(action.postDelayMs.milliseconds)
            }
            is ScreenAction.TriggerPower -> {
                driver.tap(action.point)
                // Destrava a carga do poder disparado: sem isso a trava
                // ficava em 100 e o proximo pre-combo disparava o P1 de
                // novo com a leitura velha (relatorio 5: taps das
                // 23:06:25 e 23:06:31, ambos com LATCH=[100,0,0]). So
                // limpa a trava desse poder; o relogio dos 30 s so
                // muda quando o poder e o P2. Mesma ordem do pos-combo.
                brain.notifyPowerTriggered(action.powerIndex, System.currentTimeMillis())
                // Tap executado: o proximo passo de combate confere se
                // a barra drenou (TAP_SEM_DRENO se continuar 100).
                brain.markPowerTapped(action.powerIndex)
                if (waitAndProbeMiniGame()) {
                    lastSpecialTriggeredAtMs = System.currentTimeMillis()
                }
            }
            is ScreenAction.RunMiniGame -> {
                MiniGameExecutor.execute(action.hint, action.timeLimitMs, driver) { acquireLatestBitmap() }
                delay(60.milliseconds)
                captureSnapshot()?.let { pendingSnapshot = it }
            }
            is ScreenAction.RunComboCycle -> {
                val plan = action.plan
                var step = 0

                // O combo nao pode ser interrompido por nada: os 8 golpes
                // sempre acontecem. O especial so e tentado no intervalo
                // (pos-combo e no decide). Antes a sonda do meio do combo
                // parava o ciclo num frame ruim e o combo 2 nao saia.
                while (step < plan.swipesInCycle) {
                    if (isPaused) return
                    val stepStart = System.currentTimeMillis()
                    val (p1, p2) = ComboPlan.nextSwipeGeometry()
                    driver.swipe(p1, p2, plan.swipeDurationMs)

                    val spent = System.currentTimeMillis() - stepStart
                    val waitNext = (plan.intervalBetweenStartsMs - spent).coerceAtLeast(0L)
                    if (waitNext > 0L) {
                        delay(waitNext.milliseconds)
                    }
                    step++
                }

                delay(PowerPolicy.POST_COMBO_POWER_DELAY_MS.milliseconds)
                if (isPaused) return

                // Pos-combo: o especial tem que sair assim que o combo acaba.
                // Nao pode morrer por um frame ruim (flash, HUD piscando):
                // se o primeiro print nao serve, espera 300 ms e tenta de
                // novo uma vez antes de desistir da tentativa.
                var postComboSnap = captureSnapshot()
                if (postComboSnap == null ||
                    !postComboSnap.isCombatHudDetected ||
                    postComboSnap.detectedMiniGame != MiniGameKind.NONE
                ) {
                    delay(300L.milliseconds)
                    if (isPaused) return
                    postComboSnap = captureSnapshot()
                }
                if (postComboSnap != null) {
                    if (!postComboSnap.isCombatHudDetected || postComboSnap.detectedMiniGame != MiniGameKind.NONE) {
                        val motivo = if (postComboSnap.detectedMiniGame != MiniGameKind.NONE) PowerDecisionReason.EM_MINIGAME else PowerDecisionReason.SEM_HUD
                        BotTraceLogger.logPowerCheck(postComboSnap.isCombatHudDetected, postComboSnap.powerBrightness, brain.state.latchedPower, null, null, motivo = motivo)
                        pendingSnapshot = postComboSnap
                        return
                    }
                    // Uma so decisao de poder: a mesma funcao do pre-combo,
                    // com o mesmo snapshot que decide. A trava e a guarda
                    // vivem dentro dela. A trava registrada no log e a de
                    // antes do disparo (o disparo limpa a trava do poder).
                    val latchedAntes = brain.state.latchedPower
                    val decision = decidePoder(postComboSnap, brain.state, config)
                    var miniGameApos: Boolean? = null
                    val index = decision.powerIndex
                    val point = decision.point
                    if (index != null && point != null) {
                        val screenInfo = "L:${brain.state.fightsStarted} | ${brain.state.statusMessage}"
                        debugActionText?.post {
                            debugActionText?.text = "Acao: Poder $index (pos-combo)"
                        }
                        driver.tap(point)
                        brain.notifyPowerTriggered(index, System.currentTimeMillis())
                        // Tap executado: o proximo passo de combate
                        // confere se a barra drenou (TAP_SEM_DRENO se
                        // continuar 100).
                        brain.markPowerTapped(index)
                        miniGameApos = waitAndProbeMiniGame()
                        if (miniGameApos) {
                            lastSpecialTriggeredAtMs = System.currentTimeMillis()
                            updateHud(screenInfo)
                        }
                    }
                    // A linha sai depois do tap e da sonda, para carregar
                    // o motivo e o resultado da sonda de minigame.
                    BotTraceLogger.logPowerCheck(true, postComboSnap.powerBrightness, latchedAntes, index, decision.guardAllowed, motivo = decision.reason, miniGameApos = miniGameApos)
                    if (index != null) return
                } else {
                    BotTraceLogger.logPowerCheck(false, null, brain.state.latchedPower, null, null, motivo = PowerDecisionReason.SEM_HUD)
                }

                // Pausa de verdade: 250 ms contados depois do combo e da
                // tentativa de especial, nao o que sobrou do ciclo. Antes
                // a sonda e a tentativa pos-combo comiam o tempo e a pausa
                // zerava (por isso nao aparecia na aba).
                val pauseMs = (plan.cycleTotalMs - plan.totalActiveSpanMs).coerceAtLeast(0L)
                if (pauseMs > 0L) {
                    debugActionText?.post {
                        debugActionText?.text = "Acao: Pausa (${pauseMs}ms)"
                    }
                    var restRemaining = pauseMs
                    while (restRemaining > 0L) {
                        if (isPaused) return
                        val chunk = restRemaining.coerceAtMost(25L)
                        delay(chunk.milliseconds)
                        restRemaining -= chunk
                    }
                }
            }
            is ScreenAction.Wait -> {
                delay(action.delayMs.milliseconds)
            }
            is ScreenAction.Stop -> {
                isPaused = true
                withContext(Dispatchers.Main) {
                    playPauseBtn?.text = "Play"
                    playPauseBtn?.background = pillBg("#2563EB".toColorInt())
                    statusText?.text = action.uiMessage
                    debugActionText?.text = "Acao: ${action.uiMessage}"
                }
            }
        }
    }

    private fun acquireLatestBitmap(): Bitmap? {
        val image = runCatching { imageReader?.acquireLatestImage() }.getOrNull() ?: return null
        return try {
            val plane = image.planes.firstOrNull() ?: return null
            val buffer = plane.buffer
            val pixelStride = plane.pixelStride
            val rowStride = plane.rowStride
            if (pixelStride <= 0 || image.width <= 0 || image.height <= 0) return null
            val rowPadding = (rowStride - pixelStride * image.width).coerceAtLeast(0)
            val bmp = createBitmap(
                image.width + rowPadding / pixelStride,
                image.height,
                Bitmap.Config.ARGB_8888
            )
            bmp.copyPixelsFromBuffer(buffer)
            if (bmp.width == image.width && bmp.height == image.height) {
                bmp
            } else {
                val cropped = Bitmap.createBitmap(bmp, 0, 0, image.width, image.height)
                bmp.recycle()
                cropped
            }
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { image.close() }
        }
    }

    private fun updateHud(text: String) {
        // O rotulo mostra o tempo desde o ultimo especial, sem reset
        // por limite: o atraso do P1 nao mora mais aqui, ele decide
        // quando o P1 dispara (PowerPolicy). O rotulo zera no inicio
        // de um ciclo novo e quando o combate ainda nao comecou.
        val lastAt = lastSpecialTriggeredAtMs
        val timerLabel = if (lastAt > 0L) {
            val elapsedSec = ((System.currentTimeMillis() - lastAt).coerceAtLeast(0L)) / 1000.0
            String.format(Locale.US, "Ult. esp: %.1fs", elapsedSec)
        } else {
            "Ult. esp: -"
        }
        overlayView?.post {
            statusText?.text = text
            lastSpecialText?.text = timerLabel
        }
    }

    private fun updateDebugHud(screen: String, action: String, ocr: String, sensors: String) {
        debugOverlayView?.post {
            debugScreenText?.text = "Tela: $screen"
            debugActionText?.text = "Acao: $action"
            debugOcrText?.text = "OCR: $ocr"
            debugSensorsText?.text = "HUD: $sensors"
        }
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Bot Sobrevivente",
            NotificationManager.IMPORTANCE_LOW
        )
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        return Notification.Builder(this, CHANNEL_ID)
            .setContentTitle("Bot Sobrevivente Ativo")
            .setContentText("Controle flutuante em execucao")
            .setSmallIcon(android.R.drawable.ic_media_play)
            .build()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    override fun onDestroy() {
        scope.cancel()
        virtualDisplay?.release()
        imageReader?.close()
        mediaProjection?.stop()
        overlayView?.let { runCatching { windowManager?.removeView(it) } }
        debugOverlayView?.let { runCatching { windowManager?.removeView(it) } }
        super.onDestroy()
    }

    private suspend fun waitAndProbeMiniGame(): Boolean {
        var consecutiveHits = 0
        repeat(18) { idx ->
            if (isPaused) return false
            if (idx > 0) {
                delay(PowerPolicy.MINIGAME_POLL_INTERVAL_MS.milliseconds)
            } else {
                delay(15.milliseconds)
            }
            val probe = captureSnapshot()
            if (probe != null && (!probe.isCombatHudDetected || probe.detectedMiniGame != MiniGameKind.NONE)) {
                consecutiveHits++
                if (consecutiveHits >= 2) {
                    pendingSnapshot = probe
                    return true
                }
            } else {
                consecutiveHits = 0
            }
        }
        return false
    }
}


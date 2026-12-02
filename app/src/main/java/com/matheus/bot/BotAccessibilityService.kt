package com.matheus.bot

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.os.Handler
import android.os.Looper
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

@SuppressLint("AccessibilityPolicy")
class BotAccessibilityService : AccessibilityService(), GestureDriver {

    companion object {
        @Volatile
        var instance: BotAccessibilityService? = null
            private set

        @Volatile
        var onConnectionChanged: (() -> Unit)? = null

        const val TARGET_GAME_PACKAGE = "com.wb.goog.injustice"
    }

    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var currentForegroundPkg: String = ""

    @Volatile
    override var lastGestureAtMs: Long = 0L
        private set

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        mainHandler.post { onConnectionChanged?.invoke() }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val pkg = event?.packageName?.toString() ?: return
        if (pkg.isNotBlank() && pkg != "com.android.systemui" && pkg != packageName) {
            currentForegroundPkg = pkg
        }
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        if (instance === this) {
            instance = null
            mainHandler.post { onConnectionChanged?.invoke() }
        }
        super.onDestroy()
    }

    override fun isTargetGameForeground(): Boolean {
        val activePkg = runCatching { rootInActiveWindow?.packageName?.toString() }.getOrNull()
        if (!activePkg.isNullOrBlank() && activePkg != "com.android.systemui") {
            currentForegroundPkg = activePkg
        }
        return activePkg == TARGET_GAME_PACKAGE ||
            (activePkg.isNullOrBlank() && currentForegroundPkg == TARGET_GAME_PACKAGE)
    }

    private fun screenDimensions(): Pair<Int, Int> {
        val wm = getSystemService(WINDOW_SERVICE) as WindowManager
        val bounds = wm.currentWindowMetrics.bounds
        return bounds.width() to bounds.height()
    }

    override suspend fun tap(point: NormPoint): Boolean {
        val (w, h) = screenDimensions()
        val px = (point.x.coerceIn(0.01f, 0.99f) * w)
        val py = (point.y.coerceIn(0.01f, 0.99f) * h)
        val path = Path().apply { moveTo(px, py) }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 20L)
        return dispatchSingleGesture(stroke)
    }

    override suspend fun swipe(start: NormPoint, end: NormPoint, durationMs: Long): Boolean {
        val (w, h) = screenDimensions()
        val x1 = (start.x.coerceIn(0.01f, 0.99f) * w)
        val y1 = (start.y.coerceIn(0.01f, 0.99f) * h)
        val x2 = (end.x.coerceIn(0.01f, 0.99f) * w)
        val y2 = (end.y.coerceIn(0.01f, 0.99f) * h)
        val path = Path().apply {
            moveTo(x1, y1)
            lineTo(x2, y2)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs.coerceIn(20L, 2000L))
        return dispatchSingleGesture(stroke)
    }

    override suspend fun dragCard(start: NormPoint, end: NormPoint, holdMs: Long, moveMs: Long): Boolean {
        val (w, h) = screenDimensions()
        val x1 = (start.x.coerceIn(0.01f, 0.99f) * w)
        val y1 = (start.y.coerceIn(0.01f, 0.99f) * h)
        val x2 = (end.x.coerceIn(0.01f, 0.99f) * w)
        val y2 = (end.y.coerceIn(0.01f, 0.99f) * h)

        val liftY = (y1 - (0.16f * h)).coerceAtLeast(y2)
        val holdPath = Path().apply {
            moveTo(x1, y1)
            lineTo(x1, y1 - 2f)
        }
        val movePath = Path().apply {
            moveTo(x1, y1 - 2f)
            lineTo(x1, liftY)
            lineTo(x2, y2)
        }

        val holdStroke = GestureDescription.StrokeDescription(holdPath, 0L, holdMs.coerceIn(80L, 600L), true)
        if (!dispatchSingleGesture(holdStroke)) return false

        val moveStroke = holdStroke.continueStroke(movePath, 0L, moveMs.coerceIn(150L, 1500L), false)
        return dispatchSingleGesture(moveStroke)
    }

    private suspend fun dispatchSingleGesture(
        stroke: GestureDescription.StrokeDescription
    ): Boolean = suspendCancellableCoroutine { cont ->
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        val accepted = dispatchGesture(
            gesture,
            object : GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription?) {
                    lastGestureAtMs = System.currentTimeMillis()
                    if (cont.isActive) cont.resume(true)
                }

                override fun onCancelled(gestureDescription: GestureDescription?) {
                    if (cont.isActive) cont.resume(false)
                }
            },
            null
        )
        if (!accepted && cont.isActive) {
            cont.resume(false)
        }
    }
}

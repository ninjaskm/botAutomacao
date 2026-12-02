package com.matheus.bot

import android.graphics.Bitmap
import android.graphics.Color
import androidx.core.graphics.get
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

data class FastCombatProbe(
    val hasHud: Boolean,
    val powerBrightness: FloatArray,
    val hasVisualMiniGame: Boolean
)

class ScreenCaptureAnalyzer {

    private val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

    fun probeCombatFast(bitmap: Bitmap): FastCombatProbe {
        val powerBrightness = SpecialHudDetector.analyze(bitmap).toFloatArray()
        val hasVisualMiniGame = hasVerticalBarTrack(bitmap) ||
            hasGlowingTapDot(bitmap, 0.585f, 0.655f) ||
            hasGlowingTapDot(bitmap, 0.585f, 0.580f) ||
            (hasGlowingTapDot(bitmap, 0.675f, 0.490f) && hasGlowingTapDot(bitmap, 0.625f, 0.490f))
        val miniHint = if (hasVisualMiniGame) MiniGameHint(MiniGameKind.BAR) else MiniGameHint(MiniGameKind.NONE)
        val hasHud = detectCombatHud(bitmap, emptyList(), miniHint)
        return FastCombatProbe(
            hasHud = hasHud,
            powerBrightness = powerBrightness,
            hasVisualMiniGame = hasVisualMiniGame
        )
    }

    suspend fun analyze(bitmap: Bitmap, timestampMs: Long): ScreenSnapshot {
        val rawWords = runOcr(bitmap)
        val words = rawWords.filterNot { isInsideBotOverlay(it.bounds) }
        val powerBrightness = SpecialHudDetector.analyze(bitmap).toFloatArray()
        val miniGame = detectMiniGame(bitmap, rawWords)
        val isJokerLastLaugh = detectJokerLastLaugh(bitmap, words)
        val isCombatHud = !isJokerLastLaugh && detectCombatHud(bitmap, words, miniGame)
        val confirmEnabled = detectConfirmButtonEnabled(bitmap)
        val emptySlots = countEmptyEquipmentSlots(bitmap)
        val teamSlots = inspectTopTeamSlots(bitmap, words)
        val topSlotHeroes = inspectTopSlotHeroes(words)
        val rosterCards = inspectBottomRosterCards(bitmap, words)
        val equippedTopGears = inspectTopEquippedGears(words)
        val gearCards = inspectBottomGearCards(words)

        return ScreenSnapshot(
            timestampMs = timestampMs,
            words = words,
            isCombatHudDetected = isCombatHud,
            isJokerLastLaughDetected = isJokerLastLaugh,
            powerBrightness = powerBrightness,
            miniGame = miniGame,
            isConfirmButtonEnabled = confirmEnabled,
            emptySlotsCount = emptySlots,
            teamSlots = teamSlots,
            topSlotHeroes = topSlotHeroes,
            rosterCards = rosterCards,
            equippedTopGears = equippedTopGears,
            gearCards = gearCards
        )
    }

    private fun isInsideBotOverlay(b: NormRect): Boolean {
        val inLeftOverlay = b.left < 0.23f && b.top < 0.16f
        val inRightOverlay = b.right > 0.72f && b.top < 0.25f
        return inLeftOverlay || inRightOverlay
    }

    private suspend fun runOcr(bitmap: Bitmap): List<OcrWord> = suspendCancellableCoroutine { cont ->
        val w = bitmap.width.toFloat().coerceAtLeast(1f)
        val h = bitmap.height.toFloat().coerceAtLeast(1f)
        val image = InputImage.fromBitmap(bitmap, 0)

        recognizer.process(image)
            .addOnSuccessListener { result ->
                val list = mutableListOf<OcrWord>()
                for (block in result.textBlocks) {
                    for (line in block.lines) {
                        val box = line.boundingBox ?: continue
                        list.add(
                            OcrWord(
                                rawText = line.text,
                                bounds = NormRect(
                                    left = (box.left / w).coerceIn(0f, 1f),
                                    top = (box.top / h).coerceIn(0f, 1f),
                                    right = (box.right / w).coerceIn(0f, 1f),
                                    bottom = (box.bottom / h).coerceIn(0f, 1f)
                                )
                            )
                        )
                    }
                }
                if (cont.isActive) cont.resume(list)
            }
            .addOnFailureListener {
                if (cont.isActive) cont.resume(emptyList())
            }
    }

    private fun samplePixel(bitmap: Bitmap, nx: Float, ny: Float): Int {
        val x = (nx * (bitmap.width - 1)).toInt().coerceIn(0, bitmap.width - 1)
        val y = (ny * (bitmap.height - 1)).toInt().coerceIn(0, bitmap.height - 1)
        return bitmap[x, y]
    }

    private fun sampleLuminance(bitmap: Bitmap, nx: Float, ny: Float): Float {
        val c = samplePixel(bitmap, nx, ny)
        return (0.299f * Color.red(c) + 0.587f * Color.green(c) + 0.114f * Color.blue(c)) / 255f
    }

    /**
- Analisa os 3 slots superiores da equipe (x = 0.10, 0.27, 0.45):
- - EMPTY: interior escuro uniforme (sem carta)
- - DEAD: carta com X vermelho + caveira branca ou texto NOCAUTEADO/DERROTADO
- - ALIVE: carta ativa viva
     */
    private fun inspectTopTeamSlots(bitmap: Bitmap, words: List<OcrWord>): List<TeamSlotState> {
        val isLobbyScreen = words.any {
            it.normalized.contains("PARAR E RECEBER") ||
                it.normalized.contains("AUMENTO DE SAUDE") ||
                it.normalized.contains("LUTA DE")
        }
        val slotCentersX = if (isLobbyScreen) listOf(0.130f, 0.285f, 0.440f) else listOf(0.105f, 0.275f, 0.445f)
        val probeYs = if (isLobbyScreen) {
            listOf(0.32f, 0.36f, 0.40f, 0.48f, 0.52f, 0.56f)
        } else {
            listOf(0.14f, 0.16f, 0.18f, 0.27f, 0.29f, 0.31f)
        }
        return slotCentersX.map { cx ->
            var redXHits = 0
            for (dx in listOf(-0.035f, -0.020f, 0.0f, 0.020f, 0.035f)) {
                for (dy in probeYs) {
                    val c = samplePixel(bitmap, cx + dx, dy)
                    val r = Color.red(c)
                    val g = Color.green(c)
                    val b = Color.blue(c)
                    if (r > 105 && r > g + 55 && r > b + 55) redXHits++
                }
            }

            var whiteBorderHits = 0
            var yellowBarHits = 0
            for (dx in listOf(-0.02f, 0.0f, 0.02f, 0.04f)) {
                val cTop = samplePixel(bitmap, cx + dx, 0.398f)
                if (Color.red(cTop) > 160 && Color.green(cTop) > 120 && Color.blue(cTop) < 90) yellowBarHits++

                val cBottom = samplePixel(bitmap, cx + dx, 0.422f)
                if (Color.red(cBottom) > 200 && Color.green(cBottom) > 165 && Color.blue(cBottom) > 165) whiteBorderHits++
            }

            val isDead = (redXHits >= 7) || (redXHits >= 3 && whiteBorderHits == 0)
            if (isDead) {
                TeamSlotState.DEAD
            } else {
                val hasSlotText = words.any { w ->
                    kotlin.math.abs(w.bounds.centerX - cx) <= 0.075f &&
                        w.bounds.centerY in 0.26f..0.40f &&
                        w.normalized.any { it in 'A'..'Z' }
                }
                if (hasSlotText || yellowBarHits >= 2 || whiteBorderHits >= 2) {
                    TeamSlotState.ALIVE
                } else {
                    TeamSlotState.EMPTY
                }
            }
        }
    }

    private fun inspectTopSlotHeroes(words: List<OcrWord>): List<String> {
        val slotCentersX = listOf(0.115f, 0.280f, 0.445f)
        return slotCentersX.map { cx ->
            words.filter { w ->
                kotlin.math.abs(w.bounds.centerX - cx) <= 0.075f &&
                    w.bounds.centerY in 0.25f..0.38f
            }
                .sortedWith(compareBy({ it.bounds.centerY }, { it.bounds.centerX }))
                .joinToString(" ") { it.normalized }
        }
    }

    private fun inspectBottomRosterCards(bitmap: Bitmap, words: List<OcrWord>): List<RosterCardInfo> {
        val portraitYs = listOf(0.55f, 0.63f, 0.71f)

        val textLines = words
            .filter { w ->
                w.bounds.centerY in 0.66f..0.81f &&
                    w.bounds.centerX in 0.03f..0.95f &&
                    !w.normalized.endsWith("K") &&
                    !w.normalized.startsWith("CLASSIFICAR") &&
                    w.normalized != "DANO" &&
                    w.normalized != "SAUDE" &&
                    w.normalized != "NIVEL" &&
                    w.normalized.any { it.isLetter() }
            }
            .sortedBy { it.bounds.centerX }

        val groups = mutableListOf<MutableList<OcrWord>>()
        for (w in textLines) {
            val bestGroup = groups.minByOrNull { g ->
                val gCenter = g.map { it.bounds.centerX }.average().toFloat()
                kotlin.math.abs(w.bounds.centerX - gCenter)
            }
            val bestDist = bestGroup?.let { g ->
                val gCenter = g.map { it.bounds.centerX }.average().toFloat()
                kotlin.math.abs(w.bounds.centerX - gCenter)
            } ?: Float.MAX_VALUE

            val sameRowConflict = bestGroup?.any { kotlin.math.abs(it.bounds.centerY - w.bounds.centerY) < 0.018f } == true
            if (bestGroup != null && bestDist < 0.068f && !sameRowConflict) {
                bestGroup.add(w)
            } else {
                groups.add(mutableListOf(w))
            }
        }

        return groups.mapIndexedNotNull { idx, group ->
            val lines = group.sortedBy { it.bounds.centerY }
            val minLeft = lines.minOf { it.bounds.left }
            val textCenterX = lines.map { it.bounds.centerX }.average().toFloat()
            val cx = maxOf(textCenterX, minLeft + 0.055f).coerceIn(0.05f, 0.92f)
            if (cx < 0.05f || cx > 0.90f) return@mapIndexedNotNull null

            var sumLum = 0f
            for (py in portraitYs) {
                sumLum += sampleLuminance(bitmap, cx, py)
            }
            val avgPortraitLum = sumLum / portraitYs.size

            var hasYellowEnergyBar = false
            for (dx in listOf(-0.025f, 0f, 0.025f)) {
                for (ey in listOf(0.861f, 0.866f, 0.871f)) {
                    val c = samplePixel(bitmap, cx + dx, ey)
                    val r = Color.red(c) / 255f
                    val g = Color.green(c) / 255f
                    val b = Color.blue(c) / 255f
                    if (r > 0.62f && g > 0.38f && (r - b) > 0.25f) {
                        hasYellowEnergyBar = true
                        break
                    }
                }
            }

            var whiteTombHits = 0
            val leftEdge = (cx - 0.06f).coerceAtLeast(0.01f)
            for (ix in 0 until 5) {
                val tx = leftEdge + 0.008f + (0.035f * ix / 4f)
                for (iy in 0 until 6) {
                    val ty = 0.56f + (0.09f * iy / 5f)
                    val c = samplePixel(bitmap, tx, ty)
                    if (Color.red(c) > 210 && Color.green(c) > 210 && Color.blue(c) > 210) {
                        whiteTombHits++
                    }
                }
            }
            val isKnockedOutCard = whiteTombHits >= 4

            val nameLines = lines.filter { line ->
                val txt = line.normalized
                val letters = txt.count { it in 'A'..'Z' }
                val digits = txt.count { it in '0'..'9' }
                letters >= 3 && letters > digits
            }
            val mainLine = nameLines.lastOrNull()?.normalized.orEmpty()
            val subLine = if (nameLines.size >= 2) {
                nameLines.dropLast(1).joinToString(" ") { it.normalized }
            } else {
                ""
            }

            RosterCardInfo(
                index = idx,
                centerX = cx,
                subName = subLine,
                name = mainLine,
                fullText = listOf(subLine, mainLine).filter { it.isNotBlank() }.joinToString(" "),
                isAvailable = !isKnockedOutCard && (hasYellowEnergyBar || avgPortraitLum > 0.08f)
            )
        }.sortedBy { it.centerX }
    }

    private data class PowerBadgeMetrics(
        val crimsonHits: Int,
        val purpleHits: Int,
        val goldHits: Int,
        val diamondPeakHits: Int
    )

    private fun measurePowerByDigitsAndColor(bitmap: Bitmap, rawWords: List<OcrWord>): FloatArray {
        // Posicao real das 3 caixas no rodape (da direita para a esquerda):
        // Poder 1: centro x = 0.365 (faixa 0.305..0.430)
        // Poder 2: centro x = 0.232 (faixa 0.172..0.292)
        // Poder 3 (Ult): centro x = 0.100 (faixa 0.040..0.160)
        val slots = listOf(
            Triple(1, 0.365f, 0.305f..0.430f),
            Triple(2, 0.232f, 0.172f..0.292f),
            Triple(3, 0.100f, 0.040f..0.160f)
        )

        val result = FloatArray(3)

        for ((powerIndex, centerX, xRange) in slots) {
            val prevReady = when (powerIndex) {
                1 -> true
                2 -> result[0] >= 0.95f
                3 -> result[0] >= 0.95f && result[1] >= 0.95f
                else -> false
            }

            if (!prevReady) {
                result[powerIndex - 1] = 0f
                continue
            }

            val metrics = measureCenterBadgeMetrics(bitmap, centerX)
            val digitDetected = hasBottomPowerDigit(rawWords, powerIndex, xRange)

            // Evita falso positivo de roupas/fundo roxo atras da barra semitransparente:
            // Poder 1 e 2 exigem o icone/numero vermelho vivo no miolo + contorno/losango roxo
            val isReady = if (powerIndex == 3) {
                metrics.goldHits >= 6 && metrics.diamondPeakHits >= 1
            } else {
                val hasCrimsonIcon = metrics.crimsonHits >= 2
                val hasDiamondBody = metrics.purpleHits >= 3 || digitDetected
                val hasDiamondFrame = metrics.diamondPeakHits >= 1 || digitDetected
                hasCrimsonIcon && hasDiamondBody && hasDiamondFrame
            }

            result[powerIndex - 1] = if (isReady) {
                1.0f
            } else {
                val partial = if (powerIndex == 3) {
                    (metrics.goldHits / 8f).coerceIn(0f, 0.85f)
                } else {
                    ((metrics.crimsonHits * 2 + metrics.purpleHits) / 14f).coerceIn(0f, 0.85f)
                }
                partial
            }
        }

        return result
    }

    private fun hasBottomPowerDigit(
        rawWords: List<OcrWord>,
        digit: Int,
        xRange: ClosedFloatingPointRange<Float>
    ): Boolean {
        val validTokens = when (digit) {
            1 -> setOf("1", "I", "L", "|")
            2 -> setOf("2", "Z")
            3 -> setOf("3", "8", "B")
            else -> emptySet()
        }

        return rawWords.any { w ->
            w.bounds.centerY in 0.85f..0.97f &&
                w.bounds.centerX in xRange &&
                w.normalized.trim() in validTokens
        }
    }

    private fun measureCenterBadgeMetrics(bitmap: Bitmap, centerX: Float): PowerBadgeMetrics {
        val dxOffsets = listOf(-0.018f, -0.012f, -0.006f, 0.0f, 0.006f, 0.012f, 0.018f)
        val dyOffsets = listOf(0.896f, 0.906f, 0.916f, 0.926f)
        var crimsonHits = 0
        var purpleHits = 0
        var goldHits = 0

        for (dx in dxOffsets) {
            val isInnerCore = kotlin.math.abs(dx) <= 0.012f
            for (ny in dyOffsets) {
                val c = samplePixel(bitmap, centerX + dx, ny)
                val r = Color.red(c) / 255f
                val g = Color.green(c) / 255f
                val b = Color.blue(c) / 255f

                // Raio / numero vermelho vivo dentro do miolo do losango
                val isCrimsonIcon = isInnerCore && r >= 0.48f && (r - g) >= 0.22f && (r - b) >= 0.12f
                // Fundo roxo/magenta do losango ativo
                val isPurpleEmblem = b >= 0.34f && r >= 0.26f && (b - g) >= 0.10f && (r - g) >= 0.06f
                // Brilho dourado/laranja quando o Ult (3) esta cheio
                val isGoldUlt = r >= 0.64f && g >= 0.36f && b <= 0.26f && (r - b) >= 0.36f

                if (isCrimsonIcon) crimsonHits++
                if (isPurpleEmblem) purpleHits++
                if (isGoldUlt) goldHits++
            }
        }

        // Ponta superior prateada do losango que sobressai acima da barra (y ~ 0.874..0.882)
        var diamondPeakHits = 0
        for (dx in listOf(-0.004f, 0.0f, 0.004f)) {
            for (ny in listOf(0.874f, 0.878f, 0.882f)) {
                val lum = sampleLuminance(bitmap, centerX + dx, ny)
                if (lum >= 0.55f) diamondPeakHits++
            }
        }

        return PowerBadgeMetrics(
            crimsonHits = crimsonHits,
            purpleHits = purpleHits,
            goldHits = goldHits,
            diamondPeakHits = diamondPeakHits
        )
    }

    private fun detectMiniGame(
        bitmap: Bitmap,
        words: List<OcrWord>
    ): MiniGameHint {
        fun has(vararg keys: String): Boolean {
            val targets = keys.map { OcrWord.normalizeText(it) }
            return words.any { w ->
                w.bounds.centerY in 0.10f..0.82f && targets.any { t -> w.normalized.contains(t) }
            }
        }

        // 1. SETA ("PASSE O DEDO RAPIDO!")
        if (has("PASSE O DEDO", "DEDO RAPIDO", "PASSE")) {
            val dir = ArrowSolver.detectDirectionFromBitmap(bitmap)
            return MiniGameHint(
                kind = MiniGameKind.ARROW,
                targetPoint = NormPoint(0.585f, 0.50f),
                arrowDirection = dir
            )
        }

        // 2. PING PONG ("TOQUE PARA ARREMESSAR!")
        if (has("ARREMESSAR", "PARA ARREMESSAR")) {
            return MiniGameHint(
                kind = MiniGameKind.PING_PONG,
                targetPoint = NormPoint(0.585f, 0.50f)
            )
        }

        // 3. BARRA vs BOLINHA
        val hasTapText = has("TOQUE RAPIDO", "TOQUE RAPID", "T0QUE RAPID", "TOQUE")
        val hasBarTrack = hasVerticalBarTrack(bitmap)
        val hasBarDot = hasGlowingTapDot(bitmap, 0.585f, 0.655f) || hasGlowingTapDot(bitmap, 0.585f, 0.580f)
        val hasCircleDot = hasGlowingTapDot(bitmap, 0.675f, 0.490f) && hasGlowingTapDot(bitmap, 0.625f, 0.490f)

        if (hasTapText || (hasBarTrack && hasBarDot) || hasCircleDot) {
            val isVerticalBar = hasBarTrack || (hasBarDot && !hasCircleDot)
            return if (isVerticalBar) {
                MiniGameHint(kind = MiniGameKind.BAR, targetPoint = NormPoint(0.585f, 0.655f))
            } else {
                MiniGameHint(kind = MiniGameKind.TAP_CIRCLE, targetPoint = if (hasCircleDot) NormPoint(0.650f, 0.490f) else NormPoint(0.585f, 0.500f))
            }
        }

        return MiniGameHint(MiniGameKind.NONE)
    }

    private fun hasGlowingTapDot(bitmap: Bitmap, cx: Float, cy: Float): Boolean {
        var brightCoreHits = 0
        for (dx in listOf(-0.006f, 0f, 0.006f)) {
            for (dy in listOf(-0.010f, 0f, 0.010f)) {
                val c = samplePixel(bitmap, cx + dx, cy + dy)
                val r = Color.red(c) / 255f
                val g = Color.green(c) / 255f
                val b = Color.blue(c) / 255f
                if (r > 0.72f && g > 0.74f && b > 0.82f) {
                    brightCoreHits++
                }
            }
        }
        if (brightCoreHits < 3) return false

        var darkRingHits = 0
        for ((dx, dy) in listOf(-0.032f to 0f, 0.032f to 0f, 0f to -0.055f, 0f to 0.055f)) {
            if (sampleLuminance(bitmap, cx + dx, cy + dy) < 0.48f) {
                darkRingHits++
            }
        }
        return darkRingHits >= 3
    }

    private fun hasVerticalBarTrack(bitmap: Bitmap): Boolean {
        var topBorderHits = 0
        for (i in 0..6) {
            val x = 0.572f + (0.026f * i / 6f)
            val maxTopLum = maxOf(
                sampleLuminance(bitmap, x, 0.246f),
                sampleLuminance(bitmap, x, 0.252f),
                sampleLuminance(bitmap, x, 0.258f)
            )
            if (maxTopLum > 0.68f) topBorderHits++
        }

        var sideBorderHits = 0
        for (y in listOf(0.34f, 0.42f, 0.50f)) {
            val leftEdge = maxOf(sampleLuminance(bitmap, 0.569f, y), sampleLuminance(bitmap, 0.573f, y))
            val rightEdge = maxOf(sampleLuminance(bitmap, 0.597f, y), sampleLuminance(bitmap, 0.601f, y))
            if (leftEdge > 0.62f && rightEdge > 0.62f) sideBorderHits++
        }

        return topBorderHits >= 4 || sideBorderHits >= 2
    }

    private fun detectJokerLastLaugh(bitmap: Bitmap, words: List<OcrWord>): Boolean {
        if (words.any { it.bounds.centerX in 0.72f..0.96f && (it.normalized.contains("LAST") || it.normalized.contains("LAUGH")) }) {
            return true
        }
        var greenHits = 0
        for (ix in 0 until 6) {
            val x = 0.13f + (0.08f * ix / 5f)
            for (iy in 0 until 8) {
                val y = 0.46f + (0.20f * iy / 7f)
                val c = samplePixel(bitmap, x, y)
                val r = Color.red(c)
                val g = Color.green(c)
                val b = Color.blue(c)
                if (g > 45 && g > r + 10 && g > b + 8) greenHits++
            }
        }
        var magentaHits = 0
        for (x in listOf(0.245f, 0.265f, 0.340f, 0.355f, 0.625f, 0.640f, 0.715f, 0.735f)) {
            for (i in 0 until 14) {
                val y = 0.10f + (0.80f * i / 13f)
                val c = samplePixel(bitmap, x, y)
                val r = Color.red(c)
                val g = Color.green(c)
                val b = Color.blue(c)
                if (r > 55 && b > 50 && r > g + 14 && b > g + 10) magentaHits++
            }
        }
        val hasTicketDigits = words.any {
            it.bounds.centerX in 0.12f..0.23f &&
                it.bounds.centerY in 0.44f..0.68f &&
                it.normalized.all { ch -> ch.isDigit() }
        }
        return (greenHits >= 5 && magentaHits >= 12) || (hasTicketDigits && (greenHits >= 3 || magentaHits >= 10))
    }

    private fun detectCombatHud(
        bitmap: Bitmap,
        words: List<OcrWord>,
        miniGame: MiniGameHint
    ): Boolean {
        val hasMenuWords = words.any {
            it.normalized.contains("VITORIA") ||
                it.normalized.contains("DERROTA") ||
                it.normalized.contains("GANHOU") ||
                it.normalized.contains("NENHUMA CARTA") ||
                it.normalized.contains("SOBREVIVENTE") ||
                it.normalized.contains("AVANCAR") ||
                it.normalized.contains("CONTINUAR") ||
                it.normalized.contains("RECEBER") ||
                it.normalized.contains("COLETAR") ||
                it.normalized.contains("FECHAR") ||
                it.normalized.contains("VOLTAR") ||
                it.normalized.contains("CANCELAR") ||
                it.normalized.contains("CLASSIFICAR") ||
                it.normalized.contains("CRIE SUA EQUIPE") ||
                it.normalized.contains("SUBSTITUICOES") ||
                it.normalized.contains("CONFIRMAR") ||
                it.normalized.contains("BATALHA") ||
                it.normalized.contains("PONTUACAO") ||
                it.normalized.contains("PARTIDA") ||
                it.normalized.contains("LAST")
        }
        if (hasMenuWords) return false
        if (miniGame.kind != MiniGameKind.NONE) return true

        var maxPauseLum = 0f
        var sumPauseLum = 0f
        var pCount = 0
        for (nx in listOf(0.452f, 0.458f, 0.464f, 0.470f, 0.476f, 0.482f, 0.488f, 0.494f, 0.500f)) {
            for (ny in listOf(0.046f, 0.054f, 0.062f, 0.070f, 0.078f)) {
                val lum = sampleLuminance(bitmap, nx, ny)
                if (lum > maxPauseLum) maxPauseLum = lum
                sumPauseLum += lum
                pCount++
            }
        }
        val avgPauseLum = sumPauseLum / pCount
        val hasPauseEmblem = maxPauseLum > 0.65f && avgPauseLum > 0.34f

        var hudFrameHits = 0
        val sampleYs = listOf(0.045f, 0.053f, 0.061f, 0.069f, 0.077f)
        for (i in 0 until 35) {
            val nx = 0.14f + (0.68f * i / 34f)
            for (ny in sampleYs) {
                val c = samplePixel(bitmap, nx, ny)
                val r = Color.red(c)
                val g = Color.green(c)
                val b = Color.blue(c)
                val isCyanFrame = (b - r > 22) && (b > 95)
                val isBrightBar = (r > 195) && (g > 195) && (b > 195)
                if (isCyanFrame || isBrightBar) {
                    hudFrameHits++
                }
            }
        }

        return hasPauseEmblem && hudFrameHits >= 12
    }

    private fun detectConfirmButtonEnabled(bitmap: Bitmap): Boolean {
        var brightHits = 0
        val sampleXs = listOf(0.57f, 0.60f, 0.66f, 0.72f, 0.78f, 0.81f)
        val sampleYs = listOf(0.24f, 0.27f, 0.32f, 0.36f)
        for (nx in sampleXs) {
            for (ny in sampleYs) {
                val c = samplePixel(bitmap, nx, ny)
                val r = Color.red(c)
                val g = Color.green(c)
                val b = Color.blue(c)
                if (r > 195 && g > 195 && b > 195) brightHits++
            }
        }
        return brightHits >= 3
    }

    private fun countEmptyEquipmentSlots(bitmap: Bitmap): Int {
        val slotCentersX = listOf(0.330f, 0.495f, 0.660f)
        var emptyCount = 0
        for (cx in slotCentersX) {
            var goldStarHits = 0
            for (dx in listOf(-0.030f, -0.015f, 0.0f, 0.015f, 0.030f)) {
                val c = samplePixel(bitmap, cx + dx, 0.220f)
                val r = Color.red(c)
                val g = Color.green(c)
                val b = Color.blue(c)
                if (r > 130 && g > 100 && (r - b) > 55 && (g - b) > 35) {
                    goldStarHits++
                }
            }
            if (goldStarHits == 0) emptyCount++
        }
        return emptyCount
    }

    private fun inspectTopEquippedGears(words: List<OcrWord>): List<String> {
        val slotCentersX = listOf(0.330f, 0.495f, 0.660f)
        return slotCentersX.map { cx ->
            words.filter { w ->
                kotlin.math.abs(w.bounds.centerX - cx) <= 0.075f &&
                    w.bounds.centerY in 0.34f..0.44f
            }
                .sortedWith(compareBy({ it.bounds.centerY }, { it.bounds.centerX }))
                .joinToString(" ") { it.normalized }
        }
    }

    private fun inspectBottomGearCards(words: List<OcrWord>): List<GearCardInfo> {
        val gearCentersX = listOf(0.115f, 0.240f, 0.365f, 0.490f, 0.615f, 0.740f, 0.865f)
        return gearCentersX.mapIndexed { idx, cx ->
            val name = words.filter { w ->
                kotlin.math.abs(w.bounds.centerX - cx) <= 0.058f &&
                    w.bounds.centerY in 0.75f..0.88f
            }
                .sortedWith(compareBy({ it.bounds.centerY }, { it.bounds.centerX }))
                .joinToString(" ") { it.normalized }
            GearCardInfo(index = idx, centerX = cx, name = name)
        }
    }
}

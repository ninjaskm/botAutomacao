package com.matheus.bot

import android.graphics.Bitmap
import android.graphics.Color
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.math.max
import kotlin.math.min

class ScreenCaptureAnalyzer {

    private val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

    suspend fun analyze(bitmap: Bitmap, timestampMs: Long, config: BotConfig): ScreenSnapshot {
        val rawWords = runOcr(bitmap)
        val words = rawWords.filterNot { isInsideBotOverlay(it.bounds) }
        val powerBrightness = measurePowerByDigitsAndColor(bitmap, rawWords)
        val miniGame = detectMiniGame(bitmap, rawWords, config)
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
        return bitmap.getPixel(x, y)
    }

    private fun sampleLuminance(bitmap: Bitmap, nx: Float, ny: Float): Float {
        val c = samplePixel(bitmap, nx, ny)
        return (0.299f * Color.red(c) + 0.587f * Color.green(c) + 0.114f * Color.blue(c)) / 255f
    }

    private fun pixelSaturation(c: Int): Float {
        val r = Color.red(c) / 255f
        val g = Color.green(c) / 255f
        val b = Color.blue(c) / 255f
        val maxC = max(r, max(g, b))
        val minC = min(r, min(g, b))
        return if (maxC <= 0.001f) 0f else (maxC - minC) / maxC
    }

    /**
     * Analisa os 3 slots superiores da equipe (x = 0.10, 0.27, 0.45):
     * - EMPTY: interior escuro uniforme (sem carta)
     * - DEAD: carta com X vermelho + caveira branca ou texto NOCAUTEADO/DERROTADO
     * - ALIVE: carta ativa viva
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

        // Filtra apenas linhas de variante e nome dentro da faixa inferior das cartas (ignora nivel no topo e dano/vida embaixo)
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

        // Agrupa variante (linha de cima) e nome (linha de baixo) pela proximidade horizontal (largura da carta ~0.145)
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

            // Evita juntar duas linhas na mesma altura Y (que pertencem a cartas vizinhas)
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

            // Ignora linhas de atributos (ex: "9.022 23K 141", "35K 87K 209") e nivel/promocao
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

    private fun measurePowerByDigitsAndColor(
        bitmap: Bitmap,
        rawWords: List<OcrWord>
    ): FloatArray {
        // Ordem real no HUD do jogo (esquerda -> direita):
        // Ult/Poder 3 (0.115f), Poder 2 (0.230f), Poder 1 (0.340f)
        // Retorno: result[0]=Poder 1, result[1]=Poder 2, result[2]=Poder 3 (Ult)
        val slots = listOf(
            Triple(3, 0.115f, 0.055f..0.175f),
            Triple(2, 0.230f, 0.175f..0.285f),
            Triple(1, 0.340f, 0.285f..0.395f)
        )

        val result = FloatArray(3)

        for ((powerIndex, centerX, xRange) in slots) {
            val badgeScore = measureRedPurpleScore(bitmap, centerX, isUlt = (powerIndex == 3))
            val combined = if (powerIndex == 3) {
                // Ult cheia mostra o emblema vermelho/magenta vivo do personagem
                if (badgeScore >= 0.48f) 1.0f else (badgeScore * 0.75f).coerceIn(0f, 0.70f)
            } else {
                val digitDetected = hasBottomPowerDigit(rawWords, powerIndex, xRange)
                // Barra pronta exibe o circulo roxo/vermelho saturado com o digito 1 ou 2
                val isReady = (digitDetected && badgeScore >= 0.36f) || (badgeScore >= 0.54f)
                if (isReady) {
                    1.0f
                } else {
                    (badgeScore * 0.80f).coerceIn(0f, 0.75f)
                }
            }
            result[powerIndex - 1] = combined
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
            w.bounds.centerY in 0.83f..0.98f &&
                w.bounds.centerX in xRange &&
                w.normalized.trim() in validTokens
        }
    }

    private fun measureRedPurpleScore(bitmap: Bitmap, centerX: Float, isUlt: Boolean = false): Float {
        var totalSamples = 0
        var activeHits = 0f

        // Foca no anel do emblema central (onde fica o circulo roxo/vermelho quando 100% carregado)
        val dxOffsets = if (isUlt) {
            listOf(-0.026f, -0.016f, -0.008f, 0.008f, 0.016f, 0.026f)
        } else {
            listOf(-0.018f, -0.011f, -0.006f, 0.006f, 0.011f, 0.018f)
        }
        val dyOffsets = listOf(0.890f, 0.902f, 0.914f, 0.926f)

        for (dx in dxOffsets) {
            for (ny in dyOffsets) {
                val c = samplePixel(bitmap, centerX + dx, ny)
                val r = Color.red(c) / 255f
                val g = Color.green(c) / 255f
                val b = Color.blue(c) / 255f
                totalSamples++

                // Exige roxo/magenta vivo ou vermelho saturado (rejeita chao marrom/avermelhado)
                val isPurpleBadge = b >= 0.46f && r >= 0.36f && (b - g) >= 0.18f
                val isCrimsonBadge = r >= 0.62f && (r - g) >= 0.34f && b >= 0.18f
                val isBrightDigitCore = r >= 0.78f && b >= 0.72f && g >= 0.62f

                when {
                    isPurpleBadge || isCrimsonBadge -> activeHits += 1.0f
                    isBrightDigitCore -> activeHits += 0.85f
                }
            }
        }

        if (totalSamples == 0) return 0f
        return (activeHits / (totalSamples * 0.60f)).coerceIn(0f, 1f)
    }

    private fun detectMiniGame(
        bitmap: Bitmap,
        words: List<OcrWord>,
        config: BotConfig
    ): MiniGameHint {
        fun has(vararg keys: String): Boolean {
            val targets = keys.map { OcrWord.normalizeText(it) }
            return words.any { w ->
                w.bounds.centerY in 0.10f..0.82f && targets.any { t -> w.normalized.contains(t) }
            }
        }

        // 1. SETA ("PASSE O DEDO RAPIDO!")
        if (has("PASSE O DEDO", "DEDO RAPIDO", "PASSE")) {
            val dir = detectArrowDirection(bitmap)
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

        // 3. BARRA vs BOLINHA (exige texto de minigame ou trilha vertical clara para nao confundir faisca de golpe)
        val hasTapText = has("TOQUE RAPIDO", "TOQUE RAPID", "T0QUE RAPID", "TOQUE")
        val hasBarTrack = hasVerticalBarTrack(bitmap)
        val hasBarDot = hasGlowingTapDot(bitmap, 0.585f, 0.655f) || hasGlowingTapDot(bitmap, 0.585f, 0.580f)
        val hasCircleDot = hasGlowingTapDot(bitmap, 0.675f, 0.490f) && hasGlowingTapDot(bitmap, 0.625f, 0.490f)

        if (hasTapText || (hasBarTrack && hasBarDot) || (hasTapText && hasCircleDot)) {
            val isVerticalBar = hasBarTrack || (hasBarDot && !hasCircleDot)
            return if (isVerticalBar) {
                MiniGameHint(kind = MiniGameKind.BAR, targetPoint = NormPoint(0.585f, 0.655f))
            } else {
                MiniGameHint(kind = MiniGameKind.TAP_CIRCLE, targetPoint = NormPoint(0.650f, 0.490f))
            }
        }

        return MiniGameHint(MiniGameKind.NONE)
    }

    private fun hasGlowingTapDot(bitmap: Bitmap, cx: Float, cy: Float): Boolean {
        // Verifica nucleo branco/azulado brilhante da bolinha de toque e fundo escuro ao redor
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

        // Confirma o interior escuro do anel em volta da bolinha (evita confundir com efeito claro de golpe)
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

    private fun detectArrowDirection(bitmap: Bitmap): SwipeDirection {
        fun blueWhiteEnergy(nx: Float, ny: Float): Float {
            val c = samplePixel(bitmap, nx, ny)
            val r = Color.red(c) / 255f
            val g = Color.green(c) / 255f
            val b = Color.blue(c) / 255f
            return (b * 0.60f) + (g * 0.25f) + (r * 0.15f)
        }

        // Mede as asas laterais da ponta da seta (que sao mais largas que o corpo) + centro
        val downHead = blueWhiteEnergy(0.555f, 0.64f) + blueWhiteEnergy(0.615f, 0.64f) +
            blueWhiteEnergy(0.585f, 0.67f) + blueWhiteEnergy(0.585f, 0.72f)
        val upHead = blueWhiteEnergy(0.555f, 0.34f) + blueWhiteEnergy(0.615f, 0.34f) +
            blueWhiteEnergy(0.585f, 0.31f) + blueWhiteEnergy(0.585f, 0.26f)
        val leftHead = blueWhiteEnergy(0.47f, 0.44f) + blueWhiteEnergy(0.47f, 0.56f) +
            blueWhiteEnergy(0.44f, 0.50f) + blueWhiteEnergy(0.41f, 0.50f)
        val rightHead = blueWhiteEnergy(0.70f, 0.44f) + blueWhiteEnergy(0.70f, 0.56f) +
            blueWhiteEnergy(0.73f, 0.50f) + blueWhiteEnergy(0.76f, 0.50f)

        val best = maxOf(downHead, upHead, leftHead, rightHead)
        return when (best) {
            upHead -> SwipeDirection.UP
            leftHead -> SwipeDirection.LEFT
            rightHead -> SwipeDirection.RIGHT
            else -> SwipeDirection.DOWN
        }
    }

    private fun detectJokerLastLaugh(bitmap: Bitmap, words: List<OcrWord>): Boolean {
        if (words.any { it.bounds.centerX in 0.72f..0.96f && (it.normalized.contains("LAST") || it.normalized.contains("LAUGH")) }) {
            return true
        }
        // Visor verde de bilhetes "00" a esquerda (x = 0.13..0.21, y = 0.46..0.66)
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
        // Cartas roxas/magenta nas duas colunas laterais (evitando o simbolo preto central)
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

    /**
     * Verifica brilho do botÃ£o CONFIRMAR ALTERACOES (y=0.270, x=0.685..0.81)
     * ou CRIE SUA EQUIPE (y=0.340, x=0.62..0.78).
     */
    private fun detectConfirmButtonEnabled(bitmap: Bitmap): Boolean {
        // Quando habilitado, o botao CRIE SUA EQUIPE / CONFIRMAR fica branco brilhante
        // Amostra pontos dentro do botao evitando o texto escuro no meio (x = 0.56..0.82, y = 0.25..0.37)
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
        // Coordenadas calibradas por apocalipce_contencao_equipamentos.jpg:
        // Os 3 slots superiores ficam em x = 0.330, 0.495, 0.660 e as estrelas do item em y = 0.220
        val slotCentersX = listOf(0.330f, 0.495f, 0.660f)
        var emptyCount = 0
        for (cx in slotCentersX) {
            var goldStarHits = 0
            for (dx in listOf(-0.030f, -0.015f, 0.0f, 0.015f, 0.030f)) {
                val c = samplePixel(bitmap, cx + dx, 0.220f)
                val r = Color.red(c)
                val g = Color.green(c)
                val b = Color.blue(c)
                // Estrela dourada/amarela: R e G altos e bem maiores que B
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
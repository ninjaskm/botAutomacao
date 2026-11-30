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
        val powerBrightness = measurePowerBrightness(bitmap)
        val miniGame = detectMiniGame(bitmap, words, config)
        val isJokerLastLaugh = detectJokerLastLaugh(bitmap, words)
        val isCombatHud = !isJokerLastLaugh && detectCombatHud(bitmap, words, miniGame)
        val confirmEnabled = detectConfirmButtonEnabled(bitmap)
        val emptySlots = countEmptyEquipmentSlots(bitmap)
        val teamSlots = inspectTopTeamSlots(bitmap, words)
        val topSlotHeroes = inspectTopSlotHeroes(words)
        val rosterCards = inspectBottomRosterCards(bitmap, words)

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
            rosterCards = rosterCards
        )
    }

    private fun isInsideBotOverlay(b: NormRect): Boolean {
        val inLeftOverlay = b.centerX < 0.20f && b.centerY < 0.15f
        val inRightOverlay = b.centerX > 0.83f && b.centerY < 0.21f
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
        val slotCentersX = listOf(0.10f, 0.27f, 0.45f)
        val sampleOffsetsX = listOf(-0.035f, 0f, 0.035f)
        val sampleYs = listOf(0.08f, 0.15f, 0.22f, 0.29f)

        return slotCentersX.map { cx ->
            var sumLum = 0f
            var maxLum = 0f
            var sumSat = 0f
            var count = 0

            for (dx in sampleOffsetsX) {
                for (sy in sampleYs) {
                    val c = samplePixel(bitmap, cx + dx, sy)
                    val lum = (0.299f * Color.red(c) + 0.587f * Color.green(c) + 0.114f * Color.blue(c)) / 255f
                    val sat = pixelSaturation(c)
                    sumLum += lum
                    if (lum > maxLum) maxLum = lum
                    sumSat += sat
                    count++
                }
            }

            val avgLum = sumLum / count
            val avgSat = sumSat / count

            // Varredura fina do X vermelho e da caveira branca de personagem nocauteado
            var redXCount = 0
            var whiteSkullCount = 0
            for (ix in 0 until 13) {
                val fx = (cx - 0.06f) + (0.12f * ix / 12f)
                for (iy in 0 until 15) {
                    val fy = 0.05f + (0.27f * iy / 14f)
                    val c = samplePixel(bitmap, fx, fy)
                    val r = Color.red(c)
                    val g = Color.green(c)
                    val b = Color.blue(c)
                    if (r > 115 && r > g * 1.65f && r > b * 1.65f) {
                        redXCount++
                    }
                    if (r > 215 && g > 215 && b > 215) {
                        whiteSkullCount++
                    }
                }
            }

            val hasDeadWord = words.any { w ->
                w.bounds.centerX in (cx - 0.08f)..(cx + 0.08f) &&
                    w.bounds.centerY in 0.02f..0.36f &&
                    (w.normalized.contains("NOCAUT") || w.normalized.contains("DERROT"))
            }

            val hasDeadOverlay = redXCount >= 22 && whiteSkullCount >= 3

            val hasHeroText = words.any { w ->
                w.bounds.centerX in (cx - 0.075f)..(cx + 0.075f) &&
                    w.bounds.centerY in 0.16f..0.38f &&
                    !w.normalized.endsWith("K") &&
                    w.normalized.any { it.isLetter() }
            }

            // Verifica se ha borda superior colorida de carta encaixada (ouro/prata/bronze/vermelho vivo)
            var topCardEdgeHits = 0
            for (dx in listOf(-0.04f, -0.02f, 0f, 0.02f, 0.04f)) {
                val c = samplePixel(bitmap, cx + dx, 0.055f)
                val sat = pixelSaturation(c)
                val lum = (0.299f * Color.red(c) + 0.587f * Color.green(c) + 0.114f * Color.blue(c)) / 255f
                if (sat > 0.25f || lum > 0.42f) topCardEdgeHits++
            }

            when {
                hasDeadWord || hasDeadOverlay || (avgLum < 0.27f && avgSat < 0.17f && redXCount >= 10) -> TeamSlotState.DEAD
                !hasHeroText && topCardEdgeHits < 2 -> TeamSlotState.EMPTY
                else -> TeamSlotState.ALIVE
            }
        }
    }

    private fun inspectTopSlotHeroes(words: List<OcrWord>): List<String> {
        val slotCentersX = listOf(0.10f, 0.27f, 0.45f)
        return slotCentersX.map { cx ->
            words.filter { w ->
                w.bounds.centerX in (cx - 0.075f)..(cx + 0.075f) &&
                    w.bounds.centerY in 0.16f..0.38f &&
                    !w.normalized.endsWith("K") &&
                    w.normalized.any { it.isLetter() }
            }
                .sortedBy { it.bounds.centerY }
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

            RosterCardInfo(
                index = idx,
                centerX = cx,
                name = lines.last().rawText.trim(),
                fullText = lines.joinToString(" ") { it.normalized },
                isAvailable = !isKnockedOutCard && (hasYellowEnergyBar || avgPortraitLum > 0.22f)
            )
        }.sortedBy { it.centerX }
    }

    private fun measurePowerBrightness(bitmap: Bitmap): FloatArray {
        fun colorEnergy(nx: Float, ny: Float): Float {
            val c = samplePixel(bitmap, nx, ny)
            val r = Color.red(c) / 255f
            val g = Color.green(c) / 255f
            val b = Color.blue(c) / 255f
            return maxOf(r, g, b)
        }
        fun segmentLuminance(centerX: Float): Float {
            val samples = listOf(
                colorEnergy(centerX - 0.038f, 0.905f),
                colorEnergy(centerX - 0.038f, 0.920f),
                colorEnergy(centerX - 0.028f, 0.912f),
                colorEnergy(centerX + 0.028f, 0.912f),
                colorEnergy(centerX + 0.038f, 0.905f),
                colorEnergy(centerX + 0.038f, 0.920f)
            ).sortedDescending()
            return samples.take(4).average().toFloat()
        }
        val p1 = segmentLuminance(0.355f)
        val p2 = segmentLuminance(0.230f)
        val p3 = segmentLuminance(0.100f)
        return floatArrayOf(p1, p2, p3)
    }

    private fun detectMiniGame(
        bitmap: Bitmap,
        words: List<OcrWord>,
        config: BotConfig
    ): MiniGameHint {
        fun has(vararg keys: String): Boolean {
            val targets = keys.map { OcrWord.normalizeText(it) }
            return words.any { w ->
                w.bounds.centerY in 0.15f..0.40f && targets.any { t -> w.normalized.contains(t) }
            }
        }

        if (has("PASSE O DEDO")) {
            return MiniGameHint(
                kind = MiniGameKind.ARROW,
                targetPoint = NormPoint(0.565f, 0.50f),
                arrowDirection = SwipeDirection.DOWN
            )
        }
        if (has("ARREMESSAR")) {
            return MiniGameHint(
                kind = MiniGameKind.PING_PONG,
                targetPoint = NormPoint(0.565f, 0.51f)
            )
        }
        if (has("TOQUE RAPIDO")) {
            val topBarLum = sampleLuminance(bitmap, 0.565f, 0.28f)
            return if (topBarLum > 0.55f && config.validated().barGame) {
                MiniGameHint(kind = MiniGameKind.BAR, targetPoint = NormPoint(0.565f, 0.62f))
            } else {
                MiniGameHint(kind = MiniGameKind.TAP_CIRCLE, targetPoint = NormPoint(0.605f, 0.49f))
            }
        }
        return MiniGameHint(MiniGameKind.NONE)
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

        return hasPauseEmblem && hudFrameHits >= 35
    }

    /**
     * Verifica brilho do botÃ£o CONFIRMAR ALTERACOES (y=0.270, x=0.685..0.81)
     * ou CRIE SUA EQUIPE (y=0.340, x=0.62..0.78).
     */
    private fun detectConfirmButtonEnabled(bitmap: Bitmap): Boolean {
        val substAvgLum = listOf(0.685f, 0.745f, 0.805f)
            .map { x -> sampleLuminance(bitmap, x, 0.270f) }
            .average()
            .toFloat()

        val createAvgLum = listOf(0.620f, 0.680f, 0.740f)
            .map { x -> sampleLuminance(bitmap, x, 0.340f) }
            .average()
            .toFloat()

        return substAvgLum > 0.56f || createAvgLum > 0.56f
    }

    private fun countEmptyEquipmentSlots(bitmap: Bitmap): Int {
        val slotXs = listOf(0.33f, 0.49f, 0.65f)
        return slotXs.count { x -> sampleLuminance(bitmap, x, 0.32f) < 0.14f }
    }
}


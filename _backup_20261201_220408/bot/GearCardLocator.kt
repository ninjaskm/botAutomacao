package com.matheus.bot

import kotlin.math.abs

object GearCardLocator {
    val slotCentersX = listOf(0.340f, 0.510f, 0.680f)

    fun readTopSlotText(screen: ScreenSnapshot, slotCx: Float): String {
        val fromSnapshot = screen.equippedTopGears.getOrNull(slotCentersX.indexOf(slotCx)).orEmpty()
        if (fromSnapshot.isNotBlank()) return fromSnapshot

        return screen.words
            .filter { w ->
                abs(w.bounds.centerX - slotCx) <= 0.070f &&
                    w.bounds.centerY in 0.20f..0.47f &&
                    w.normalized.length >= 2
            }
            .sortedWith(compareBy({ it.bounds.centerY }, { it.bounds.centerX }))
            .joinToString(" ") { it.normalized }
    }

    fun findVisibleTargetForSlot(
        screen: ScreenSnapshot,
        missingBySlot: List<Pair<Int, String>>
    ): Triple<Int, String, Float>? {
        for ((designatedSlotIdx, targetName) in missingBySlot) {
            val card = screen.gearCards.firstOrNull { c ->
                c.name.isNotBlank() && GearMatching.matchesGearName(c.name, targetName)
            }
            if (card != null) {
                return Triple(designatedSlotIdx, targetName, card.centerX.coerceIn(0.09f, 0.89f))
            }
        }

        val bottomWords = screen.words
            .filter { it.bounds.centerY in 0.60f..0.86f && it.bounds.centerX in 0.06f..0.93f }
            .sortedBy { it.bounds.centerX }
        if (bottomWords.isEmpty()) return null

        val clusters = mutableListOf<MutableList<OcrWord>>()
        for (word in bottomWords) {
            val lastCluster = clusters.lastOrNull()
            if (lastCluster != null && abs(word.bounds.centerX - lastCluster.last().bounds.centerX) <= 0.080f) {
                lastCluster.add(word)
            } else {
                clusters.add(mutableListOf(word))
            }
        }

        for ((designatedSlotIdx, targetName) in missingBySlot) {
            for (cluster in clusters) {
                val cardText = cluster.joinToString(" ") { it.normalized }
                if (GearMatching.matchesGearName(cardText, targetName)) {
                    val avgX = cluster.map { it.bounds.centerX }.average().toFloat().coerceIn(0.09f, 0.89f)
                    return Triple(designatedSlotIdx, targetName, avgX)
                }
            }
        }
        return null
    }
}
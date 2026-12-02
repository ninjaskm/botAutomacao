package com.matheus.bot

object GearMatching {
    private val stopWords = setOf("DOS", "DAS", "COM", "PARA", "POR")

    fun normalizeLabel(raw: String): String = FuzzyText.normalizeLabel(raw)

    fun sameGearToken(ocrTok: String, targetTok: String): Boolean =
        FuzzyText.tokensSimilar(ocrTok, targetTok)

    fun matchesGearName(ocrText: String, targetGear: String): Boolean {
        val ocrTokens = FuzzyText.normalizeLabel(ocrText)
            .split(" ")
            .filter { it.length >= 3 }
        val targetTokens = FuzzyText.normalizeLabel(targetGear)
            .split(" ")
            .filter { it.length >= 3 && it !in stopWords }
        if (ocrTokens.isEmpty() || targetTokens.isEmpty()) return false
        val hits = targetTokens.count { t -> ocrTokens.any { o -> sameGearToken(o, t) } }
        return hits >= maxOf(1, (targetTokens.size + 1) / 2)
    }
}
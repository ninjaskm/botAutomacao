package com.matheus.bot

object FuzzyText {
    fun normalizeLabel(raw: String): String {
        return OcrWord.normalizeText(raw)
            .replace(Regex("[^A-Z0-9 ]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    fun editDistance(a: String, b: String): Int {
        val dp = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            var prev = dp[0]
            dp[0] = i
            for (j in 1..b.length) {
                val tmp = dp[j]
                dp[j] = minOf(dp[j] + 1, dp[j - 1] + 1, prev + if (a[i - 1] == b[j - 1]) 0 else 1)
                prev = tmp
            }
        }
        return dp[b.length]
    }

    fun tokensSimilar(ocrTok: String, targetTok: String): Boolean {
        if (ocrTok == targetTok) return true
        if (ocrTok.length >= 4 && targetTok.startsWith(ocrTok)) return true
        if (targetTok.length >= 4 && ocrTok.startsWith(targetTok)) return true
        val minLen = minOf(ocrTok.length, targetTok.length)
        val maxLen = maxOf(ocrTok.length, targetTok.length)
        if (minLen < 4 || (maxLen - minLen) > 2) return false
        val dist = editDistance(ocrTok, targetTok)
        if (dist <= 1) return true
        return minLen >= 5 && ocrTok.first() == targetTok.first() && dist <= 2
    }
}
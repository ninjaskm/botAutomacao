package com.matheus.bot

class HeroTarget(val spec: SlotHeroSpec) {
    val subTokens: List<String> = HeroMatching.tokenizeHeroText(spec.subName)
    val mainTokens: List<String> = HeroMatching.tokenizeHeroText(spec.mainName)
    val isEmpty: Boolean get() = subTokens.isEmpty() && mainTokens.isEmpty()
}

object HeroMatching {
    fun tokenizeHeroText(text: String): List<String> =
        OcrWord.normalizeText(text)
            .replace(Regex("[^A-Z0-9 ]"), " ")
            .split(' ')
            .filter { it.length >= 3 && it.any { ch -> ch.isLetter() } }

    fun sameToken(a: String, b: String): Boolean {
        if (a == b) return true
        val minLen = minOf(a.length, b.length)
        val maxLen = maxOf(a.length, b.length)
        if (minLen < 4 || (maxLen - minLen) > 2) return false
        val dist = FuzzyText.editDistance(a, b)
        if (dist <= 1) return true
        return minLen >= 5 && a.first() == b.first() && dist <= 2
    }

    fun tokensMatch(cardTokens: List<String>, targetTokens: List<String>): Boolean {
        if (targetTokens.isEmpty()) return true
        if (cardTokens.isEmpty()) return false
        return targetTokens.all { t -> cardTokens.any { c -> sameToken(c, t) } }
    }

    fun matchScore(card: RosterCardInfo, target: HeroTarget): Int? {
        if (target.isEmpty) return null
        val cardSub = tokenizeHeroText(card.subName)
        val cardMain = tokenizeHeroText(card.name)
        val cardAll = cardSub + cardMain
        if (cardAll.isEmpty()) return null

        if (target.mainTokens.isNotEmpty() && !tokensMatch(cardMain, target.mainTokens) && !tokensMatch(cardAll, target.mainTokens)) {
            return null
        }

        if (target.subTokens.isEmpty()) {
            if (cardSub.isNotEmpty()) return null
            return cardMain.count { c -> target.mainTokens.none { t -> sameToken(c, t) } }
        }

        val subMatched = tokensMatch(cardSub, target.subTokens) || tokensMatch(cardAll, target.subTokens)
        if (!subMatched) {
            if (cardSub.isEmpty() && target.mainTokens.isNotEmpty() && tokensMatch(cardMain, target.mainTokens)) {
                return 10 + cardMain.count { c -> target.mainTokens.none { t -> sameToken(c, t) } }
            }
            return null
        }

        val extraSub = cardSub.count { c -> target.subTokens.none { t -> sameToken(c, t) } }
        val extraMain = cardMain.count { c -> target.mainTokens.none { t -> sameToken(c, t) } }
        return extraSub + extraMain
    }

    fun coversTarget(placedText: String, target: HeroTarget): Boolean {
        if (target.isEmpty) return false
        val placed = tokenizeHeroText(placedText)
        if (placed.isEmpty()) return false
        val needed = target.subTokens + target.mainTokens
        return needed.all { t -> placed.any { p -> sameToken(p, t) } }
    }
}
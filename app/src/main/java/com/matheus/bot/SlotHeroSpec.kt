package com.matheus.bot

data class SlotHeroSpec(
    val subName: String = "",
    val mainName: String = ""
) {
    val isBlank: Boolean get() = subName.isBlank() && mainName.isBlank()

    fun encode(): String {
        val sub = subName.replace("|", " ").replace("::", " ").trim()
        val main = mainName.replace("|", " ").replace("::", " ").trim()
        return if (sub.isBlank() && main.isBlank()) "" else "$sub::$main"
    }

    fun normalized(): SlotHeroSpec = SlotHeroSpec(
        subName = OcrWord.normalizeText(subName),
        mainName = OcrWord.normalizeText(mainName)
    )

    companion object {
        fun decode(raw: String): SlotHeroSpec {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return SlotHeroSpec()
            return if (trimmed.contains("::")) {
                val idx = trimmed.indexOf("::")
                SlotHeroSpec(
                    subName = trimmed.substring(0, idx).trim(),
                    mainName = trimmed.substring(idx + 2).trim()
                )
            } else {
                SlotHeroSpec(subName = "", mainName = trimmed)
            }
        }
    }
}
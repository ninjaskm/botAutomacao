package com.matheus.bot

import java.text.Normalizer

data class OcrWord(
    val rawText: String,
    val bounds: NormRect
) {
    val normalized: String = normalizeText(rawText)

    companion object {
        fun normalizeText(input: String): String {
            val noAccents = Normalizer.normalize(input, Normalizer.Form.NFD)
                .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
            return noAccents.uppercase().trim()
        }
    }
}
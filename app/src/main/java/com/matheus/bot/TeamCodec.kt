package com.matheus.bot

object TeamCodec {
    fun splitSpecs(raw: String): List<SlotHeroSpec> {
        val parts = raw.split("|", ",", "\n").map { it.trim() }
        return List(3) { SlotHeroSpec.decode(parts.getOrNull(it).orEmpty()) }
    }

    fun encodeSpecs(specs: List<SlotHeroSpec>): String =
        List(3) { specs.getOrNull(it)?.encode().orEmpty() }.joinToString("|")

    fun joinSlots(raw: String, default: String): String {
        val specs = splitSpecs(raw)
        return if (specs.all { it.isBlank }) default else encodeSpecs(specs)
    }

    fun splitGearSlots(raw: String): List<List<String>> {
        val slotBlocks = raw.split("|")
        return List(3) { slotIdx ->
            val items = slotBlocks.getOrNull(slotIdx).orEmpty().split(";")
            List(3) { gearIdx -> items.getOrNull(gearIdx).orEmpty().trim() }
        }
    }

    fun encodeGearSlots(slots: List<List<String>>): String =
        List(3) { s ->
            List(3) { g ->
                slots.getOrNull(s)?.getOrNull(g).orEmpty().replace("|", " ").replace(";", " ").trim()
            }.joinToString(";")
        }.joinToString("|")
}
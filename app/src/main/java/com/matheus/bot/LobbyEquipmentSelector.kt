package com.matheus.bot

object LobbyEquipmentSelector {
    val LOBBY_CARD_X = listOf(0.130f, 0.285f, 0.440f)
    const val LOBBY_CARD_Y = 0.480f

    fun nextActionIfNeeded(screen: ScreenSnapshot, state: BotRuntimeState, config: BotConfig): ScreenAction? {
        if (!state.needsEquipmentCheckInCycle || state.pendingEquipmentSlots.isEmpty()) return null

        // A tela de detalhes demora ~2-4 s para abrir depois do toque.
        // Antes o bot so esperava 750 ms e ja tocava no proximo slot,
        // pingando de slot em slot (toque no 1o, toque no 2o, toque no
        // 1o de novo) ate a tela abrir. Agora espera ate 4 s.
        if ((screen.timestampMs - state.lastMenuTapAtMs) < 4000L &&
            state.lastMenuTapLabel?.startsWith("OPEN_LOBBY_SLOT_") == true
        ) {
            return ScreenAction.Wait("Aguardando abrir detalhes do personagem", delayMs = 250L)
        }

        // Esquerda para direita, sempre: o proximo e o menor indice
        // pendente. O MORTO/VAZIO nao pula mais ninguem: a leitura erra
        // (heroi vermelho vira MORTO, nome sem OCR vira VAZIO) e o
        // personagem ia lutar sem equipamento. Conferir e visitando.
        // Antes o slot ativo ia primeiro e o bot visitava fora de ordem
        // (3o, depois 1o), e o 2o era pulado pela leitura errada.
        val pending = state.pendingEquipmentSlots.sorted()

        // Slot travado: tocou e a tela de detalhes nao abriu em 4 s
        // a 7 s. Nao martela ele de novo agora; se for o unico que
        // resta, lutar.
        val stuckSlot = state.lastMenuTapLabel
            ?.takeIf { it.startsWith("OPEN_LOBBY_SLOT_") }
            ?.removePrefix("OPEN_LOBBY_SLOT_")?.toIntOrNull()
            ?.takeIf { (screen.timestampMs - state.lastMenuTapAtMs) in 4000L..7000L }

        val nextSlot = pending.firstOrNull { it != stuckSlot } ?: return null

        val targetX = LOBBY_CARD_X.getOrElse(nextSlot) { 0.130f }
        val targetY = screen.findWord("LUTAR", "REPETIR", xRange = 0.45f..0.78f, yRange = 0.30f..0.65f)
            ?.let { (it.bounds.centerY + 0.01f).coerceIn(0.42f, 0.56f) }
            ?: LOBBY_CARD_Y

        return ScreenAction.Tap(
            point = NormPoint(targetX, targetY),
            label = "OPEN_LOBBY_SLOT_$nextSlot",
            reason = "Abrir detalhes do personagem ${nextSlot + 1} para equipar",
            postDelayMs = 1500L
        )
    }
}

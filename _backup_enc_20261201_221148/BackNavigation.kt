package com.matheus.bot

/**
 * RF-14 + Decisão A2:
 * Volta apenas usando botões visíveis dentro do jogo (nunca ação global Voltar do Android).
 */
object BackNavigation {
    private val IN_GAME_BACK_KEYWORDS = arrayOf("FECHAR", "VOLTAR", "CANCELAR")

    fun findBackAction(screen: ScreenSnapshot): ScreenAction? {
        val btn = screen.findWord(*IN_GAME_BACK_KEYWORDS, yRange = 0.0f..1.0f) ?: return null
        return ScreenAction.Tap(
            point = NormPoint(btn.bounds.centerX, btn.bounds.centerY),
            label = "BACK_${btn.normalized}",
            reason = "Voltar pelo botão visível no jogo (${btn.normalized})"
        )
    }
}

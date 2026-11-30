package com.matheus.bot.screens

import com.matheus.bot.*

class EquipmentScreen : ScreenModule {
    override val id: Sc = Sc.EQUIPAMENTO

    companion object {
        val GEAR_ITEM_X = listOf(0.10f, 0.22f, 0.34f, 0.46f, 0.58f, 0.70f, 0.82f)
        const val GEAR_ROW_Y = 0.73f
    }

    override fun matches(screen: ScreenSnapshot): Boolean {
        return screen.hasWord("PONTUACAO", xRange = 0.70f..0.90f, yRange = 0.24f..0.42f) ||
            screen.hasWord("ESTRELA MAIS ALTA", yRange = 0.48f..0.58f)
    }

    override fun decide(screen: ScreenSnapshot, state: BotRuntimeState, config: BotConfig): ScreenAction {
        if (screen.emptySlotsCount == 0 && state.sweepPhaseStartedAtMs > 0L) {
            return BackNavigation.findBackAction(screen)
                ?: ScreenAction.Tap(NormPoint(0.14f, 0.95f), "BACK_VOLTAR", "Equipamentos completos; voltar")
        }

        val valid = config.validated()
        val phaseMs = valid.equipmentPhaseSec * 1000L
        val elapsedInPhase = if (state.sweepPhaseStartedAtMs > 0L) {
            screen.timestampMs - state.sweepPhaseStartedAtMs
        } else {
            0L
        }

        val shouldSweep = (screen.timestampMs / 650L) % 4L == 3L || elapsedInPhase >= phaseMs
        if (shouldSweep) {
            val forward = if (elapsedInPhase >= phaseMs) !state.sweepDirectionForward else state.sweepDirectionForward
            val startX = if (forward) 0.80f else 0.14f
            val endX = if (forward) 0.14f else 0.80f
            return ScreenAction.Swipe(
                start = NormPoint(startX, GEAR_ROW_Y),
                end = NormPoint(endX, GEAR_ROW_Y),
                durationMs = 260L,
                reason = "Varrer lista de equipamentos (${if (forward) "avançar" else "inverter sentido"})"
            )
        }

        val slotIndex = ((screen.timestampMs / 650L) % GEAR_ITEM_X.size).toInt()
        return ScreenAction.Tap(
            point = NormPoint(GEAR_ITEM_X[slotIndex], GEAR_ROW_Y),
            label = "EQUIP_GEAR_$slotIndex",
            reason = "Equipar item disponível no slot $slotIndex"
        )
    }
}

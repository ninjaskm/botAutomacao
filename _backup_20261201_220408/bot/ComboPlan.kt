package com.matheus.bot

import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

data class ComboCyclePlan(
    val swipesInCycle: Int,
    val swipeDurationMs: Long,
    val intervalBetweenStartsMs: Long,
    val cycleTotalMs: Long
) {
    val totalActiveSpanMs: Long
        get() = if (swipesInCycle <= 1) swipeDurationMs
        else (swipesInCycle - 1) * intervalBetweenStartsMs + swipeDurationMs
}

object ComboPlan {

    /**
     * RN-04 da SPEC-003:
     * Calcula quantidade e intervalo de arrastos garantindo término dentro de `comboCycleMs`.
     */
    fun calculate(config: BotConfig): ComboCyclePlan {
        val valid = config.validated()
        val cycle = valid.comboCycleMs.toLong()
        val duration = valid.comboSwipeDurationMs.toLong()
        val requestedSwipes = valid.comboSwipesPerCycle
        val requestedInterval = valid.comboSwipeIntervalMs.toLong()

        val maxPossibleSwipes = max(1, (cycle / duration).toInt())
        val swipes = min(requestedSwipes, maxPossibleSwipes)

        val interval = if (swipes <= 1) {
            0L
        } else {
            val maxAllowedInterval = (cycle - duration) / (swipes - 1)
            max(duration, min(requestedInterval, maxAllowedInterval))
        }

        return ComboCyclePlan(
            swipesInCycle = swipes,
            swipeDurationMs = duration,
            intervalBetweenStartsMs = interval,
            cycleTotalMs = cycle
        )
    }

    /** Geometria proporcional direita -> esquerda (RN-04). */
    fun nextSwipeGeometry(random: Random = Random.Default): Pair<NormPoint, NormPoint> {
        val y = 0.40f + random.nextFloat() * 0.30f
        val x1 = 0.72f + random.nextFloat() * 0.08f
        val distance = (0.28f + random.nextFloat() * 0.08f) * 0.8f
        val x2 = (x1 - distance).coerceAtLeast(0.05f)
        return NormPoint(x1, y) to NormPoint(x2, y)
    }
}

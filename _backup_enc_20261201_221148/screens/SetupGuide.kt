package com.matheus.bot.screens

enum class MissingPermissionStep {
    OVERLAY,
    ACCESSIBILITY,
    SCREEN_CAPTURE,
    ALL_READY
}

object SetupGuide {
    fun nextMissingStep(
        canDrawOverlays: Boolean,
        isAccessibilityEnabled: Boolean,
        hasMediaProjection: Boolean
    ): MissingPermissionStep {
        return when {
            !canDrawOverlays -> MissingPermissionStep.OVERLAY
            !isAccessibilityEnabled -> MissingPermissionStep.ACCESSIBILITY
            !hasMediaProjection -> MissingPermissionStep.SCREEN_CAPTURE
            else -> MissingPermissionStep.ALL_READY
        }
    }
}

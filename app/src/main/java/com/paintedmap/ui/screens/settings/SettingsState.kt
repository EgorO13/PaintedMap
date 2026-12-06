package com.paintedmap.ui.screens.settings

import com.paintedmap.domain.model.AppSettings
import com.paintedmap.domain.model.AppThemeMode

data class SettingsUiState(
    val settings: AppSettings = AppSettings(),
    val fillPalette: List<Long> = listOf(0xFF91F1FF, 0xFFFFD6FC, 0xFFF21000, 0xFF72BCFF, 0xFF316300),
    val circuitPalette: List<Long> = listOf(0xFF000000, 0xFFFFFFFF, 0xFFF21000, 0xFF72BCFF, 0xFFFAE500)
)

sealed interface SettingsAction {
    data class ThemeSelected(val mode: AppThemeMode) : SettingsAction
    data class FillColorSelected(val colorArgb: Long) : SettingsAction
    data class CircuitColorSelected(val colorArgb: Long) : SettingsAction
    data object LogoutClicked : SettingsAction
}
package com.paintedmap.ui.screens.settings

import com.paintedmap.domain.model.AppSettings
import com.paintedmap.domain.model.AppThemeMode

data class SettingsUiState(
    val settings: AppSettings = AppSettings(),
    val fillPalette: List<Long> = listOf(0xFF1976D2, 0xFF2E7D32, 0xFF6A1B9A, 0xFFEF6C00, 0xFF00838F),
    val circuitPalette: List<Long> = listOf(0xFFD32F2F, 0xFFFBC02D, 0xFF00E676, 0xFFE040FB, 0xFFFFFFFF)
)

sealed interface SettingsAction {
    data class ThemeSelected(val mode: AppThemeMode) : SettingsAction
    data class FillColorSelected(val colorArgb: Long) : SettingsAction
    data class CircuitColorSelected(val colorArgb: Long) : SettingsAction
    data object LogoutClicked : SettingsAction
}
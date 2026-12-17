package com.paintedmap.domain.model

enum class AppThemeMode {
    SYSTEM,
    LIGHT,
    DARK
}

data class AppSettings(
    val themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    val mapFillColorArgb: Long = 0xFF1976D2,
    val mapCircuitColorArgb: Long = 0xFFD32F2F
)

data class CachedData<T>(
    val data: T,
    val isStale: Boolean,
    val isOffline: Boolean
)

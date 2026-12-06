package com.paintedmap.domain.model

enum class AppThemeMode {
    SYSTEM,
    LIGHT,
    DARK
}

data class AppSettings(
    val themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    val mapFillColorArgb: Long = 0xFF91F1FF,
    val mapCircuitColorArgb: Long = 0xFF000000
)

data class CachedData<T>(
    val data: T,
    val isStale: Boolean,
    val isOffline: Boolean
)

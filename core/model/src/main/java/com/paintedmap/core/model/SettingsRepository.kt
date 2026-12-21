package com.paintedmap.core.model

import kotlinx.coroutines.flow.Flow

interface SettingsRepository {
    val settings: Flow<AppSettings>
    suspend fun setThemeMode(mode: AppThemeMode)
    suspend fun setMapFillColor(colorArgb: Long)
    suspend fun setMapCircuitColor(colorArgb: Long)
    suspend fun getLastSyncTime(key: String): Long
    suspend fun setLastSyncTime(key: String, timestamp: Long)
    suspend fun clearAll()
}
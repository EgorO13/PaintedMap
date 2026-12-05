package com.paintedmap.domain.repository

import com.paintedmap.domain.model.AppSettings
import com.paintedmap.domain.model.AppThemeMode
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

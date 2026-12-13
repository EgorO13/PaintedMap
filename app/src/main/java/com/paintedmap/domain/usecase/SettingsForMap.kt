package com.paintedmap.domain.usecase

import com.paintedmap.core.model.AppSettings
import com.paintedmap.core.model.SettingsRepository
import com.paintedmap.domain.model.CachedData
import com.paintedmap.domain.repository.UserRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import javax.inject.Inject

data class MapData(
    val visitedRegions: CachedData<Set<String>>,
    val settings: AppSettings
)

class SettingsForMapUseCase @Inject constructor(
    private val userRepository: UserRepository,
    private val settingsRepository: SettingsRepository
) {
    operator fun invoke(userId: Int): Flow<MapData> = combine(
        userRepository.observeUserRegions(userId),
        settingsRepository.settings
    ) { cachedRegions, appSettings ->
        MapData(
            visitedRegions = cachedRegions,
            settings = appSettings
        )
    }
}
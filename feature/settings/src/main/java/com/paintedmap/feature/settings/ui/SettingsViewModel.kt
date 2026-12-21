package com.paintedmap.feature.settings.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.paintedmap.core.model.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository
) : ViewModel() {

    val uiState: StateFlow<SettingsUiState> = settingsRepository.settings
        .map { SettingsUiState(settings = it) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = SettingsUiState()
        )

    fun onAction(action: SettingsAction) {
        when (action) {
            is SettingsAction.ThemeSelected -> {
                if (uiState.value.settings.themeMode != action.mode) {
                    viewModelScope.launch {
                        settingsRepository.setThemeMode(action.mode)
                    }
                }
            }
            is SettingsAction.FillColorSelected -> {
                viewModelScope.launch {
                    settingsRepository.setMapFillColor(action.colorArgb)
                }
            }
            is SettingsAction.CircuitColorSelected -> {
                viewModelScope.launch {
                    settingsRepository.setMapCircuitColor(action.colorArgb)
                }
            }
        }
    }
}
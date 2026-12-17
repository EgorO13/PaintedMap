package com.paintedmap.ui.screens.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.paintedmap.domain.repository.SettingsRepository
import com.paintedmap.domain.repository.UserRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SettingsViewModel(
    private val settingsRepository: SettingsRepository,
    private val userRepository: UserRepository,
    private val onLogoutSuccess: () -> Unit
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
            SettingsAction.LogoutClicked -> {
                viewModelScope.launch {
                    userRepository.clearCache()
                    settingsRepository.clearAll()
                    onLogoutSuccess()
                }
            }
        }
    }
}
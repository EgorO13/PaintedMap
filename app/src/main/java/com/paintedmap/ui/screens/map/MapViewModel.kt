package com.paintedmap.ui.screens.map

import android.net.Uri
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.paintedmap.data.RegionEntry
import com.paintedmap.data.RussiaRegions
import com.paintedmap.domain.repository.UserRepository
import com.paintedmap.domain.usecase.MapData
import com.paintedmap.domain.usecase.SettingsForMapUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import jakarta.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@HiltViewModel
class MapViewModel @Inject constructor(
    private val userRepository: UserRepository,
    settingsForMapUseCase: SettingsForMapUseCase
) : ViewModel() {
    private val showRegions = MutableStateFlow(false)
    private val showRegionCircuit = MutableStateFlow<RegionEntry?>(null)
    private val addRegion = MutableStateFlow<RegionEntry?>(null)
    private val showDialog = MutableStateFlow(false)
    private val searchQuery = MutableStateFlow("")
    private val selectedPhotoUri = MutableStateFlow<Uri?>(null)
    private var circuitJob: Job? = null

    init {
        viewModelScope.launch {
            userRepository.syncPendingOperations()
            userRepository.refreshUserRegions(userId = 1)
        }
    }

    val uiState: StateFlow<MapUiState> = combine(
        showRegions,
        showRegionCircuit,
        searchQuery,
        showDialog,
        addRegion,
        selectedPhotoUri,
        settingsForMapUseCase(userId = 1),
        userRepository.observeUserRegionPhotos(userId = 1)
    ) { params ->
        val showRegs = params[0] as Boolean
        val circuitReg = params[1] as RegionEntry?
        val query = params[2] as String
        val dialog = params[3] as Boolean
        val selRegion = params[4] as RegionEntry?
        val photoUri = params[5] as Uri?
        val mapData = params[6] as MapData
        val photosMap = params[7] as Map<String, String>

        val cachedRegions = mapData.visitedRegions
        val appSettings = mapData.settings

        val regions = RussiaRegions.filter { it.id in cachedRegions.data }.toSet()
        val filtered = RussiaRegions.filter {
            it.name.contains(query, ignoreCase = true) || it.id.contains(query)
        }
        val finalRegionsState = if (filtered.isEmpty()) {
            RegionsListState.EmptySearch
        } else {
            RegionsListState.Content(filtered)
        }

        MapUiState(
            showRegions = showRegs,
            selectedRegionForCircuit = circuitReg,
            search = query,
            regionsState = finalRegionsState,
            userRegionsCount = regions.size,
            userRegionsSet = regions,
            showAddRegionDialog = dialog,
            selectedRegionForAdd = selRegion,
            selectedPhotoUri = photoUri,
            regionPhotos = photosMap,
            isStale = cachedRegions.isStale,
            isOffline = cachedRegions.isOffline,
            fillColor = Color(appSettings.mapFillColorArgb),
            circuitColor = Color(appSettings.mapCircuitColorArgb)
        )
    }
        .distinctUntilChanged()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = MapUiState()
        )


    fun onAction(action: MapAction) {
        when (action) {
            MapAction.AddRegionButtonClicked -> showRegions.update { !it }
            is MapAction.SearchRegionChanged -> searchQuery.value = action.search
            is MapAction.CircuitRegionClicked -> {
                circuitJob?.cancel()
                circuitJob = viewModelScope.launch {
                    showRegionCircuit.value = action.region
                    delay(3000L)
                    showRegionCircuit.value = null
                }
            }
            is MapAction.AddRegionClicked -> {
                addRegion.value = action.region
                showDialog.value = true
            }
            is MapAction.PhotoSelected -> {
                if (action.uri != null) {
                    selectedPhotoUri.value = action.uri
                }
            }
            MapAction.ClearSelectedPhoto -> {
                selectedPhotoUri.value = null
            }
            MapAction.DismissDialog -> {
                showDialog.value = false
                addRegion.value = null
                selectedPhotoUri.value = null
            }
            is MapAction.ConfirmDialog -> {
                val photoToSave = selectedPhotoUri.value
                viewModelScope.launch {
                    userRepository.addUserRegion(
                        userId = 1,
                        regionId = action.region.id,
                        photoUri = photoToSave
                    )
                    selectedPhotoUri.value = null
                    showDialog.value = false
                    addRegion.value = null
                }
            }
        }
    }
}
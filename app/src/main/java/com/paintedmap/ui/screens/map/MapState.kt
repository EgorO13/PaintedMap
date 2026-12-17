package com.paintedmap.ui.screens.map

import android.net.Uri
import androidx.compose.ui.graphics.Color
import com.paintedmap.data.RegionEntry
import com.paintedmap.data.RussiaRegions

sealed interface RegionsListState {
    data class Content(val list: List<RegionEntry>) : RegionsListState
    data object EmptySearch : RegionsListState
}

data class MapUiState(
    val showRegions: Boolean = false,
    val selectedRegionForCircuit: RegionEntry? = null,
    val search: String = "",
    val regionsState: RegionsListState = RegionsListState.Content(RussiaRegions),
    val userRegionsCount: Int = 0,
    val allRegionsCount: Int = RussiaRegions.size,
    val userRegionsSet: Set<RegionEntry> = emptySet(),
    val showAddRegionDialog: Boolean = false,
    val selectedRegionForAdd: RegionEntry? = null,
    val regionPhotos: Map<String, String> = emptyMap(),
    val selectedPhotoUri: Uri? = null,
    val isStale: Boolean = false,
    val isOffline: Boolean = false,
    val fillColor: Color = Color(0xFF1976D2),
    val circuitColor: Color = Color(0xFFD32F2F)
)

sealed interface MapAction {
    data object AddRegionButtonClicked : MapAction
    data class SearchRegionChanged(val search: String) : MapAction
    data class AddRegionClicked(val region: RegionEntry) : MapAction
    data class CircuitRegionClicked(val region: RegionEntry) : MapAction
    data class PhotoSelected(val uri: Uri?) : MapAction
    data object ClearSelectedPhoto : MapAction
    data object DismissDialog : MapAction
    data class ConfirmDialog(val region: RegionEntry) : MapAction
}
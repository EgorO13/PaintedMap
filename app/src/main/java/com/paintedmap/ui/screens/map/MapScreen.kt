package com.paintedmap.ui.screens.map

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.paintedmap.data.RussiaMap
import com.paintedmap.ui.components.AddRegionBar
import com.paintedmap.ui.components.AddRegionDialog
import com.paintedmap.ui.components.StatisticsContent
import com.paintedmap.core.ui.Dimens
import com.paintedmap.core.ui.GlassPanel

@Composable
fun MapScreenContainer(
    innerPadding: PaddingValues,
    viewModel: MapViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    MapScreen(
        innerPadding = innerPadding,
        state = state,
        onAction = viewModel::onAction
    )
}

@Composable
fun MapScreen(
    innerPadding: PaddingValues,
    state: MapUiState,
    onAction: (MapAction) -> Unit
) {
    val photoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        onAction(MapAction.PhotoSelected(uri))
    }

    Box(modifier = Modifier.fillMaxSize()) {
        RussiaMap(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.45f)
                .padding(horizontal = Dimens.sm),
            visitedRegions = state.userRegionsSet,
            regionPhotos = state.regionPhotos,
            circuitedRegion = state.selectedRegionForCircuit,
            fillColor = state.fillColor,
            circuitColor = state.circuitColor
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = innerPadding.calculateBottomPadding() + Dimens.sm)
        ) {
            Spacer(modifier = Modifier.weight(1f))
            GlassPanel(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Dimens.sm)
                    .height(
                        if (state.showRegions) Dimens.mapGlassHeight * 1.5f
                        else Dimens.mapGlassHeight
                    ),
                shape = MaterialTheme.shapes.medium,
            ) {
                if (!state.showRegions) {
                    StatisticsContent(
                        now = state.userRegionsCount,
                        total = state.allRegionsCount,
                        onAction = onAction
                    )
                } else {
                    Column(modifier = Modifier.fillMaxSize()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(32.dp)
                                .clickable { onAction(MapAction.AddRegionButtonClicked) },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.KeyboardArrowDown,
                                contentDescription = "Arrow",
                                tint = MaterialTheme.colorScheme.onSurface
                            )
                        }

                        Box(modifier = Modifier.weight(1f)) {
                            AddRegionBar(
                                searchQuery = state.search,
                                onSearchChange = { text ->
                                    onAction(MapAction.SearchRegionChanged(text))
                                },
                                state = state,
                                onAction = onAction
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(Dimens.sm))

            if (state.showAddRegionDialog && state.selectedRegionForAdd != null) {
                AddRegionDialog(
                    region = state.selectedRegionForAdd,
                    selectedPhotoUri = state.selectedPhotoUri,
                    onPickPhotoClick = {
                        photoLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    onClearPhotoClick = {
                        onAction(MapAction.ClearSelectedPhoto)
                    },
                    onDismiss = { onAction(MapAction.DismissDialog) },
                    onConfirm = { onAction(MapAction.ConfirmDialog(state.selectedRegionForAdd)) }
                )
            }
        }
    }
}
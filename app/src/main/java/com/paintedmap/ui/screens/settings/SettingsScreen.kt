package com.paintedmap.ui.screens.settings

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.paintedmap.domain.model.AppThemeMode
import com.paintedmap.domain.repository.SettingsRepository
import com.paintedmap.domain.repository.UserRepository
import com.paintedmap.ui.components.GlassPanel
import com.paintedmap.ui.theme.Dimens
import com.paintedmap.ui.theme.onSurfaceDark
import com.paintedmap.ui.theme.onSurfaceLight
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
fun SettingsScreenContainer(
    innerPadding: PaddingValues,
    settingsRepository: SettingsRepository,
    userRepository: UserRepository,
    onLogout: () -> Unit
) {
    val viewModel: SettingsViewModel = viewModel(
        factory = viewModelFactory {
            initializer {
                SettingsViewModel(
                    settingsRepository = settingsRepository,
                    userRepository = userRepository,
                    onLogoutSuccess = onLogout
                )
            }
        }
    )

    val state by viewModel.uiState.collectAsStateWithLifecycle()

    SettingsScreen(
        innerPadding = innerPadding,
        state = state,
        onAction = viewModel::onAction
    )
}

@Composable
fun SettingsScreen(
    innerPadding: PaddingValues,
    state: SettingsUiState,
    onAction: (SettingsAction) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(
                start = Dimens.md,
                end = Dimens.md,
                top = Dimens.md,
                bottom = innerPadding.calculateBottomPadding() + Dimens.md
            ),
        verticalArrangement = Arrangement.spacedBy(Dimens.md)
    ) {
        GlassPanel(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.medium
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(Dimens.md),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "Тема приложения",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.align(Alignment.Start)
                )
                Spacer(modifier = Modifier.height(Dimens.sm))
                ThemeGlobeSelector(
                    selectedMode = state.settings.themeMode,
                    onModeSelected = { onAction(SettingsAction.ThemeSelected(it)) },
                    modifier = Modifier.size(190.dp)
                )
            }
        }

        GlassPanel(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.medium
        ) {
            Column(modifier = Modifier.padding(Dimens.md)) {
                Text(
                    text = "Цвет заливки регионов",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(Dimens.sm))
                Row(horizontalArrangement = Arrangement.spacedBy(Dimens.md)) {
                    state.fillPalette.forEach { colorArgb ->
                        val selected = state.settings.mapFillColorArgb == colorArgb
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(Color(colorArgb))
                                .border(
                                    width = if (selected) 3.dp else 1.dp,
                                    color = if (selected) MaterialTheme.colorScheme.onSurface else Color.Transparent,
                                    shape = CircleShape
                                )
                                .clickable {
                                    onAction(SettingsAction.FillColorSelected(colorArgb))
                                }
                        )
                    }
                }
            }
        }

        GlassPanel(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.medium
        ) {
            Column(modifier = Modifier.padding(Dimens.md)) {
                Text(
                    text = "Цвет подсветки контура",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(Dimens.sm))
                Row(horizontalArrangement = Arrangement.spacedBy(Dimens.md)) {
                    state.circuitPalette.forEach { colorArgb ->
                        val selected = state.settings.mapCircuitColorArgb == colorArgb
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(Color(colorArgb))
                                .border(
                                    width = if (selected) 3.dp else 1.dp,
                                    color = if (selected) MaterialTheme.colorScheme.onSurface else Color.Gray,
                                    shape = CircleShape
                                )
                                .clickable {
                                    onAction(SettingsAction.CircuitColorSelected(colorArgb))
                                }
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.weight(1f))

        GlassPanel(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .clickable { onAction(SettingsAction.LogoutClicked) },
            color = MaterialTheme.colorScheme.error,
            shape = MaterialTheme.shapes.medium
        ) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Выйти из аккаунта",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onError
                )
            }
        }
    }
}

private data class ThemeSector(
    val mode: AppThemeMode,
    val label: String,
    val centerDeg: Float,
    val fillColor: Color,
    val textColor: Color
)

@Composable
private fun ThemeGlobeSelector(
    selectedMode: AppThemeMode,
    onModeSelected: (AppThemeMode) -> Unit,
    modifier: Modifier = Modifier
) {
    val sectors = remember {
        listOf(
            ThemeSector(
                mode = AppThemeMode.DARK,
                label = "Тёмная",
                centerDeg = 0f,
                fillColor = Color(0xFF192338),
                textColor = onSurfaceDark
            ),
            ThemeSector(
                mode = AppThemeMode.LIGHT,
                label = "Светлая",
                centerDeg = 120f,
                fillColor = Color(0xFFD9E1F1),
                textColor = onSurfaceLight
            ),
            ThemeSector(
                mode = AppThemeMode.SYSTEM,
                label = "Системная",
                centerDeg = 240f,
                fillColor = Color(0xFF31487A),
                textColor = Color(0xFFFFFFFF)
            )
        )
    }

    fun targetAngleFor(mode: AppThemeMode): Float = when (mode) {
        AppThemeMode.DARK -> 0f
        AppThemeMode.LIGHT -> 120f
        AppThemeMode.SYSTEM -> 240f
    }

    val rotationAnim = remember { Animatable(targetAngleFor(selectedMode)) }
    val scope = rememberCoroutineScope()
    val textMeasurer = rememberTextMeasurer()
    val labelBaseStyle = MaterialTheme.typography.titleMedium

    LaunchedEffect(selectedMode) {
        val normalized = ((rotationAnim.value % 360f) + 360f) % 360f
        val target = targetAngleFor(selectedMode)
        var diff = target - normalized
        if (diff > 180f) diff -= 360f
        if (diff < -180f) diff += 360f
        if (abs(diff) > 0.5f) {
            rotationAnim.animateTo(
                targetValue = rotationAnim.value + diff,
                animationSpec = tween(durationMillis = 250)
            )
        }
    }

    Canvas(
        modifier = modifier
            .padding(8.dp)
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        scope.launch {
                            rotationAnim.snapTo(rotationAnim.value - dragAmount * 0.65f)
                        }
                    },
                    onDragEnd = {
                        val current = rotationAnim.value
                        val snappedTarget = (current / 120f).roundToInt() * 120f
                        val normalized = ((snappedTarget % 360f) + 360f) % 360f
                        val chosenMode = when (normalized.roundToInt()) {
                            120 -> AppThemeMode.LIGHT
                            240 -> AppThemeMode.SYSTEM
                            else -> AppThemeMode.DARK
                        }
                        scope.launch {
                            rotationAnim.animateTo(
                                targetValue = snappedTarget,
                                animationSpec = tween(durationMillis = 250)
                            )
                        }
                        onModeSelected(chosenMode)
                    }
                )
            }
    ) {
        val globeRadius = size.minDimension / 2f
        val globeCenterX = size.width / 2f
        val globeCenterY = size.height / 2f
        val spherePath = Path().apply {
            addOval(
                Rect(
                    left = globeCenterX - globeRadius,
                    top = globeCenterY - globeRadius,
                    right = globeCenterX + globeRadius,
                    bottom = globeCenterY + globeRadius
                )
            )
        }

        val currentAngle = rotationAnim.value
        val steps = 48

        clipPath(spherePath) {
            for (sector in sectors) {
                var relCenter = ((sector.centerDeg - currentAngle) % 360f + 360f) % 360f
                if (relCenter > 180f) relCenter -= 360f

                val rawStart = relCenter - 60f
                val rawEnd = relCenter + 60f
                val visibleStart = maxOf(rawStart, -90f)
                val visibleEnd = minOf(rawEnd, 90f)

                if (visibleStart < visibleEnd) {
                    val startSin = sin(Math.toRadians(visibleStart.toDouble())).toFloat()
                    val endSin = sin(Math.toRadians(visibleEnd.toDouble())).toFloat()
                    val path = Path()

                    for (i in 0..steps) {
                        val lat = -PI / 2.0 + PI * i / steps
                        val x = globeCenterX + globeRadius * cos(lat).toFloat() * startSin
                        val y = globeCenterY - globeRadius * sin(lat).toFloat()
                        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }

                    for (i in steps downTo 0) {
                        val lat = -PI / 2.0 + PI * i / steps
                        val x = globeCenterX + globeRadius * cos(lat).toFloat() * endSin
                        val y = globeCenterY - globeRadius * sin(lat).toFloat()
                        path.lineTo(x, y)
                    }

                    path.close()
                    drawPath(path = path, color = sector.fillColor)
                    drawPath(
                        path = path,
                        color = Color(0xFF0E1525),
                        style = Stroke(width = 2.5f)
                    )
                }
            }

            for (sector in sectors) {
                var relDeg = ((sector.centerDeg - currentAngle) % 360f + 360f) % 360f
                if (relDeg > 180f) relDeg -= 360f

                if (relDeg in -65f..65f) {
                    val rad = Math.toRadians(relDeg.toDouble())
                    val xOffset = globeRadius * 0.72f * sin(rad).toFloat()
                    val visibilityScale = cos(rad).toFloat().coerceIn(0f, 1f)

                    if (visibilityScale > 0.25f) {
                        val measured = textMeasurer.measure(
                            text = sector.label,
                            style = labelBaseStyle.copy(
                                color = sector.textColor.copy(alpha = visibilityScale),
                                fontSize = (labelBaseStyle.fontSize.value * (0.75f + 0.25f * visibilityScale)).sp
                            )
                        )
                        drawText(
                            textLayoutResult = measured,
                            topLeft = Offset(
                                x = globeCenterX + xOffset - measured.size.width / 2f,
                                y = globeCenterY - measured.size.height / 2f
                            )
                        )
                    }
                }
            }
        }
    }
}


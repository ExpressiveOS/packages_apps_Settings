/*
 * Copyright (C) 2026 AxionOS
 * SPDX-FileCopyrightText: 2026 The ExpressiveOS Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.settings.display

import android.content.Context
import android.os.Bundle
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.android.settings.R
import com.android.settings.search.BaseSearchIndexProvider
import com.android.settings.widget.scrollbar
import com.android.settingslib.search.SearchIndexable
import com.android.settingslib.search.SearchIndexableRaw
import com.android.settingslib.spa.framework.theme.settingsBackground
import com.android.settingslib.spa.framework.theme.settingsCardBackground
import kotlin.math.roundToInt
import kotlin.math.sin
import org.expressiveos.settings.fragments.miscellaneous.ExpressiveCorners
import org.expressiveos.settings.fragments.miscellaneous.ExpressiveGroup
import org.expressiveos.settings.fragments.miscellaneous.ExpressiveSwitchRow
import org.expressiveos.settings.fragments.miscellaneous.ExpressiveTheme
import org.expressiveos.settings.fragments.miscellaneous.rememberAnimatorsEnabled

@SearchIndexable
class VehicleMotionCuesSettings : Fragment() {

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        return ComposeView(requireContext()).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                ExpressiveTheme {
                    VehicleMotionCuesScreen()
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        activity?.title = getString(R.string.vehicle_motion_cues_title)
    }

    @Composable
    fun VehicleMotionCuesScreen() {
        val context = LocalContext.current
        val cr = context.contentResolver

        var cuesEnabled by remember {
            mutableStateOf(Settings.Secure.getInt(cr, "vehicle_motion_cues", 0) == 1)
        }

        var dotSize by remember {
            mutableFloatStateOf(
                Settings.Secure.getFloat(cr, "vehicle_motion_cues_dot_size", 10f)
                    .coerceIn(6f, 24f)
            )
        }

        var sensitivity by remember {
            mutableFloatStateOf(
                Settings.Secure.getFloat(cr, "vehicle_motion_cues_sensitivity", 15f)
                    .coerceIn(5f, 35f)
            )
        }

        var dotCount by remember {
            mutableIntStateOf(
                Settings.Secure.getInt(cr, "vehicle_motion_cues_dot_count", 14)
                    .coerceIn(6, 24)
            )
        }

        Scaffold(
            containerColor = MaterialTheme.colorScheme.settingsBackground,
        ) { paddingValues ->
            val listState = rememberLazyListState()
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
                    .scrollbar(listState.scrollIndicatorState, Orientation.Vertical),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(top = 16.dp, bottom = 32.dp)
            ) {
                item {
                    Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                        MotionCuesIllustration(cuesEnabled, dotSize, dotCount)
                    }
                }

                item {
                    ExpressiveGroup(title = "") {
                        item {
                            ExpressiveSwitchRow(
                                titleText = stringResource(R.string.vehicle_motion_cues_title),
                                summaryText = stringResource(R.string.vehicle_motion_cues_summary),
                                isChecked = cuesEnabled,
                                onChange = { newValue ->
                                    cuesEnabled = newValue
                                    Settings.Secure.putInt(
                                        cr,
                                        "vehicle_motion_cues",
                                        if (newValue) 1 else 0
                                    )
                                },
                            )
                        }
                        item {
                            MotionCuesSliderRow(
                                title = stringResource(R.string.vehicle_motion_cues_dot_size_title),
                                summary = stringResource(R.string.vehicle_motion_cues_dot_size_summary),
                                value = dotSize,
                                onValueChange = { dotSize = it },
                                onValueChangeFinished = {
                                    Settings.Secure.putFloat(cr, "vehicle_motion_cues_dot_size", dotSize)
                                },
                                valueRange = 6f..24f,
                                steps = 17,
                                displayValue = stringResource(
                                    R.string.vehicle_motion_cues_dot_size_value,
                                    dotSize.roundToInt(),
                                ),
                                enabled = cuesEnabled,
                                shape = ExpressiveCorners.middle,
                            )
                        }
                        item {
                            MotionCuesSliderRow(
                                title = stringResource(R.string.vehicle_motion_cues_sensitivity_title),
                                summary = stringResource(R.string.vehicle_motion_cues_sensitivity_summary),
                                value = sensitivity,
                                onValueChange = { sensitivity = it },
                                onValueChangeFinished = {
                                    Settings.Secure.putFloat(
                                        cr,
                                        "vehicle_motion_cues_sensitivity",
                                        sensitivity,
                                    )
                                },
                                valueRange = 5f..35f,
                                steps = 29,
                                displayValue = stringResource(
                                    R.string.vehicle_motion_cues_sensitivity_value,
                                    sensitivity.roundToInt(),
                                ),
                                enabled = cuesEnabled,
                                shape = ExpressiveCorners.middle,
                            )
                        }
                        item {
                            MotionCuesSliderRow(
                                title = stringResource(R.string.vehicle_motion_cues_dot_count_title),
                                summary = stringResource(R.string.vehicle_motion_cues_dot_count_summary),
                                value = dotCount.toFloat(),
                                onValueChange = {
                                    dotCount = (it.roundToInt() / 2 * 2).coerceIn(6, 24)
                                },
                                onValueChangeFinished = {
                                    Settings.Secure.putInt(
                                        cr,
                                        "vehicle_motion_cues_dot_count",
                                        dotCount,
                                    )
                                },
                                valueRange = 6f..24f,
                                steps = 8,
                                displayValue = pluralStringResource(
                                    R.plurals.vehicle_motion_cues_dot_count_value,
                                    dotCount,
                                    dotCount,
                                ),
                                enabled = cuesEnabled,
                                shape = ExpressiveCorners.last,
                            )
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun MotionCuesSliderRow(
        title: String,
        summary: String,
        value: Float,
        onValueChange: (Float) -> Unit,
        onValueChangeFinished: () -> Unit,
        valueRange: ClosedFloatingPointRange<Float>,
        steps: Int,
        displayValue: String,
        enabled: Boolean,
        shape: Shape,
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .alpha(if (enabled) 1f else 0.60f),
            shape = shape,
            color = MaterialTheme.colorScheme.settingsCardBackground,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f).padding(end = 8.dp),
                    )
                    Text(
                        text = displayValue,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = summary,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(6.dp))
                Slider(
                    value = value,
                    onValueChange = onValueChange,
                    onValueChangeFinished = onValueChangeFinished,
                    valueRange = valueRange,
                    steps = steps,
                    enabled = enabled,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .semantics {
                            stateDescription = displayValue
                        },
                )
            }
        }
    }

    @Composable
    fun MotionCuesIllustration(enabled: Boolean, dotSize: Float, dotCount: Int) {
        val lifecycleOwner = LocalLifecycleOwner.current
        var isResumed by remember(lifecycleOwner) {
            mutableStateOf(
                lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
            )
        }
        DisposableEffect(lifecycleOwner) {
            val observer = LifecycleEventObserver { _, _ ->
                isResumed = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
        }

        val animatorsEnabled = rememberAnimatorsEnabled()
        val shouldAnimate = enabled && animatorsEnabled && isResumed

        val tAngle = if (shouldAnimate) {
            val infiniteTransition = rememberInfiniteTransition(label = "cues_anim")
            infiniteTransition.animateFloat(
                initialValue = 0f,
                targetValue = 2f * Math.PI.toFloat(),
                animationSpec = infiniteRepeatable(
                    animation = tween(4000, easing = LinearEasing),
                    repeatMode = RepeatMode.Restart
                ),
                label = "angle_anim"
            ).value
        } else {
            0f
        }

        val dxOffset = if (shouldAnimate) sin(tAngle) * 15f else 0f
        val dyOffset = if (shouldAnimate) sin(tAngle * 2f) * 12f else 0f

        val bezelColor = MaterialTheme.colorScheme.outline
        val bezelBgColor = MaterialTheme.colorScheme.surfaceContainerHighest
        val dotColor = MaterialTheme.colorScheme.onSurface.copy(alpha = if (enabled) 0.72f else 0.32f)

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(340.dp)
                .padding(vertical = 12.dp)
                .clip(RoundedCornerShape(28.dp))
                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f))
                .border(
                    1.dp,
                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f),
                    RoundedCornerShape(28.dp)
                ),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .width(160.dp)
                    .height(280.dp)
                    .clip(RoundedCornerShape(32.dp))
                    .border(4.dp, bezelColor.copy(alpha = 0.85f), RoundedCornerShape(32.dp))
                    .background(bezelBgColor)
                    .padding(4.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(26.dp))
                ) {
                    WallpaperImage(modifier = Modifier.fillMaxSize())

                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val w = size.width
                        val h = size.height

                        val radius = (dotSize * 0.6f).dp.toPx()

                        val leftMarginPx = 16f.dp.toPx()
                        val topMarginPx = 48f.dp.toPx()
                        val bottomMarginPx = 48f.dp.toPx()
                        val usableHeight = h - topMarginPx - bottomMarginPx

                        val dotsPerSide = dotCount / 2
                        if (dotsPerSide > 0) {
                            val divisor = (dotsPerSide - 1).coerceAtLeast(1).toFloat()
                            for (i in 0 until dotsPerSide) {
                                val py = topMarginPx + usableHeight * (i / divisor)

                                val driftXLeft = if (shouldAnimate) sin(tAngle * 1.5f + i) * 6f.dp.toPx() else 0f
                                val driftYLeft = if (shouldAnimate) sin(tAngle * 1.0f + i * 1.5f) * 6f.dp.toPx() else 0f
                                drawCircle(
                                    color = dotColor,
                                    radius = radius,
                                    center = Offset(leftMarginPx + dxOffset + driftXLeft, py + dyOffset + driftYLeft)
                                )

                                val driftXRight = if (shouldAnimate) sin(tAngle * 1.5f + (i + dotsPerSide)) * 6f.dp.toPx() else 0f
                                val driftYRight = if (shouldAnimate) sin(tAngle * 1.0f + (i + dotsPerSide) * 1.5f) * 6f.dp.toPx() else 0f
                                drawCircle(
                                    color = dotColor,
                                    radius = radius,
                                    center = Offset((w - leftMarginPx) + dxOffset + driftXRight, py + dyOffset + driftYRight)
                                )
                            }
                        }
                    }

                    Box(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 8.dp)
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(bezelColor)
                    )
                }
            }
        }
    }

    @Composable
    fun WallpaperImage(modifier: Modifier = Modifier) {
        Box(
            modifier = modifier.background(
                Brush.verticalGradient(
                    listOf(
                        MaterialTheme.colorScheme.primaryContainer,
                        MaterialTheme.colorScheme.secondaryContainer,
                    )
                )
            )
        )
    }

    companion object {
        @JvmField
        val SEARCH_INDEX_DATA_PROVIDER: BaseSearchIndexProvider =
            object : BaseSearchIndexProvider() {
                override fun getRawDataToIndex(
                    context: Context,
                    enabled: Boolean,
                ): List<SearchIndexableRaw> {
                    val titleText = context.getString(R.string.vehicle_motion_cues_title)
                    return listOf(
                        SearchIndexableRaw(context).apply {
                            key = "vehicle_motion_cues_screen"
                            title = titleText
                            summaryOn = context.getString(R.string.vehicle_motion_cues_summary)
                            screenTitle = titleText
                        }
                    )
                }
            }
    }
}

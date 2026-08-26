/*
 * Copyright (C) 2025 The Android Open Source Project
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

package com.android.mechanics.compose.modifier

import androidx.annotation.VisibleForTesting
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ApproachLayoutModifierNode
import androidx.compose.ui.layout.ApproachMeasureScope
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DelegatingNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.util.fastCoerceAtLeast
import androidx.compose.ui.util.fastCoerceAtMost
import androidx.compose.ui.util.fastCoerceIn
import androidx.compose.ui.util.fastIsFinite
import com.android.mechanics.ManagedMotionValue
import com.android.mechanics.debug.DebugMotionValueNode
import com.android.mechanics.effects.VerticalTactileSurfaceRevealEffect
import com.android.mechanics.effects.VerticalTactileSurfaceRevealEffect.EffectKey.BottomEdgeEffect
import com.android.mechanics.effects.VerticalTactileSurfaceRevealEffect.EffectKey.TopEdgeEffect
import com.android.mechanics.spec.Mapping
import com.android.mechanics.spec.MotionSpec
import com.android.mechanics.spec.builder.MotionBuilderContext
import com.android.mechanics.spec.builder.spatialMotionSpec

/**
 * This component remains hidden until its target height meets a minimum threshold. At that point,
 * it reveals itself by animating its height from 0 to the current target height.
 */
fun Modifier.verticalTactileSurfaceReveal(
    effectSpec: VerticalTactileSurfaceRevealEffect = VerticalTactileSurfaceRevealDefaults.spec,
    overrideSpec: MotionBuilderContext.(lookAheadHeight: Float) -> MotionSpec? = { null },
    label: String? = null,
): Modifier =
    this then
        VerticalTactileSurfaceRevealElement(
            effectSpec = effectSpec,
            overrideSpec = overrideSpec,
            label = label,
            animatedValuesForTests = null,
        )

internal object VerticalTactileSurfaceRevealDefaults {
    val spec = VerticalTactileSurfaceRevealEffect()
}

@VisibleForTesting
internal fun Modifier.verticalTactileSurfaceReveal(
    effectSpec: VerticalTactileSurfaceRevealEffect = VerticalTactileSurfaceRevealDefaults.spec,
    overrideSpec: MotionBuilderContext.(lookAheadHeight: Float) -> MotionSpec? = { null },
    label: String? = null,
    animatedValuesForTests: AnimatedValuesForTests? = null,
): Modifier =
    this then
        VerticalTactileSurfaceRevealElement(
            effectSpec = effectSpec,
            overrideSpec = overrideSpec,
            label = label,
            animatedValuesForTests = animatedValuesForTests,
        )

@VisibleForTesting
internal data class AnimatedValuesForTests(
    var offsetY: Float = Float.NaN,
    var height: Float = Float.NaN,
    var radius: Float = Float.NaN,
)

private data class VerticalTactileSurfaceRevealElement(
    val effectSpec: VerticalTactileSurfaceRevealEffect,
    val overrideSpec: MotionBuilderContext.(lookAheadHeight: Float) -> MotionSpec?,
    val label: String?,
    val animatedValuesForTests: AnimatedValuesForTests?,
) : ModifierNodeElement<VerticalTactileSurfaceRevealNode>() {
    override fun create(): VerticalTactileSurfaceRevealNode =
        VerticalTactileSurfaceRevealNode(
            effectSpec = effectSpec,
            overrideSpec = overrideSpec,
            label = label,
            animatedValuesForTests = animatedValuesForTests,
        )

    override fun update(node: VerticalTactileSurfaceRevealNode) {
        node.overrideSpec = overrideSpec
        node.effectSpec = effectSpec
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "tactileSurfaceReveal"
        properties["effectSpec"] = effectSpec
        properties["label"] = label
    }
}

private class VerticalTactileSurfaceRevealNode(
    effectSpec: VerticalTactileSurfaceRevealEffect,
    overrideSpec: MotionBuilderContext.(lookAheadHeight: Float) -> MotionSpec?,
    private val label: String?,
    private val animatedValuesForTests: AnimatedValuesForTests?,
) : DelegatingNode(), ApproachLayoutModifierNode, CompositionLocalConsumerModifierNode {
    // These properties are calculated during the lookahead pass (`lookAheadMeasure`) to
    // orchestrate the reveal animation. They are guaranteed to be updated before `approachMeasure`
    // is called.
    private var lookAheadHeight by mutableFloatStateOf(Float.NaN)
    private var layoutOffsetY by mutableFloatStateOf(Float.NaN)
    private lateinit var revealHeight: ManagedMotionValue

    var effectSpec by mutableStateOf(effectSpec)
    var overrideSpec: MotionBuilderContext.(lookAheadHeight: Float) -> MotionSpec? by
        mutableStateOf(overrideSpec)

    /**
     * The [MotionDriver] that controls the parent's motion, used to determine the reveal
     * animation's progress.
     *
     * It is initialized in `onAttach` and is safe to use in all subsequent measure passes.
     */
    private lateinit var motionDriver: MotionDriver

    override fun onAttach() {
        motionDriver = findMotionDriver()
        revealHeight =
            motionDriver
                .managedMotionValue(
                    spec = {
                        val lookAheadHeight = lookAheadHeight
                        val layoutOffsetY = layoutOffsetY
                        if (lookAheadHeight.isNaN() || layoutOffsetY.isNaN()) {
                            return@managedMotionValue MotionSpec.InitiallyUndefined
                        }

                        overrideSpec(lookAheadHeight)
                            ?: spatialMotionSpec(Mapping.Zero) {
                                between(
                                    start = layoutOffsetY,
                                    end = layoutOffsetY + lookAheadHeight,
                                    effect = effectSpec.bottomEdge,
                                )
                            }
                    },
                    label = "TactileSurfaceReveal(${label.orEmpty()})",
                )
                .also { delegate(DebugMotionValueNode(it)) }
    }

    override fun onDetach() {
        revealHeight.dispose()
        lookAheadHeight = Float.NaN
        layoutOffsetY = Float.NaN
    }

    override fun MeasureScope.measure(
        measurable: Measurable,
        constraints: Constraints,
    ): MeasureResult {
        return if (isLookingAhead) {
            lookAheadMeasure(measurable, constraints)
        } else {
            measurable.measure(constraints).run { layout(width, height) { place(IntOffset.Zero) } }
        }
    }

    private fun MeasureScope.lookAheadMeasure(
        measurable: Measurable,
        constraints: Constraints,
    ): MeasureResult {
        val placeable = measurable.measure(constraints)
        lookAheadHeight = placeable.height.toFloat()
        return layout(placeable.width, placeable.height) {
            layoutOffsetY = with(motionDriver) { lookAheadDriverOffset() }.y
            placeable.place(IntOffset.Zero)
        }
    }

    override fun isMeasurementApproachInProgress(lookaheadSize: IntSize) = false

    override fun Placeable.PlacementScope.isPlacementApproachInProgress(
        lookaheadCoordinates: LayoutCoordinates
    ): Boolean {
        val revealHeight = validRevealHeightOrNull() ?: return false
        return revealHeight != lookAheadHeight
    }

    override fun ApproachMeasureScope.approachMeasure(
        measurable: Measurable,
        constraints: Constraints,
    ): MeasureResult {
        return measurable.measure(constraints).run {
            layout(width, height) {
                placeWithLayer(IntOffset.Zero) {
                    val revealHeightOutput = validRevealHeightOrNull() ?: lookAheadHeight
                    if (revealHeightOutput != lookAheadHeight) {
                        approachGraphicsLayer(revealHeightOutput)
                    }
                }
            }
        }
    }

    private fun validRevealHeightOrNull(): Float? {
        val height = lookAheadHeight
        if (height.isNaN()) return null
        return revealHeight.output.takeIf { it.fastIsFinite() }?.fastCoerceIn(0f, height)
    }

    private fun GraphicsLayerScope.approachGraphicsLayer(heightRevealed: Float) {
        val maxHeight = lookAheadHeight

        // Center the element vertically (translationY + shape) and clip
        clip = true
        val heightLeft = heightRevealed - maxHeight
        val effectKey =
            checkNotNull(revealHeight[VerticalTactileSurfaceRevealEffect.Effect]) {
                "No effect semantics found"
            }
        val direction =
            when (effectKey) {
                TopEdgeEffect -> -1
                BottomEdgeEffect -> 1
            }
        val activeEdge =
            when (effectKey) {
                TopEdgeEffect -> effectSpec.topEdge
                BottomEdgeEffect -> effectSpec.bottomEdge
            }

        translationY = (heightLeft / 2f) * direction

        val phase2HeightStart = maxHeight * activeEdge.phase2HeightPercentStart
        val phase1MarginXMax = activeEdge.phase1MarginX.toPx().fastCoerceAtMost(phase2HeightStart)
        val phase1Progress =
            if (phase2HeightStart > 0f) {
                (phase2HeightStart - heightRevealed).fastCoerceAtLeast(0f) / phase2HeightStart
            } else {
                0f
            }
        val offsetX = phase1MarginXMax * phase1Progress
        val offsetY = -heightLeft / 2f

        val radiusMax = activeEdge.maxCornerSize().toPx().fastCoerceAtMost(maxHeight / 2f)
        val radius = (heightRevealed / 2f).fastCoerceAtMost(radiusMax)

        animatedValuesForTests?.let {
            it.offsetY = offsetY
            it.height = heightRevealed
            it.radius = radius
        }

        shape =
            TactileSurfaceRevealShape(
                offsetX = offsetX,
                offsetY = offsetY,
                heightRevealed = heightRevealed,
                radius = radius,
            )

        val fullyVisibleMinHeight = activeEdge.phase1HeightMin.toPx()
        if (fullyVisibleMinHeight != 0f) {
            val revealAlpha = (heightRevealed / fullyVisibleMinHeight).fastCoerceAtLeast(0f)
            if (revealAlpha < 1f) {
                alpha = revealAlpha
                compositingStrategy = CompositingStrategy.ModulateAlpha
            }
        }
    }
}

/**
 * A zero-allocation [Shape] that provides an [Outline.Rounded] or [Outline.Rectangle] clip.
 *
 * Using [Outline.Rounded] allows Android HWUI / Vulkan to perform native GPU hardware scissor
 * clipping via `RenderNode.setOutlineRoundRect`, bypassing expensive software stencil mask
 * rasterization and eliminating heap allocation churn during continuous frame animation.
 */
private class TactileSurfaceRevealShape(
    private val offsetX: Float,
    private val offsetY: Float,
    private val heightRevealed: Float,
    private val radius: Float,
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        val rect =
            Rect(
                left = offsetX,
                top = offsetY,
                right = size.width - offsetX,
                bottom = offsetY + heightRevealed,
            )
        return if (radius > 0f) {
            Outline.Rounded(RoundRect(rect, CornerRadius(radius)))
        } else {
            Outline.Rectangle(rect)
        }
    }
}

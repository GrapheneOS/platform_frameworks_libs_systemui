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

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.layout.ApproachLayoutModifierNode
import androidx.compose.ui.layout.ApproachMeasureScope
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.node.DelegatingNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.util.fastCoerceIn
import androidx.compose.ui.util.fastIsFinite
import com.android.mechanics.ManagedMotionValue
import com.android.mechanics.debug.DebugMotionValueNode
import com.android.mechanics.effects.FixedValue
import com.android.mechanics.spec.Mapping
import com.android.mechanics.spec.MotionSpec
import com.android.mechanics.spec.builder.MotionBuilderContext
import com.android.mechanics.spec.builder.effectsMotionSpec

/** This component remains hidden until it reach its target height. */
fun Modifier.verticalFadeContentReveal(
    deltaY: Float = 0f,
    overrideSpec: MotionBuilderContext.() -> MotionSpec? = { null },
    label: String? = null,
): Modifier =
    this then FadeContentRevealElement(deltaY = deltaY, overrideSpec = overrideSpec, label = label)

private data class FadeContentRevealElement(
    val deltaY: Float,
    val overrideSpec: MotionBuilderContext.() -> MotionSpec?,
    val label: String?,
) : ModifierNodeElement<FadeContentRevealNode>() {
    override fun create(): FadeContentRevealNode =
        FadeContentRevealNode(deltaY = deltaY, overrideSpec = overrideSpec, label = label)

    override fun update(node: FadeContentRevealNode) {
        check(node.deltaY == deltaY) { "Cannot update deltaY from ${node.deltaY} to $deltaY" }
        node.overrideSpec = overrideSpec
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "fadeContentReveal"
        properties["deltaY"] = deltaY
        properties["label"] = label
    }
}

private class FadeContentRevealNode(
    val deltaY: Float,
    overrideSpec: MotionBuilderContext.() -> MotionSpec?,
    private val label: String?,
) : DelegatingNode(), ApproachLayoutModifierNode {
    // These properties are calculated during the lookahead pass (`lookAheadMeasure`) to
    // orchestrate the reveal animation. They are guaranteed to be updated before `approachMeasure`
    // is called.
    private var lookAheadHeight by mutableFloatStateOf(Float.NaN)
    private var layoutOffsetY by mutableFloatStateOf(Float.NaN)
    private lateinit var revealAlpha: ManagedMotionValue

    var overrideSpec: MotionBuilderContext.() -> MotionSpec? by mutableStateOf(overrideSpec)

    /**
     * The [MotionDriver] that controls the parent's motion, used to determine the reveal
     * animation's progress.
     *
     * It is initialized in `onAttach` and is safe to use in all subsequent measure passes.
     */
    private lateinit var motionDriver: MotionDriver

    override fun onAttach() {
        motionDriver = findMotionDriver()
        revealAlpha =
            motionDriver
                .managedMotionValue(
                    spec = {
                        val lookAheadHeight = lookAheadHeight
                        if (lookAheadHeight.isNaN()) {
                            return@managedMotionValue MotionSpec.InitiallyUndefined
                        }

                        overrideSpec()
                            ?: effectsMotionSpec(
                                baseMapping = Mapping.Zero,
                                inputOffset = { -layoutOffsetY },
                            ) {
                                after(lookAheadHeight, FixedValue.One)
                            }
                    },
                    label = "FadeContentReveal(${label.orEmpty()})",
                )
                .also { delegate(DebugMotionValueNode(it)) }
    }

    override fun onDetach() {
        revealAlpha.dispose()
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
        val targetHeight = placeable.height.toFloat()
        lookAheadHeight = targetHeight
        return layout(placeable.width, placeable.height) {
            layoutOffsetY = with(motionDriver) { lookAheadDriverOffset() }.y + deltaY
            placeable.place(IntOffset.Zero)
        }
    }

    override fun isMeasurementApproachInProgress(lookaheadSize: IntSize) = false

    override fun Placeable.PlacementScope.isPlacementApproachInProgress(
        lookaheadCoordinates: LayoutCoordinates
    ): Boolean {
        val revealAlpha = validRevealAlphaOrNull() ?: return false
        return revealAlpha < 1f
    }

    override fun ApproachMeasureScope.approachMeasure(
        measurable: Measurable,
        constraints: Constraints,
    ): MeasureResult {
        return measurable.measure(constraints).run {
            layout(width, height) {
                placeWithLayer(IntOffset.Zero) {
                    val revealAlphaOutput = validRevealAlphaOrNull() ?: 1f
                    if (revealAlphaOutput < 1f) {
                        alpha = revealAlphaOutput
                        compositingStrategy = CompositingStrategy.ModulateAlpha
                    }
                }
            }
        }
    }

    private fun validRevealAlphaOrNull(): Float? {
        return revealAlpha.output.takeIf { it.fastIsFinite() }?.fastCoerceIn(0f, 1f)
    }
}

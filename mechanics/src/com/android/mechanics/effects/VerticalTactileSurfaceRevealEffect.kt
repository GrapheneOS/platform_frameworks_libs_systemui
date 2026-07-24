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

package com.android.mechanics.effects

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastCoerceAtMost
import androidx.compose.ui.util.fastCoerceIn
import com.android.mechanics.spec.BreakpointKey
import com.android.mechanics.spec.Guarantee
import com.android.mechanics.spec.Mapping
import com.android.mechanics.spec.SemanticKey
import com.android.mechanics.spec.builder.Effect
import com.android.mechanics.spec.builder.EffectApplyScope
import com.android.mechanics.spec.builder.EffectPlacement
import com.android.mechanics.spec.with

/**
 * A composite effect that reveals or compresses a surface component in multiple phases as available
 * space changes past specific thresholds.
 *
 * This effect is designed for tactile surface reveals across container boundaries, composing two
 * edge behaviors.
 *
 * For symmetric configurations where both edges share matching parameters, use
 * [VerticalTactileSurfaceRevealEffect.invoke].
 *
 * @param topEdge The reveal effect for the top boundary of the container.
 * @param bottomEdge The reveal effect for the bottom boundary of the container.
 */
data class VerticalTactileSurfaceRevealEffect(
    val topEdge: TopEdgeEffect,
    val bottomEdge: BottomEdgeEffect,
) {

    /**
     * An effect that reveals and expands a component when interacting with the bottom boundary of a
     * container.
     *
     * The effect progresses through three distinct phases:
     *
     * Phase 0: Hidden
     * - Below the [phase1HeightMin] threshold, the component is not visible.
     *
     * Phase 1: Horizontal Expansion
     * - Triggers when the input reaches the [phase1HeightMin] threshold.
     * - Spans the input range from [phase1HeightMin] up to [phase2HeightPercentStart].
     * - During this phase, the component becomes visible (e.g., fades in), expands horizontally
     *   (controlled by [phase1MarginX]), and has input resistance (defined by
     *   [phase1FractionalInput], default 0.5f).
     *
     * Phase 2: Vertical Expansion
     * - Begins when the input reaches [phase2HeightPercentStart].
     * - Spans the remaining input range up to the maximum limit.
     * - The component's width is at its maximum, and this phase controls vertical expansion.
     * - Input tracking is typically direct: [phase2FractionalInput] (default 1.0f) provides a 1:1
     *   mapping ("follows the finger").
     *
     * @param maxCornerSize Defines the maximum corner size applied during the reveal or compression
     *   animation.
     * @param guaranteeDistance A distance to ensure the spring displacement completes smoothly.
     * @param phase1HeightMin The threshold (as a distance) at which Phase 1 (Horizontal
     *   Expansion/Compression) begins or ends.
     * @param phase1MarginX The horizontal margin to apply during Phase 1, controlling the
     *   component's width during horizontal expansion or compression.
     * @param phase1FractionalInput The input-to-output progress ratio for Phase 1 (e.g., 0.5f for
     *   resistance).
     * @param phase2HeightPercentStart A percentage (0.0f to 1.0f) of the total effect height
     *   (`maxHeight`) that defines the threshold at which Phase 2 (Vertical Expansion/Compression)
     *   begins.
     * @param phase2FractionalInput The input-to-output progress ratio for Phase 2 (e.g., 1.0f for
     *   1:1 finger tracking).
     */
    sealed class EdgeEffect(
        open val maxCornerSize: () -> Dp,
        open val guaranteeDistance: Dp,
        open val phase1HeightMin: Dp,
        open val phase1MarginX: Dp,
        open val phase1FractionalInput: Float,
        open val phase2HeightPercentStart: Float,
        open val phase2FractionalInput: Float,
    ) : Effect.PlaceableBetween {

        init {
            require(phase1HeightMin >= 0.dp)
            require(phase2HeightPercentStart in 0f..1f)
        }
    }

    data class TopEdgeEffect(
        override val maxCornerSize: () -> Dp = { Defaults.MaxCornerSize },
        override val guaranteeDistance: Dp = Defaults.GuaranteeDistance,
        override val phase1HeightMin: Dp = Defaults.Phase1HeightMin,
        override val phase1MarginX: Dp = Defaults.Phase1MarginX,
        override val phase1FractionalInput: Float = Defaults.Phase1FractionalInput,
        override val phase2HeightPercentStart: Float = Defaults.Phase2HeightPercentStart,
        override val phase2FractionalInput: Float = Defaults.Phase2FractionalInput,
    ) :
        EdgeEffect(
            maxCornerSize,
            guaranteeDistance,
            phase1HeightMin,
            phase1MarginX,
            phase1FractionalInput,
            phase2HeightPercentStart,
            phase2FractionalInput,
        ) {

        override fun EffectApplyScope.createSpec(
            minLimit: Float,
            minLimitKey: BreakpointKey,
            maxLimit: Float,
            maxLimitKey: BreakpointKey,
            placement: EffectPlacement,
        ) {
            val maxHeight = maxLimit - minLimit
            val guaranteeInput = Guarantee.InputDelta(guaranteeDistance.toPx())

            val phase1HeightMin = phase1HeightMin.toPx().fastCoerceAtMost(maxHeight)
            val phase2HeightMin =
                (maxHeight * phase2HeightPercentStart).fastCoerceIn(phase1HeightMin, maxHeight)

            unidirectional(
                initialMapping = Mapping.Fixed(maxHeight),
                semantics = listOf(Effect with EffectKey.TopEdgeEffect),
            ) {
                before(
                    mapping = Mapping.Fixed(maxHeight),
                    guarantee = guaranteeInput,
                    semantics = listOf(Effect with EffectKey.TopEdgeEffect),
                )

                fractionalInput(
                    breakpoint = minLimit + (maxHeight - phase2HeightMin),
                    from = phase2HeightMin,
                    fraction = -phase2FractionalInput,
                    guarantee = guaranteeInput,
                )

                fractionalInput(
                    breakpoint = maxLimit - phase1HeightMin,
                    from = phase1HeightMin,
                    fraction = -phase1FractionalInput,
                )

                after(
                    mapping = Mapping.Zero,
                    guarantee = guaranteeInput,
                    semantics = listOf(Effect with EffectKey.TopEdgeEffect),
                )
            }
        }
    }

    data class BottomEdgeEffect(
        override val maxCornerSize: () -> Dp = { Defaults.MaxCornerSize },
        override val guaranteeDistance: Dp = Defaults.GuaranteeDistance,
        override val phase1HeightMin: Dp = Defaults.Phase1HeightMin,
        override val phase1MarginX: Dp = Defaults.Phase1MarginX,
        override val phase1FractionalInput: Float = Defaults.Phase1FractionalInput,
        override val phase2HeightPercentStart: Float = Defaults.Phase2HeightPercentStart,
        override val phase2FractionalInput: Float = Defaults.Phase2FractionalInput,
    ) :
        EdgeEffect(
            maxCornerSize,
            guaranteeDistance,
            phase1HeightMin,
            phase1MarginX,
            phase1FractionalInput,
            phase2HeightPercentStart,
            phase2FractionalInput,
        ) {

        override fun EffectApplyScope.createSpec(
            minLimit: Float,
            minLimitKey: BreakpointKey,
            maxLimit: Float,
            maxLimitKey: BreakpointKey,
            placement: EffectPlacement,
        ) {
            val maxHeight = maxLimit - minLimit
            val guaranteeInput = Guarantee.InputDelta(guaranteeDistance.toPx())

            val phase1HeightMin = phase1HeightMin.toPx().fastCoerceAtMost(maxHeight)
            val phase2HeightMin =
                (maxHeight * phase2HeightPercentStart).fastCoerceIn(phase1HeightMin, maxHeight)

            unidirectional(
                initialMapping = Mapping.Zero,
                semantics = listOf(Effect with EffectKey.BottomEdgeEffect),
            ) {
                before(
                    mapping = Mapping.Zero,
                    guarantee = guaranteeInput,
                    semantics = listOf(Effect with EffectKey.BottomEdgeEffect),
                )

                fractionalInput(
                    breakpoint = minLimit + phase1HeightMin,
                    from = phase1HeightMin,
                    fraction = phase1FractionalInput,
                )

                fractionalInput(
                    breakpoint = minLimit + phase2HeightMin,
                    from = phase2HeightMin,
                    fraction = phase2FractionalInput,
                    guarantee = guaranteeInput,
                )

                after(
                    mapping = Mapping.Fixed(maxHeight),
                    guarantee = guaranteeInput,
                    semantics = listOf(Effect with EffectKey.BottomEdgeEffect),
                )
            }
        }
    }

    enum class EffectKey {
        TopEdgeEffect,
        BottomEdgeEffect,
    }

    object Defaults {
        val MaxCornerSize: Dp = 32.dp
        val GuaranteeDistance: Dp = 8.dp
        val Phase1HeightMin: Dp = 8.dp
        val Phase1MarginX: Dp = 32.dp
        const val Phase1FractionalInput: Float = 0.5f
        const val Phase2HeightPercentStart: Float = 0.5f
        const val Phase2FractionalInput: Float = 1f
    }

    companion object {
        /** Exposes the current semantic state of the surface reveal effect. */
        val Effect = SemanticKey<EffectKey>("VerticalTactileSurfaceReveal.State")

        /**
         * Builds a symmetric [VerticalTactileSurfaceRevealEffect] where both [topEdge] and
         * [bottomEdge] share the same configuration parameters.
         *
         * @param maxCornerSize Defines the maximum corner size.
         * @param guaranteeDistance A distance to ensure the spring displacement completes.
         * @param phase1HeightMin The threshold (as a distance) at which Phase 1 begins.
         * @param phase1MarginX The horizontal margin to apply during Phase 1.
         * @param phase1FractionalInput The input-to-output progress ratio for Phase 1.
         * @param phase2HeightPercentStart A percentage (0.0f to 1.0f) of the total effect height
         *   (`maxHeight`) that defines the threshold at which Phase 2 begins.
         * @param phase2FractionalInput The input-to-output progress ratio for Phase 2.
         */
        operator fun invoke(
            maxCornerSize: () -> Dp = { Defaults.MaxCornerSize },
            guaranteeDistance: Dp = Defaults.GuaranteeDistance,
            phase1HeightMin: Dp = Defaults.Phase1HeightMin,
            phase1MarginX: Dp = Defaults.Phase1MarginX,
            phase1FractionalInput: Float = Defaults.Phase1FractionalInput,
            phase2HeightPercentStart: Float = Defaults.Phase2HeightPercentStart,
            phase2FractionalInput: Float = Defaults.Phase2FractionalInput,
        ): VerticalTactileSurfaceRevealEffect =
            VerticalTactileSurfaceRevealEffect(
                topEdge =
                    TopEdgeEffect(
                        maxCornerSize = maxCornerSize,
                        guaranteeDistance = guaranteeDistance,
                        phase1HeightMin = phase1HeightMin,
                        phase1MarginX = phase1MarginX,
                        phase1FractionalInput = phase1FractionalInput,
                        phase2HeightPercentStart = phase2HeightPercentStart,
                        phase2FractionalInput = phase2FractionalInput,
                    ),
                bottomEdge =
                    BottomEdgeEffect(
                        maxCornerSize = maxCornerSize,
                        guaranteeDistance = guaranteeDistance,
                        phase1HeightMin = phase1HeightMin,
                        phase1MarginX = phase1MarginX,
                        phase1FractionalInput = phase1FractionalInput,
                        phase2HeightPercentStart = phase2HeightPercentStart,
                        phase2FractionalInput = phase2FractionalInput,
                    ),
            )
    }
}

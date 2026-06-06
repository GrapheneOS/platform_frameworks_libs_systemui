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

import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.structuralEqualityPolicy
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.TraversableNode
import androidx.compose.ui.node.findNearestAncestor
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import com.android.compose.animation.scene.ContentScope
import com.android.compose.animation.scene.content.state.TransitionState
import com.android.mechanics.GestureContext
import com.android.mechanics.ManagedMotionValue
import com.android.mechanics.MotionValueCollection
import com.android.mechanics.spec.InputDirection
import com.android.mechanics.spec.MotionSpec
import com.android.mechanics.spec.builder.MotionBuilderContext
import com.android.mechanics.spec.builder.motionBuilderContext
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Key used for traversing the node tree to find the ancestor [MotionDriverNode]. */
private const val TRAVERSAL_NODE_KEY = "MotionDriverNode"

/** Finds the nearest [MotionDriver] (or null) that was registered via a [motionDriver] modifier. */
private fun DelegatableNode.findMotionDriverOrNull(): MotionDriver? {
    return findNearestAncestor(TRAVERSAL_NODE_KEY) as? MotionDriver
}

/** Finds the nearest [MotionDriver] that was registered via a [motionDriver] modifier. */
internal fun DelegatableNode.findMotionDriver(): MotionDriver {
    return checkNotNull(findMotionDriverOrNull()) {
        "Did you forget to add the `motionDriver()` modifier to a parent Composable?"
    }
}

/**
 * A central interface for driving coordinated animations based on an external input state.
 *
 * Attached via the [motionDriver] modifier, it serves two roles:
 * 1. **Value Dispatcher:** Feeds external [MotionDriverState] inputs to registered
 *    [ManagedMotionValue]s.
 * 2. **Stable Coordinate System:** Acts as a local spatial reference. Descendants use
 *    [lookAheadDriverOffset] to compute relative positions, keeping animation specs stable even if
 *    the driver itself is moving.
 */
interface MotionDriver {

    /**
     * Calculates the positional offset from the `MotionDriver`'s lookahead layout to the caller's
     * layout in the current pass.
     *
     * Must be called from a placement pass by a descendant of the driver.
     *
     * **Why a stable coordinate system is crucial:** If children reacted to absolute screen
     * positions while the driver is moving (e.g., during a gesture transition), the [MotionSpec]
     * might need to be redefined on every frame. Using the driver as a local coordinate system
     * keeps the [MotionSpec] constant.
     *
     * Note: This function compares lookahead coordinates of the driver with current coordinates of
     * the caller. It must only be called during lookahead to avoid crashes.
     *
     * @return The [Offset] of the current layout within the `MotionDriver`'s lookahead coordinate
     *   space.
     */
    fun Placeable.PlacementScope.lookAheadDriverOffset(): Offset

    @Deprecated("Replaced by lookAheadDriverOffset")
    fun Placeable.PlacementScope.driverOffset(): Offset = lookAheadDriverOffset()

    /**
     * Creates and registers a [ManagedMotionValue] that animates based on the driver's input.
     *
     * The value will automatically update its output whenever the underlying [MotionDriverState]'s
     * input changes, provided that `isInputReady` returns true.
     *
     * @param spec A factory for the [MotionSpec] that governs the animation.
     * @param label A string identifier for debugging purposes.
     * @return A [ManagedMotionValue] that provides the animated output.
     */
    fun managedMotionValue(
        spec: MotionBuilderContext.() -> MotionSpec,
        label: String? = null,
    ): ManagedMotionValue

    @Deprecated("Replaced by managedMotionValue")
    fun maxHeightDriven(spec: () -> MotionSpec, label: String? = null): ManagedMotionValue =
        managedMotionValue({ spec() }, label)
}

/**
 * The state that drives a [MotionDriver].
 *
 * Spatial inputs (like multi-node distances) are calculated externally and passed here to keep the
 * layout node simple. Using a state object (rather than a raw lambda) allows encapsulating related
 * motion properties, such as the active [GestureContext], and passing them cohesively.
 *
 * Created via [rememberMotionDriverState].
 *
 * @see Modifier.motionDriver
 */
sealed interface MotionDriverState

/**
 * Creates and registers a [MotionDriver] for this layout.
 *
 * This allows descendant modifiers or layouts to find this `MotionDriver` (using
 * [findMotionDriver]) and observe its state.
 *
 * @param state The [MotionDriverState] (either explicitly Mutable or continuously derived) that
 *   dictates the motion logic.
 * @param label An optional label for debugging and inspector tooling.
 */
fun Modifier.motionDriver(state: MotionDriverState, label: String? = null): Modifier =
    this then MotionDriverElement(state = state, label = label)

@Deprecated("Use the new motionDriver. MotionDriverState needs to provide an input source.")
fun Modifier.motionDriver(contentScope: ContentScope, label: String? = null): Modifier {
    return motionDriver(
        MotionDriverStateImpl(input = { 0f }, overrideGestureContext = { null }),
        label,
    )
}

/**
 * Remembers a [MotionDriverState] driven by a continuous input provider.
 *
 * @param input A provider returning a spatial input value (typically in pixels, representing
 *   distance or size).
 * @param overrideGestureContext An optional hook to override the active gesture context (e.g.,
 *   during active swipes).
 */
@Composable
fun rememberMotionDriverState(
    input: () -> Float,
    overrideGestureContext: () -> GestureContext? = { null },
): MotionDriverState {
    val currentGestureContext by rememberUpdatedState(overrideGestureContext)
    val currentInput by rememberUpdatedState(input)
    return remember {
        MotionDriverStateImpl(
            input = { currentInput() },
            overrideGestureContext = { currentGestureContext() },
        )
    }
}

private data class MotionDriverElement(val state: MotionDriverState, val label: String?) :
    ModifierNodeElement<MotionDriverNode>() {
    override fun create(): MotionDriverNode =
        MotionDriverNode(
            state =
                when (state) {
                    is MotionDriverStateImpl -> state
                },
            label = label,
        )

    override fun update(node: MotionDriverNode) {
        check(node.state == state) { "State update is not supported." }
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "motionDriver"
        properties["label"] = label
    }
}

/**
 * The underlying modifier node that implements [MotionDriver].
 *
 * This node observes layout changes and [TransitionState] updates. It manages a
 * [MotionValueCollection] and ties its animation coroutines to the lifecycle of the current
 * transition.
 */
private class MotionDriverNode(val state: MotionDriverStateImpl, label: String?) :
    Modifier.Node(),
    TraversableNode,
    LayoutModifierNode,
    MotionDriver,
    CompositionLocalConsumerModifierNode {
    override val traverseKey: Any = TRAVERSAL_NODE_KEY

    private var motionBuilderContext: MotionBuilderContext? = null
    private var lookAheadCoordinates: LayoutCoordinates? = null

    private val motionValues =
        MotionValueCollection(
            input = { state.inputValidated },
            gestureContext = state.gestureContext,
            label = label,
        )

    override fun onAttach() {
        motionBuilderContext = motionBuilderContext()
        coroutineScope.launch {
            // Wait for isInputReady
            snapshotFlow { state.isInputReady }.first { it }

            motionValues.keepRunning()
        }
    }

    override fun onDetach() {
        motionBuilderContext = null
        lookAheadCoordinates = null
    }

    override fun managedMotionValue(
        spec: MotionBuilderContext.() -> MotionSpec,
        label: String?,
    ): ManagedMotionValue {
        return motionValues.create(
            spec =
                derivedStateOf(structuralEqualityPolicy()) {
                    if (state.isInputReady) {
                        val motionBuilderContext =
                            checkNotNull(this@MotionDriverNode.motionBuilderContext) {
                                "This node should be attached"
                            }
                        motionBuilderContext.spec()
                    } else {
                        MotionSpec.InitiallyUndefined
                    }
                }::value,
            label = label,
        )
    }

    override fun Placeable.PlacementScope.lookAheadDriverOffset(): Offset {
        val driverCoordinates = requireNotNull(lookAheadCoordinates) { "No driver coordinates" }
        val childCoordinates = requireNotNull(coordinates) { "No child coordinates" }
        return driverCoordinates.localPositionOf(childCoordinates)
    }

    override fun MeasureScope.measure(
        measurable: Measurable,
        constraints: Constraints,
    ): MeasureResult {
        return measurable.measure(constraints).run {
            layout(width = width, height = height) {
                if (isLookingAhead) {
                    lookAheadCoordinates = coordinates
                }
                place(IntOffset.Zero)
            }
        }
    }
}

private class MotionDriverStateImpl(
    private val input: () -> Float,
    val overrideGestureContext: () -> GestureContext?,
) : MotionDriverState {

    private val inputDrivenGestureContext = InputDrivenGestureContext()

    val gestureContext: GestureContext =
        object : GestureContext {
            fun currentGestureContext() = overrideGestureContext() ?: inputDrivenGestureContext

            override val direction: InputDirection
                get() = currentGestureContext().direction

            override val dragOffset: Float
                get() = currentGestureContext().dragOffset
        }

    private var wasReady = false

    val isInputReady: Boolean
        get() {
            // Once the input is ready, it stays ready. All subsequent calls will return true
            // immediately without reading from the input provider, effectively detaching this from
            // Compose state tracking.
            if (wasReady) return true

            // Reading `input()` might register a state observation in Compose.
            val input = input()
            val isReady = !input.isNaN()
            if (isReady) {
                wasReady = true
                inputDrivenGestureContext.reset(input, InputDirection.Max)
            }

            return isReady
        }

    val inputValidated: Float
        get() {
            val value = input()
            if (value.isNaN()) {
                if (wasReady) {
                    error("Received NaN when the input was ready.")
                } else {
                    error("Input was not ready to be read.")
                }
            }
            inputDrivenGestureContext.dragOffset = value
            return value
        }
}

/**
 * A [GestureContext] that dynamically determines motion direction from external input changes.
 *
 * Once the user lifts their finger, the active gesture context is lost, and post-release animations
 * (like overscroll bounce) can reverse direction. This class solves this by observing the incoming
 * float stream and dynamically flipping the exposed [direction] when the input reverses by more
 * than [directionChangeSlop].
 *
 * Synchronously updated when the input changes to avoid Compose state overhead.
 *
 * @param directionChangeSlop the amount the input value must be moved in the opposite direction for
 *   the [direction] to flip.
 */
private class InputDrivenGestureContext(private val directionChangeSlop: Float = 0f) :
    GestureContext {
    init {
        require(directionChangeSlop >= 0) {
            "directionChangeSlop must be equal or greater than 0, was $directionChangeSlop"
        }
    }

    override var direction = InputDirection.Max
        private set

    private var furthestDragOffset = Float.NaN

    private var _dragOffset = Float.NaN

    override var dragOffset: Float
        get() = _dragOffset
        set(value) {
            _dragOffset = value
            updateDirectionAndFurthest(value)
        }

    private fun updateDirectionAndFurthest(currentOffset: Float) {
        val delta = currentOffset - furthestDragOffset
        if (delta == 0f) return

        when (direction) {
            InputDirection.Max -> {
                if (delta < -directionChangeSlop) {
                    direction = InputDirection.Min
                    furthestDragOffset = currentOffset
                } else {
                    furthestDragOffset = max(currentOffset, furthestDragOffset)
                }
            }
            InputDirection.Min -> {
                if (delta > directionChangeSlop) {
                    direction = InputDirection.Max
                    furthestDragOffset = currentOffset
                } else {
                    furthestDragOffset = min(currentOffset, furthestDragOffset)
                }
            }
        }
    }

    fun reset(dragOffset: Float, direction: InputDirection) {
        this._dragOffset = dragOffset
        this.direction = direction
        this.furthestDragOffset = dragOffset
    }
}

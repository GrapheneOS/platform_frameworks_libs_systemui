/*
 * Copyright (C) 2026 The Android Open Source Project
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

package com.android.mechanics.testing

import com.android.mechanics.haptics.BreakpointHaptics
import com.android.mechanics.haptics.HapticPlayer
import com.android.mechanics.haptics.SegmentHaptics

class FakeHapticPlayer : HapticPlayer {

    val haptics
        get() = playHapticsCalls.filter { it.producesHaptics }

    val breakpointHaptics
        get() =
            playHapticsCalls.filterIsInstance<PlayBreakpointHaptics>().filter { it.producesHaptics }

    val segmentHaptics
        get() =
            playHapticsCalls.filterIsInstance<PlaySegmentHaptics>().filter { it.producesHaptics }

    private val playHapticsCalls = mutableListOf<HapticsInvocation>()

    fun resetRecordedCalls() {
        playHapticsCalls.clear()
    }

    override fun playSegmentHaptics(
        segmentHaptics: SegmentHaptics,
        spatialInput: Float,
        spatialVelocity: Float,
    ) {
        playHapticsCalls.add(PlaySegmentHaptics(segmentHaptics, spatialInput, spatialVelocity))
    }

    override fun playBreakpointHaptics(
        breakpointHaptics: BreakpointHaptics,
        spatialInput: Float,
        spatialVelocity: Float,
    ) {
        playHapticsCalls.add(
            PlayBreakpointHaptics(breakpointHaptics, spatialInput, spatialVelocity)
        )
    }

    sealed interface HapticsInvocation {
        val spatialInput: Float
        val spatialVelocity: Float

        val producesHaptics: Boolean
    }

    data class PlaySegmentHaptics(
        val segmentHaptics: SegmentHaptics,
        override val spatialInput: Float,
        override val spatialVelocity: Float,
    ) : HapticsInvocation {
        override val producesHaptics
            get() = segmentHaptics != SegmentHaptics.None
    }

    data class PlayBreakpointHaptics(
        val breakpointHaptics: BreakpointHaptics,
        override val spatialInput: Float,
        override val spatialVelocity: Float,
    ) : HapticsInvocation {
        override val producesHaptics
            get() = breakpointHaptics != BreakpointHaptics.None
    }
}

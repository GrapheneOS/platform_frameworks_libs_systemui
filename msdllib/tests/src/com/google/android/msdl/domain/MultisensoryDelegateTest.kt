/*
 * Copyright (C) 2024 The Android Open Source Project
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

package com.google.android.msdl.domain

import android.os.VibrationAttributes
import com.google.android.msdl.data.model.MSDLToken
import com.google.common.truth.Truth.assertThat
import java.util.concurrent.Executor
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

@RunWith(Parameterized::class)
class MultisensoryDelegateTest {

    @Parameterized.Parameter lateinit var token: MSDLToken

    private val multisensoryManager = FakeMultisensoryManager()
    private val vibrator = FakeVibrator()
    private val executor = Executor { it.run() }
    private val vibrationAttributes =
        VibrationAttributes.Builder().setUsage(VibrationAttributes.USAGE_TOUCH).build()

    private val player = MSDLPlayer.createDelegatePlayer(multisensoryManager, vibrator, executor)

    @Before
    fun setup() {
        vibrator.setSupportForAllPrimitives(true)
    }

    @Test
    fun playToken_behaviorMatchesExpected() {
        val isDynamic = DYNAMIC_TOKENS.contains(token)
        val properties =
            if (isDynamic) {
                InteractionProperties.DynamicVibrationScale(1.0f, vibrationAttributes)
            } else {
                null
            }

        player.playToken(token, properties)

        if (isDynamic) {
            assertThat(vibrator.latestVibration).isNotNull()
            assertThat(multisensoryManager.tokensPlayed).isEmpty()
        } else {
            assertThat(vibrator.latestVibration).isNull()
            multisensoryManager.assertTokenPlayed(token)
        }
    }

    companion object {
        @JvmStatic @Parameterized.Parameters fun tokens() = MSDLToken.entries

        val DYNAMIC_TOKENS =
            arrayOf(
                MSDLToken.DRAG_INDICATOR_CONTINUOUS,
                MSDLToken.DRAG_THRESHOLD_INDICATOR_LIMIT,
                MSDLToken.SWIPE_THRESHOLD_INDICATOR,
                MSDLToken.DRAG_INDICATOR_DISCRETE,
            )
    }
}

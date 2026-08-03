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

package com.google.android.msdl.domain

import android.os.VibrationAttributes
import com.google.android.msdl.data.model.MSDLToken
import java.util.concurrent.Executor
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

@RunWith(Parameterized::class)
class PlatformMultisensoryDelegateNonDynamicTokenTest {

    @Parameterized.Parameter lateinit var token: MSDLToken

    private val multisensoryManager = FakeMultisensoryManager()
    private val vibrator = FakeVibrator()
    private val executor = Executor { it.run() }
    private val vibrationAttributes =
        VibrationAttributes.Builder().setUsage(VibrationAttributes.USAGE_TOUCH).build()

    private val soundControlProps =
        InteractionProperties.SoundControlProperties(
            playAudio = false,
            vibrationAttributes = vibrationAttributes,
        )

    private lateinit var delegate: PlatformMultisensoryDelegate

    @Before
    fun setup() {
        vibrator.setSupportForAllPrimitives(true)
        delegate = PlatformMultisensoryDelegate(multisensoryManager, vibrator, executor)
    }

    @Test
    fun playToken_withSoundControlProperties_playsWithSameProperties() {
        delegate.playToken(token, soundControlProps)

        multisensoryManager.assertTokenPlayed(
            token,
            withAudio = soundControlProps.playAudio,
            vibrationAttributes = soundControlProps.vibrationAttributes,
        )
    }

    @Test
    fun playToken_defaultsAudioTrueAndNullAttributes() {
        delegate.playToken(token)

        multisensoryManager.assertTokenPlayed(token, withAudio = true, vibrationAttributes = null)
    }

    companion object {
        @JvmStatic
        @Parameterized.Parameters(name = "{0}")
        fun tokens() = MSDLToken.entries - MultisensoryDelegate.DYNAMIC_TOKENS
    }
}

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
import com.google.common.truth.Truth.assertThat
import java.util.concurrent.Executor
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

@RunWith(Parameterized::class)
class PlatformMultisensoryDelegateDynamicTokenTest {

    @Parameterized.Parameter lateinit var token: MSDLToken

    private val multisensoryManager = FakeMultisensoryManager()
    private val vibrator = FakeVibrator()
    private val executor = Executor { it.run() }
    private val vibrationAttributes =
        VibrationAttributes.Builder().setUsage(VibrationAttributes.USAGE_TOUCH).build()
    private val properties = InteractionProperties.DynamicVibrationScale(1.0f, vibrationAttributes)

    private lateinit var delegate: PlatformMultisensoryDelegate

    @Before
    fun setup() {
        vibrator.setSupportForAllPrimitives(true)
        delegate = PlatformMultisensoryDelegate(multisensoryManager, vibrator, executor)
    }

    @Test
    fun playToken_playsVibrationWithoutMultisensoryManager() {
        delegate.playToken(token, properties)

        assertThat(vibrator.latestVibration).isNotNull()
        assertThat(multisensoryManager.tokensPlayed).doesNotContain(token)
    }

    companion object {
        @JvmStatic
        @Parameterized.Parameters(name = "{0}")
        fun tokens() = MultisensoryDelegate.DYNAMIC_TOKENS
    }
}

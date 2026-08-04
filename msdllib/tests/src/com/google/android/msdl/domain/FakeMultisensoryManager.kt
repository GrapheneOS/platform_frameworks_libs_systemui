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
import android.os.multisensory.MultisensoryManager
import com.google.android.msdl.data.model.MSDLToken
import com.google.common.truth.Truth.assertThat

class FakeMultisensoryManager : MultisensoryManager() {
    val tokensPlayed = mutableListOf<Int>()
    val playTokenCalls = mutableListOf<PlayTokenCall>()

    data class PlayTokenCall(
        val tokenConstant: Int,
        val withAudio: Boolean? = null,
        val vibrationAttributes: VibrationAttributes? = null,
    )

    override fun playToken(tokenConstant: Int) {
        tokensPlayed.add(tokenConstant)
        playTokenCalls.add(PlayTokenCall(tokenConstant))
    }

    override fun playToken(
        tokenConstant: Int,
        withAudio: Boolean,
        vibrationAttributes: VibrationAttributes?,
    ) {
        tokensPlayed.add(tokenConstant)
        playTokenCalls.add(PlayTokenCall(tokenConstant, withAudio, vibrationAttributes))
    }

    fun assertTokenPlayed(token: MSDLToken) {
        val expectedInt = getTokenConstant(token)
        assertThat(tokensPlayed).contains(expectedInt)
    }

    fun assertTokenPlayed(
        token: MSDLToken,
        withAudio: Boolean,
        vibrationAttributes: VibrationAttributes?,
    ) {
        val expectedInt = getTokenConstant(token)
        assertThat(tokensPlayed).contains(expectedInt)
        val call = playTokenCalls.find { it.tokenConstant == expectedInt }
        assertThat(call).isNotNull()
        assertThat(call?.withAudio).isEqualTo(withAudio)
        assertThat(call?.vibrationAttributes).isEqualTo(vibrationAttributes)
    }

    private fun getTokenConstant(token: MSDLToken): Int =
        when (token) {
            MSDLToken.FAILURE_HIGH_EMPHASIS -> TOKEN_FAILURE_HIGH_EMPHASIS
            MSDLToken.FAILURE -> TOKEN_FAILURE
            MSDLToken.SUCCESS -> TOKEN_SUCCESS
            MSDLToken.START -> TOKEN_START
            MSDLToken.PAUSE -> TOKEN_PAUSE
            MSDLToken.STOP -> TOKEN_STOP
            MSDLToken.CANCEL -> TOKEN_CANCEL
            MSDLToken.SWITCH_ON -> TOKEN_SWITCH_ON
            MSDLToken.SWITCH_OFF -> TOKEN_SWITCH_OFF
            MSDLToken.UNLOCK -> TOKEN_UNLOCK
            MSDLToken.LOCK -> TOKEN_LOCK
            MSDLToken.LONG_PRESS -> TOKEN_LONG_PRESS
            MSDLToken.SWIPE_THRESHOLD_INDICATOR -> TOKEN_SWIPE_INDICATOR_THRESHOLD_LIMIT
            MSDLToken.TAP_HIGH_EMPHASIS -> TOKEN_TAP_HIGH_EMPHASIS
            MSDLToken.TAP_MEDIUM_EMPHASIS -> TOKEN_TAP_MEDIUM_EMPHASIS
            MSDLToken.DRAG_THRESHOLD_INDICATOR_LIMIT -> TOKEN_DRAG_INDICATOR_THRESHOLD_LIMIT
            MSDLToken.DRAG_INDICATOR_CONTINUOUS -> TOKEN_DRAG_INDICATOR_CONTINUOUS
            MSDLToken.DRAG_INDICATOR_DISCRETE -> TOKEN_DRAG_INDICATOR_DISCRETE
            MSDLToken.TAP_LOW_EMPHASIS -> TOKEN_TAP_LOW_EMPHASIS
            MSDLToken.KEYPRESS_STANDARD -> TOKEN_KEYPRESS_STANDARD
            MSDLToken.KEYPRESS_SPACEBAR -> TOKEN_KEYPRESS_SPACEBAR
            MSDLToken.KEYPRESS_RETURN -> TOKEN_KEYPRESS_RETURN
            MSDLToken.KEYPRESS_DELETE -> TOKEN_KEYPRESS_DELETE
        }
}

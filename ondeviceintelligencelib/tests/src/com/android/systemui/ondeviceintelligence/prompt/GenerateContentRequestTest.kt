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

package com.android.systemui.ondeviceintelligence.prompt

import android.os.Bundle
import android.os.Parcel
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class GenerateContentRequestTest {

    @Test
    fun createRequest_defaultsAreCorrect() {
        val content = Content(role = 0, message = "Hello LLM", type = 0)
        val request = GenerateContentRequest(contents = listOf(content))

        assertThat(request.contents).hasSize(1)
        assertThat(request.contents[0].message).isEqualTo("Hello LLM")
        assertThat(request.temperature).isEqualTo(0.0f)
        assertThat(request.topK).isEqualTo(3)
        assertThat(request.maxOutputTokens).isEqualTo(256)
        assertThat(request.candidateCount).isEqualTo(1)
        assertThat(request.seed).isEqualTo(123)
        assertThat(request.stopTokensList).isEmpty()
    }

    @Test
    fun writeToBundle_packsDataCorrectly() {
        val content = Content(role = 1, message = "Response prompt", type = 0)
        val request =
            GenerateContentRequest(contents = listOf(content), temperature = 0.7f, topK = 5)

        val bundle = Bundle()
        request.writeToBundle(bundle)

        // Verify bundle counts and indices mapping
        assertThat(bundle.getInt("message_count")).isEqualTo(1)
        val nestedBundle = bundle.getBundle("message_0")
        assertThat(nestedBundle).isNotNull()

        // message_data key holds the marshalled safe parcel content
        val dataBytes = nestedBundle?.getByteArray("message_data")
        assertThat(dataBytes).isNotNull()
        assertThat(dataBytes?.size).isGreaterThan(0)
    }

    @Test
    fun responseUnmarshal_readsValidByteArray() {
        val candidate = Candidate(text = "Generated text result", stopReason = 1)
        val response = GenerateContentResponse(candidates = listOf(candidate))

        // Marshal to bytes using safe parcel write To Parcel logic
        val parcel = Parcel.obtain()
        response.writeToParcel(parcel, 0)
        val bytes = parcel.marshall()
        parcel.recycle()

        // Unmarshal
        val unmarshalled = GenerateContentResponse.unmarshal(bytes)
        assertThat(unmarshalled).isNotNull()
        assertThat(unmarshalled?.candidates).hasSize(1)
        assertThat(unmarshalled?.candidates?.get(0)?.text).isEqualTo("Generated text result")
        assertThat(unmarshalled?.candidates?.get(0)?.stopReason).isEqualTo(1)
    }
}

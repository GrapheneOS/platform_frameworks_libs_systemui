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

import android.os.Parcel
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.systemui.ondeviceintelligence.core.ModelEndpoint
import com.android.systemui.ondeviceintelligence.core.ModelRequest
import com.android.systemui.ondeviceintelligence.core.ModelResponse
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OnDeviceIntelligenceCoreTest {

    @Test
    fun generateContentRequest_isModelRequest() {
        val request = GenerateContentRequest(contents = emptyList())
        val modelRequest: ModelRequest = request
        assertThat(modelRequest).isNotNull()
    }

    @Test
    fun generateContentResponse_isModelResponse() {
        val response = GenerateContentResponse(candidates = emptyList())
        val modelResponse: ModelResponse = response
        assertThat(modelResponse).isNotNull()
    }

    @Test
    fun testModelEndpoint_polymorphicUsage() = runTest {
        val request: ModelRequest = GenerateContentRequest(contents = emptyList())

        val mockEndpoint = object : ModelEndpoint<ModelRequest, ModelResponse> {
            override suspend fun runInference(request: ModelRequest): ModelResponse? {
                if (request is GenerateContentRequest) {
                    return GenerateContentResponse(candidates = emptyList())
                }
                return null
            }
            override suspend fun warmup() {}
        }

        val response = mockEndpoint.runInference(request)
        assertThat(response).isInstanceOf(GenerateContentResponse::class.java)
    }

    @Test
    fun testPolymorphicParceling() {
        val request: ModelRequest = GenerateContentRequest(
            contents = listOf(Content(message = "Hello")),
            temperature = 0.7f
        )

        val parcel = Parcel.obtain()
        parcel.writeParcelable(request, 0)
        parcel.setDataPosition(0)

        val readRequest = parcel.readParcelable<ModelRequest>(ModelRequest::class.java.classLoader)

        assertThat(readRequest).isInstanceOf(GenerateContentRequest::class.java)
        val concreteRequest = readRequest as GenerateContentRequest
        assertThat(concreteRequest.temperature).isEqualTo(0.7f)
        assertThat(concreteRequest.contents.first().message).isEqualTo("Hello")

        parcel.recycle()
    }
}

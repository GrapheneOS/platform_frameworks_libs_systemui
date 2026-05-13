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
import android.os.Parcelable
import com.android.systemui.ondeviceintelligence.safeparcel.AbstractSafeParcelable
import com.android.systemui.ondeviceintelligence.safeparcel.SafeParcelable
import com.android.systemui.ondeviceintelligence.core.ModelRequest
import java.util.Locale

/**
 * The request for the [GenerativeModel] API.
 *
 * @property contents the contents for inference.
 * @property temperature the degree of randomness in token selection. The allowed range is
 *   [0.0f, 1.0f]. Default is 0.0f.
 * @property topK how many tokens to select from among the highest probabilities. A smaller value
 *   can make the output less random, while a larger value allows for more diversity. Default is 3.
 * @property maxOutputTokens the maximum number of tokens that can be generated in the response. The
 *   allowed range is [1, 256]. Default is 256.
 * @property candidateCount the max unique responses to return. The allowed range is [1, 8]. Default
 *   is 1.
 * @property seed the seed for the random number generator. Passing in a fixed positive seed is
 *   useful for getting more stable, deterministic results for the same input across runs. 0 has a
 *   special meaning of using different seeds each time. Default is 123.
 * @property stopTokensList the list of stop tokens. Default is empty list.
 */
@SafeParcelable.Class(creator = "GenerateContentRequestParcelableCreator")
data class GenerateContentRequest
@SafeParcelable.Constructor
constructor(
    @field:SafeParcelable.Field(id = 1, getter = "getContents")
    @param:SafeParcelable.Param(id = 1)
    val contents: List<Content>,
    @field:SafeParcelable.Field(id = 2, getter = "getTemperature")
    @param:SafeParcelable.Param(id = 2)
    val temperature: Float = 0.0f,
    @field:SafeParcelable.Field(id = 3, getter = "getTopK")
    @param:SafeParcelable.Param(id = 3)
    val topK: Int = 3,
    @field:SafeParcelable.Field(id = 4, getter = "getStopTokensList")
    @param:SafeParcelable.Param(id = 4)
    val stopTokensList: List<String> = emptyList(),
    @field:SafeParcelable.Field(id = 6, getter = "getMaxOutputTokens")
    @param:SafeParcelable.Param(id = 6)
    val maxOutputTokens: Int = 256,
    @field:SafeParcelable.Field(id = 9, getter = "getCandidateCount")
    @param:SafeParcelable.Param(id = 9)
    val candidateCount: Int = 1,
    @field:SafeParcelable.Field(id = 15, getter = "getSeed")
    @param:SafeParcelable.Param(id = 15)
    val seed: Int = 123,
) : AbstractSafeParcelable(), ModelRequest {

    override fun writeToParcel(dest: Parcel, flags: Int) {
        GenerateContentRequestParcelableCreator.writeToParcel(this, dest, flags)
    }

    /** Writes the prompt request into a bundle. */
    fun writeToBundle(bundle: Bundle) {
        bundle.putInt("message_count", contents.size)
        contents.forEachIndexed { index, content ->
            val contentBundle = Bundle()
            content.writeParcelableToBundle(contentBundle, "message_data")
            bundle.putBundle(getContentBundleKey(index), contentBundle)
        }
    }

    companion object {
        @JvmField
        val CREATOR: Parcelable.Creator<GenerateContentRequest> =
            GenerateContentRequestParcelableCreator()

        private fun getContentBundleKey(index: Int): String {
            return String.format(Locale.US, "message_%d", index)
        }
    }
}

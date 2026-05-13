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
import android.os.Parcelable
import com.android.systemui.ondeviceintelligence.safeparcel.AbstractSafeParcelable
import com.android.systemui.ondeviceintelligence.safeparcel.SafeParcelable
import com.android.systemui.ondeviceintelligence.core.ModelResponse

/**
 * The response from the [GenerativeModel] API.
 *
 * @property candidates inference result in a list of [Candidate].
 */
@SafeParcelable.Class(creator = "GenerateContentResponseParcelableCreator")
data class GenerateContentResponse
@SafeParcelable.Constructor
constructor(
    @field:SafeParcelable.Field(id = 1, getter = "getCandidates")
    @param:SafeParcelable.Param(id = 1)
    val candidates: List<Candidate>
) : AbstractSafeParcelable(), ModelResponse {

    override fun writeToParcel(dest: Parcel, flags: Int) {
        GenerateContentResponseParcelableCreator.writeToParcel(this, dest, flags)
    }

    companion object {
        @JvmField
        val CREATOR: Parcelable.Creator<GenerateContentResponse> =
            GenerateContentResponseParcelableCreator()

        fun unmarshal(bytes: ByteArray): GenerateContentResponse? {
            val p = Parcel.obtain()
            try {
                p.unmarshall(bytes, 0, bytes.size)
                p.setDataPosition(0)
                return CREATOR.createFromParcel(p)
            } catch (e: Exception) {
                return null
            } finally {
                p.recycle()
            }
        }
    }
}

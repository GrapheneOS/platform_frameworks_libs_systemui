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
import androidx.annotation.IntDef
import com.android.systemui.ondeviceintelligence.safeparcel.AbstractSafeParcelable
import com.android.systemui.ondeviceintelligence.safeparcel.SafeParcelable

/** The reason why the generation was stopped. */
@IntDef(FinishReason.STOP, FinishReason.MAX_TOKENS, FinishReason.OTHER)
annotation class FinishReason {
    companion object {
        /** Natural stop point of the model. */
        const val STOP = 0

        /** The maximum number of output tokens as specified in the request was reached. */
        const val MAX_TOKENS = 1

        /** All other reasons that stopped the generation. */
        const val OTHER = 2
    }
}

/**
 * A single candidate in a [GenerateContentResponse].
 *
 * @property text the text content of the candidate.
 * @property stopReason the stop reason of the reply.
 */
@SafeParcelable.Class(creator = "CandidateParcelableCreator")
data class Candidate
@SafeParcelable.Constructor
constructor(
    @field:SafeParcelable.Field(id = 1, getter = "getText")
    @param:SafeParcelable.Param(id = 1)
    val text: String,
    @field:SafeParcelable.Field(id = 3, getter = "getStopReason")
    @param:SafeParcelable.Param(id = 3)
    @FinishReason
    val stopReason: Int,
) : AbstractSafeParcelable() {

    override fun writeToParcel(dest: Parcel, flags: Int) {
        CandidateParcelableCreator.writeToParcel(this, dest, flags)
    }

    companion object {
        @JvmField val CREATOR: Parcelable.Creator<Candidate> = CandidateParcelableCreator()
    }
}

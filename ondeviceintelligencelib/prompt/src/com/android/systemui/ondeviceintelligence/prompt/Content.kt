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
import androidx.annotation.IntDef
import androidx.core.os.use
import com.android.systemui.ondeviceintelligence.safeparcel.AbstractSafeParcelable
import com.android.systemui.ondeviceintelligence.safeparcel.SafeParcelable

/** Role associated with [Content]. */
@IntDef(Role.USER)
annotation class Role {
    companion object {
        const val USER = 0
    }
}

/** Type associated with [Content]. */
@IntDef(Type.TEXT)
annotation class Type {
    companion object {
        const val TEXT = 0
    }
}

/**
 * The input content for the [GenerativeModel] API.
 *
 * @property content the text content of the message.
 * @property role the role of the message.
 * @property type the type of the message.
 */
@SafeParcelable.Class(creator = "ContentParcelableCreator")
data class Content
@SafeParcelable.Constructor
constructor(
    @field:SafeParcelable.Field(id = 1, getter = "getRole")
    @param:SafeParcelable.Param(id = 1)
    @Role
    val role: Int = Role.USER,
    @field:SafeParcelable.Field(id = 2, getter = "getMessage")
    @param:SafeParcelable.Param(id = 2)
    val message: String?,
    @field:SafeParcelable.Field(id = 4, getter = "getType")
    @param:SafeParcelable.Param(id = 4)
    @Type
    val type: Int = Type.TEXT,
) : AbstractSafeParcelable() {

    override fun writeToParcel(dest: Parcel, flags: Int) {
        ContentParcelableCreator.writeToParcel(this, dest, flags)
    }

    fun writeParcelableToBundle(bundle: Bundle, key: String) {
        Parcel.obtain().use {
            this.writeToParcel(it, /* flags= */ 0)
            val bytes = it.marshall()
            bundle.putByteArray(key, bytes)
        }
    }

    companion object {
        @JvmField val CREATOR: Parcelable.Creator<Content> = ContentParcelableCreator()
    }
}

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

package com.android.tunable

import android.content.Context
import android.os.Build
import android.os.Handler
import androidx.compose.runtime.State
import com.android.systemui.shared.Flags
import com.android.tunable.impl.SettingsRepository
import com.android.tunable.impl.StaticRepository
import com.google.protobuf.MessageLite
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.DisposableHandle

/**
 * Represents a reactive tunable value backed by compose state.
 *
 * [dispose] the TunableValue when no longer in use.
 *
 * @param T The type of the underlying Protobuf message.
 */
interface TunableValue<T : MessageLite> : State<T>, DisposableHandle {
    /** The unique ID of this tunable unit. */
    val id: String
}

/**
 * Defines the metadata and default state for a tunable unit.
 *
 * Instances are code-generated from the protocol buffers, do not implement manually. See
 * `tunable_definitions_gen_defaults` in soong.
 *
 * @param T The type of the underlying Protobuf message.
 */
interface TunableDefinition<T : MessageLite> {
    /** The unique ID of this tunable unit. */
    val id: String
}

/**
 * A registry for tunable units.
 *
 * Tunable units are defined by a Protobuf message and identified by a unique ID.
 *
 * The registry manages the persistence of these units and provides a reactive [State].
 */
interface TunableRegistry : DisposableHandle {
    /**
     * Retrieves the tunable protocol buffer instance.
     *
     * @param definition The generated [definition] for the tunable protocol buffer.
     * @return A [State] that updates whenever the tunable values are changed externally.
     */
    fun <T : MessageLite> getTunable(definition: TunableDefinition<T>): TunableValue<T>
}

/**
 * Creates a [TunableRegistry] instance suitable for the current runtime environment.
 *
 * If the tunable framework is only enabled on Eng/Userdebug builds, and gated via the
 * `com.android.systemui.shared.tunable` flag. If enabled, this returns an implementation backed by
 * [android.provider.Settings.Global]. Otherwise, it returns a static no-op registry.
 *
 * @param context The application context used to access the [android.content.ContentResolver].
 * @param backgroundScope A coroutine scope for offloading persistent IO operations.
 * @param handler A handler for processing content observer callbacks on the appropriate thread.
 * @return The active [TunableRegistry] instance.
 */
fun createTunableRegistry(
    context: Context,
    backgroundScope: CoroutineScope,
    handler: Handler,
): TunableRegistry {
    val isEnabled = Flags.tunable() && (Build.IS_ENG || Build.IS_USERDEBUG)

    return if (isEnabled) {
        SettingsRepository(context.contentResolver, backgroundScope, handler)
    } else {
        StaticRepository()
    }
}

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

package com.android.tunable.impl

import androidx.annotation.VisibleForTesting
import com.android.tunable.TunableDefinition
import com.android.tunable.TunableValue
import com.google.protobuf.MessageLite

/**
 * Defines a runtime-configurable tunable parameter. Instances of this class are generated
 * automatically by the codegen tool (see `tunable_definitions_gen_defaults` in soong) and should
 * not be instantiated manually.
 *
 * @property id The unique global settings key
 * @property default The fallback default protobuf message instance.
 * @property schemaBytes The binary reflection schema (DescriptorProto) used by remote clients.
 */
class TunableDefinitionImpl<T : MessageLite>
@VisibleForTesting
internal constructor(
    override val id: String,
    internal val default: T,
    internal val schemaBytes: ByteArray,
) : TunableDefinition<T>, TunableValue<T> {

    override val value: T
        get() = default

    override fun dispose() {}

    companion object {
        fun <T : MessageLite> createDefinitionInternalDoNotCallManuallyOrElse(
            id: String,
            default: T,
            schemaBytes: ByteArray,
        ): TunableDefinition<T> {
            return TunableDefinitionImpl(id, default, schemaBytes)
        }
    }
}

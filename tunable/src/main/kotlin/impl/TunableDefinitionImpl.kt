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
import com.android.tunable.proto.TunableSchema
import com.android.tunable.proto.TunableValue as TunableValueProto
import com.android.tunable.proto.TunableVersion
import com.google.protobuf.MessageLite
import com.google.protobuf.Parser

/**
 * Defines a runtime-configurable tunable parameter. Instances of this class are generated
 * automatically by the codegen tool (see `tunable_definitions_gen_defaults` in soong) and must not
 * be instantiated manually.
 */
class TunableDefinitionImpl<T : MessageLite>
@VisibleForTesting
constructor(
    override val id: String,
    internal val parser: Parser<T>,
    internal val default: T,
    internal val version: TunableVersion,
    @get:VisibleForTesting val schemaBytes: ByteArray,
) : TunableDefinition<T>, TunableValue<T> {

    override val value: T
        get() = default

    override fun dispose() {}

    internal val defaultTunableValueMessage by lazy {
        TunableValueProto.newBuilder()
            .setVersion(version)
            .setData(
                // This should use "pack()" instead of manually creating the type
                com.google.protobuf.Any.newBuilder()
                    .setTypeUrl("tunables/$id")
                    .setValue(default.toByteString())
                    .build()
            )
            .build()
    }

    companion object {
        /**
         * Factory to create a [TunableDefinition].
         *
         * Must be called only by the generated code.
         *
         * @param id The unique global settings key
         * @param schemaBytes The serialized [TunableSchema] binaries.
         * @param parser The parser to deserialize protocol buffers of type [T]
         */
        fun <T : MessageLite> createDefinitionInternalDoNotCallManuallyOrElse(
            id: String,
            schemaBytes: ByteArray,
            parser: Parser<T>,
        ): TunableDefinitionImpl<T> {

            val tunableSchema = TunableSchema.parseFrom(schemaBytes)
            val defaultValue = parser.parseFrom(tunableSchema.defaultData.value)

            return TunableDefinitionImpl(
                id = id,
                parser = parser,
                schemaBytes = schemaBytes,
                default = defaultValue,
                version = tunableSchema.version,
            )
        }
    }
}

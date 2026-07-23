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

@file:OptIn(ExperimentalAtomicApi::class)

package com.android.tunable.impl

import android.content.ContentResolver
import android.content.Context
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.provider.Settings
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.android.tunable.TunableDefinition
import com.android.tunable.TunableRegistry
import com.android.tunable.TunableValue
import com.android.tunable.impl.SettingsRepository.Companion.TAG
import com.android.tunable.proto.TunableValue as TunableValueProto
import com.google.protobuf.MessageLite
import java.io.File
import java.util.Base64.getUrlDecoder
import java.util.Base64.getUrlEncoder
import java.util.concurrent.ConcurrentHashMap
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.DisposableHandle
import kotlinx.coroutines.launch

/** Implementation of [TunableRegistry] that uses [Settings.Global] for persistence. */
internal class SettingsRepository(
    context: Context,
    private val backgroundScope: CoroutineScope,
    handler: Handler,
) : ContentObserver(handler), TunableRegistry, DisposableHandle {

    private val resolver: ContentResolver = context.contentResolver
    private val schemaDirectory =
        File(context.createDeviceProtectedStorageContext().filesDir, "tunables")
    private val tunablesById = ConcurrentHashMap<String, TunableImpl<*>>()

    init {
        resolver.registerContentObserver(Settings.Global.CONTENT_URI, true, this)
    }

    @Suppress("UNCHECKED_CAST")
    override fun <T : MessageLite> getTunable(definition: TunableDefinition<T>): TunableValue<T> {
        require(definition is TunableDefinitionImpl)

        val tunable =
            tunablesById.computeIfAbsent(definition.id) { TunableImpl(definition) }
                as TunableImpl<T>

        if (tunable.referenceCount.fetchAndAdd(1) == 0) {
            tunable.ensureInitialized(resolver, schemaDirectory, backgroundScope)
        }

        return tunable
    }

    override fun dispose() {
        resolver.unregisterContentObserver(this)
        tunablesById.clear()
    }

    override fun onChange(selfChange: Boolean, uri: Uri?) {
        super.onChange(selfChange, uri)
        if (uri == null) return

        // The last path segment of the settings URI is the actual setting key
        val changedKey = uri.lastPathSegment ?: return

        if (!changedKey.startsWith("tunable_")) return

        tunablesById[changedKey.removePrefix("tunable_")]?.updateFromSettings(resolver)
    }

    companion object {
        const val TAG = "Tunable"
    }
}

private class TunableImpl<T : MessageLite>(val definition: TunableDefinitionImpl<T>) :
    TunableValue<T> {
    val referenceCount = AtomicInt(0)

    private val state = mutableStateOf(definition.default)

    override val id: String
        get() = definition.id

    override var value: T by state
        private set

    val valueKey = "tunable_${definition.id}"

    fun updateFromSettings(resolver: ContentResolver) {
        if (referenceCount.load() == 0) return

        val existingValue = Settings.Global.getString(resolver, valueKey)
        parseValueOrNull(existingValue)?.also { value = it }
    }

    fun ensureInitialized(
        resolver: ContentResolver,
        schemaDirectory: File,
        backgroundScope: CoroutineScope,
    ) {
        val existingValue =
            Settings.Global.getString(resolver, valueKey)
                ?.let { parseValueOrNull(it) }
                ?.also { value = it }

        backgroundScope.launch {
            val schemaChanged = ensureSchemaPublished(schemaDirectory)
            if (existingValue == null || schemaChanged) {
                val encodedDefault =
                    getUrlEncoder()
                        .encodeToString(definition.defaultTunableValueMessage.toByteArray())
                Settings.Global.putString(resolver, valueKey, encodedDefault)
            }
        }
    }

    /** whether the schema was updated already. Only do this once per Tunable (schema is static) */
    private var isSchemaUpdated = false

    /** Ensures the schema on disk is updated, returns whether the schema was updated. */
    private fun ensureSchemaPublished(schemaDirectory: File): Boolean {
        if (isSchemaUpdated) return false

        isSchemaUpdated = true

        val schemaFile = File(schemaDirectory, "$id.tunable_schema.binarypb")
        val schemaChanged =
            try {
                !(schemaFile.exists() &&
                    schemaFile.readBytes().contentEquals(definition.schemaBytes))
            } catch (e: Exception) {
                Log.w(TAG, "Failed to read schema file for $id", e)
                true
            }

        // Always write the schema, that allows clients to see from the file timestamp what active
        // schemas are.
        try {
            schemaDirectory.mkdirs()
            schemaFile.writeBytes(definition.schemaBytes)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to write schema file for $id", e)
        }
        return schemaChanged
    }

    override fun dispose() {
        // For now, the Tunables are not unregistered from tunablesById to allow reuse.
        referenceCount.addAndFetch(-1)
    }

    private fun parseValueOrNull(serializedValue: String?): T? {
        if (serializedValue.isNullOrEmpty()) return null
        val tunableValue: TunableValueProto
        try {
            val bytes = getUrlDecoder().decode(serializedValue)
            tunableValue = TunableValueProto.parseFrom(bytes)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to parse value for tunable [$id]", e)
            return null
        }

        return if (tunableValue.version.revision == definition.version.revision) {
            try {
                definition.parser.parseFrom(tunableValue.data.value) as T
            } catch (e: Exception) {
                Log.w(
                    TAG,
                    "Failed to parse value for tunable [$id], " +
                        "typeUrl=${tunableValue.data.typeUrl}",
                    e,
                )
                null
            }
        } else {
            Log.i(
                TAG,
                "Tunable [$id] revision mismatch: " +
                    "expected ${definition.version.revision}, " +
                    "got ${tunableValue.version.revision}.",
            )
            null
        }
    }
}

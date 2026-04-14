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
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.provider.Settings
import android.util.Base64
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.android.tunable.TunableDefinition
import com.android.tunable.TunableRegistry
import com.android.tunable.TunableValue
import com.android.tunable.impl.SettingsRepository.Companion.TAG
import com.android.tunable.impl.SettingsRepository.Companion.TUNABLE_PROPERTY_PREFIX
import com.google.protobuf.MessageLite
import java.util.concurrent.ConcurrentHashMap
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.DisposableHandle
import kotlinx.coroutines.launch

/** Implementation of [TunableRegistry] that uses [Settings.Global] for persistence. */
internal class SettingsRepository(
    private val resolver: ContentResolver,
    private val backgroundScope: CoroutineScope,
    handler: Handler,
) : ContentObserver(handler), TunableRegistry, DisposableHandle {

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
            tunable.ensureInitialized(resolver, backgroundScope)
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

        if (!changedKey.startsWith(TUNABLE_PROPERTY_PREFIX)) return

        tunablesById[changedKey.removePrefix(TUNABLE_PROPERTY_PREFIX)]?.updateFromSettings(resolver)
    }

    companion object {
        const val TAG = "Tunable"
        const val TUNABLE_PROPERTY_PREFIX = "tunable_"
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

    val valueKey = "$TUNABLE_PROPERTY_PREFIX${definition.id}"
    val schemaKey = "$TUNABLE_PROPERTY_PREFIX${definition.id}_schema"

    fun updateFromSettings(resolver: ContentResolver) {
        if (referenceCount.load() == 0) return

        val existingValue = Settings.Global.getString(resolver, valueKey)
        parseValueOrNull(existingValue)?.also { value = it }
    }

    fun ensureInitialized(resolver: ContentResolver, backgroundScope: CoroutineScope) {
        val existingSchema = Settings.Global.getString(resolver, schemaKey)
        val schemaChanged = existingSchema != definition.schema

        val existingValue =
            Settings.Global.getString(resolver, valueKey)
                ?.let { parseValueOrNull(it) }
                ?.also { value = it }

        if (schemaChanged) {
            backgroundScope.launch {
                Settings.Global.putString(resolver, schemaKey, definition.schema)
            }
        }

        if (existingValue == null || schemaChanged) {
            backgroundScope.launch {
                val encodedDefault =
                    Base64.encodeToString(
                        definition.default.toByteArray(),
                        Base64.URL_SAFE or Base64.NO_WRAP,
                    )

                Settings.Global.putString(resolver, valueKey, encodedDefault)
            }
        }
    }

    override fun dispose() {
        // For now, the Tunables are not unregistered from tunablesById to allow reuse.
        referenceCount.addAndFetch(-1)
    }

    private fun parseValueOrNull(serializedValue: String?): T? {
        return try {
            val bytes = Base64.decode(serializedValue, Base64.URL_SAFE or Base64.NO_WRAP)
            val parser = definition.default.parserForType
            @Suppress("UNCHECKED_CAST")
            parser.parseFrom(bytes) as T
        } catch (e: Exception) {
            Log.w(TAG, "Failed to parse value for tunable [$id]", e)
            null
        }
    }
}

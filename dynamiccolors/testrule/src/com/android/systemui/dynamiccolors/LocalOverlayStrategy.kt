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

package com.android.systemui.dynamiccolors

import android.content.Context
import android.content.om.OverlayManager
import android.content.res.loader.ResourcesLoader
import android.content.res.loader.ResourcesProvider
import android.util.Log
import androidx.annotation.RequiresApi

@RequiresApi(34)
internal class LocalOverlayStrategy(
    context: Context,
    resolvedOverlayName: String,
    om: OverlayManager,
) : DeviceOverlayStrategy(context, resolvedOverlayName, om) {

    private val loaders = mutableListOf<ResourcesLoader>()
    private val providers = mutableListOf<ResourcesProvider>()

    override fun setup(groupedOverlays: Map<String, Map<String, Int>>) {
        Log.d(TAG, "Local fallback mode active. Registering locally.")
        registerOverlays(groupedOverlays)
        try {
            groupedOverlays.keys.forEach { targetPkg ->
                val infos = om.getOverlayInfosForTarget(targetPkg)
                val pkgProviders = infos.map { info -> ResourcesProvider.loadOverlay(info) }
                if (pkgProviders.isNotEmpty()) {
                    providers.addAll(pkgProviders)
                    val loader = ResourcesLoader()
                    loader.providers = pkgProviders
                    loaders.add(loader)
                    context.resources.addLoaders(loader)
                    Log.d(TAG, "Applied local overlay for $targetPkg to context resources")
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to setup local overlays", e)
            cleanup(groupedOverlays)
            throw e
        }
    }

    override fun cleanup(groupedOverlays: Map<String, Map<String, Int>>) {
        loaders.forEach { loader ->
            context.resources.removeLoaders(loader)
            loader.clearProviders()
        }
        loaders.clear()

        providers.forEach { provider ->
            try {
                provider.close()
            } catch (e: Exception) {
                Log.w(TAG, "Failed to close provider", e)
            }
        }
        providers.clear()

        try {
            unregisterOverlays(groupedOverlays.keys)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to unregister overlays during cleanup", e)
        }
    }

    companion object {
        private const val TAG = "LocalOverlayStrategy"
    }
}

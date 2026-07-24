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
import android.util.SparseIntArray
import android.widget.RemoteViews
import androidx.annotation.RequiresApi

@RequiresApi(34)
internal class RobolectricOverlayStrategy(private val context: Context) : OverlayStrategy {

    // -- Overridden methods --

    override fun setup(groupedOverlays: Map<String, Map<String, Int>>) {
        // In Robolectric, we only care about the 'android' package overlays
        val androidColors = groupedOverlays[PKG_ANDROID] ?: return
        val sparseArray = SparseIntArray(androidColors.size)
        androidColors.forEach { (resPath, colorValue) ->
            val entryName = resPath.substringAfter("/")
            val resId = context.resources.getIdentifier(entryName, "color", PKG_ANDROID)
            if (resId != 0) {
                sparseArray.put(resId, colorValue)
            }
        }
        RemoteViews.ColorResources.create(context, sparseArray)?.apply(context)
    }

    override fun cleanup(groupedOverlays: Map<String, Map<String, Int>>) {
        // No-op
    }

    companion object {
        private const val TAG = "RobolectricOverlayStrategy"
        private const val PKG_ANDROID = "android"
    }
}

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
import android.content.om.OverlayIdentifier
import android.content.om.OverlayManager
import android.os.ServiceManager
import android.util.Log
import androidx.annotation.RequiresApi

@RequiresApi(34)
internal class SystemOverlayStrategy(
    context: Context,
    resolvedOverlayName: String,
    private val cleanUpAfter: Boolean,
    om: OverlayManager,
) : DeviceOverlayStrategy(context, resolvedOverlayName, om) {

    private var registeredViaFramework = false

    // -- Overridden methods --

    override fun setup(groupedOverlays: Map<String, Map<String, Int>>) {
        val cacheHit = checkCache(groupedOverlays)
        if (cacheHit) {
            Log.i(
                TAG,
                "Stable overlays for $resolvedOverlayName are already active. Skipping registration!",
            )
            return
        }

        try {
            registerOverlaysViaShell(groupedOverlays)
            registeredViaFramework = false
        } catch (e: Exception) {
            Log.w(
                TAG,
                "Shell overlay registration failed, falling back to framework registration",
                e,
            )
            registerOverlays(groupedOverlays)
            registeredViaFramework = true
        }

        if (!doResourceValuesMatch(groupedOverlays)) {
            throw IllegalStateException(
                "SystemOverlayStrategy failed to apply overlays for $resolvedOverlayName. " +
                    "Resource values do not match expected dynamic color values."
            )
        }
    }

    private val shellOverlayManager = ShellOverlayManager(context, om)

    override fun cleanup(groupedOverlays: Map<String, Map<String, Int>>) {
        if (!cleanUpAfter) return
        try {
            if (registeredViaFramework) {
                unregisterOverlays(groupedOverlays.keys)
            } else {
                disableShellOverlays(groupedOverlays.keys)
            }
            waitForOverlaysDisabled(groupedOverlays.keys)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to unregister overlays during cleanup", e)
        }
    }

    // -- Private methods --

    private fun disableShellOverlays(targetPackages: Set<String>) {
        targetPackages.forEach { targetPkg -> shellOverlayManager.disable(getOverlayId(targetPkg)) }
    }

    private fun waitForOverlaysDisabled(targetPackages: Set<String>) {
        val creatorPackage =
            if (registeredViaFramework) context.packageName else DynamicColorsTestRule.ACTOR_SHELL
        targetPackages.forEach { targetPkg ->
            shellOverlayManager.waitForState(
                getOverlayId(targetPkg),
                creatorPackage,
                enabled = false,
            )
        }
    }

    private fun registerOverlaysViaShell(groupedOverlays: Map<String, Map<String, Int>>) {
        groupedOverlays.forEach { (targetPkg, colors) ->
            if (colors.isEmpty()) return@forEach
            val overlayId = getOverlayId(targetPkg)
            shellOverlayManager.disable(overlayId)

            shellOverlayManager.fabricate(targetPkg, overlayId, colors)
            shellOverlayManager.enable(overlayId)

            Log.d(TAG, "Fabricated and enabled overlay $overlayId via inline shell args")
        }
        waitForOverlaysToPropagate(groupedOverlays)
    }

    private fun checkCache(groupedOverlays: Map<String, Map<String, Int>>): Boolean {
        if (ServiceManager.getService(Context.OVERLAY_SERVICE) == null) {
            Log.d(TAG, "Cache miss: OverlayManagerService is not available (local fallback mode)")
            return false
        }
        if (!areAllOverlaysEnabled(groupedOverlays.keys)) {
            Log.d(TAG, "Cache miss: Some overlays are not enabled")
            return false
        }
        return doResourceValuesMatch(groupedOverlays)
    }

    private fun areAllOverlaysEnabled(targetPackages: Set<String>): Boolean {
        return targetPackages.all { targetPkg ->
            val overlayId = getOverlayId(targetPkg)
            val shellIdentifier = OverlayIdentifier("com.android.shell", overlayId)
            val appIdentifier = OverlayIdentifier(context.packageName, overlayId)
            try {
                val shellInfo = om.getOverlayInfo(shellIdentifier, context.user)
                val appInfo = om.getOverlayInfo(appIdentifier, context.user)
                (shellInfo != null && shellInfo.isEnabled) || (appInfo != null && appInfo.isEnabled)
            } catch (e: Exception) {
                false
            }
        }
    }

    private fun doResourceValuesMatch(groupedOverlays: Map<String, Map<String, Int>>): Boolean {
        val resources = context.resources
        return groupedOverlays.all { (targetPkg, colors) ->
            colors.all { (resPath, expectedValue) ->
                val entryName = resPath.substringAfter("/")
                val resId = resources.getIdentifier(entryName, "color", targetPkg)
                if (resId == 0) return@all false
                try {
                    val actualValue = resources.getColor(resId, null)
                    val match = actualValue == expectedValue
                    if (!match) {
                        Log.d(
                            TAG,
                            "Cache miss: Color mismatch for $entryName. Expected: 0x${"%08X".format(expectedValue)}, Actual: 0x${"%08X".format(actualValue)}",
                        )
                    }
                    match
                } catch (e: Exception) {
                    false
                }
            }
        }
    }

    companion object {
        private const val TAG = "SystemOverlayStrategy"

        @JvmStatic
        fun cleanUp(context: Context, targetPackages: List<String>, overlayName: String) {
            val om = context.getSystemService(OverlayManager::class.java)
            if (om == null) {
                Log.w(TAG, "OverlayManager not available during cleanup")
                return
            }
            ShellOverlayManager(context, om).cleanUp(targetPackages, overlayName)
        }
    }
}

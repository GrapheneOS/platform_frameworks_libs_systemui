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
import android.os.ParcelFileDescriptor
import android.os.ServiceManager
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.test.platform.app.InstrumentationRegistry

@RequiresApi(34)
internal class SystemOverlayStrategy(
    context: Context,
    resolvedOverlayName: String,
    private val cleanUpAfter: Boolean,
    om: OverlayManager,
) : DeviceOverlayStrategy(context, resolvedOverlayName, om) {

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
        } catch (e: Exception) {
            Log.w(
                TAG,
                "Shell overlay registration failed, falling back to framework registration",
                e,
            )
            registerOverlays(groupedOverlays)
        }
    }

    override fun cleanup(groupedOverlays: Map<String, Map<String, Int>>) {
        if (cleanUpAfter) {
            try {
                unregisterOverlaysViaShell(groupedOverlays.keys)
            } catch (e: Exception) {
                Log.w(TAG, "Failed to unregister overlays during cleanup", e)
            }
        }
    }

    private fun registerOverlaysViaShell(groupedOverlays: Map<String, Map<String, Int>>) {
        groupedOverlays.forEach { (targetPkg, colors) ->
            if (colors.isEmpty()) return@forEach
            val overlayId = getOverlayId(targetPkg)
            unregisterOverlaysViaShell(setOf(targetPkg))

            val itemsCmd =
                colors.entries.joinToString(" ") { (resPath, colorValue) ->
                    val hexVal = String.format("0x%08X", colorValue)
                    "$resPath 0x1c $hexVal"
                }

            val fabOut =
                executeShellCmd(
                    "su root /system/bin/cmd overlay fabricate --target $targetPkg --name $overlayId $itemsCmd"
                )
            val enableOut =
                executeShellCmd(
                    "su root /system/bin/cmd overlay enable --user 0 com.android.shell:$overlayId"
                )
            Log.d(
                TAG,
                "Fabricated and enabled overlay $overlayId via inline shell args: fab=$fabOut, enable=$enableOut",
            )
        }
        waitForOverlaysToPropagate(groupedOverlays)
    }

    private fun unregisterOverlaysViaShell(targetPackages: Set<String>) {
        targetPackages.forEach { targetPkg ->
            val overlayId = getOverlayId(targetPkg)
            val applyCmd =
                "su root /system/bin/cmd overlay disable --user 0 com.android.shell:$overlayId"
            executeShellCmd(applyCmd)
        }
    }

    private fun executeShellCmd(cmd: String): String {
        val uiAutomation = InstrumentationRegistry.getInstrumentation().uiAutomation
        val pfd = uiAutomation.executeShellCommand(cmd)
        return ParcelFileDescriptor.AutoCloseInputStream(pfd).bufferedReader().use { it.readText() }
    }

    private fun checkCache(groupedOverlays: Map<String, Map<String, Int>>): Boolean {
        if (ServiceManager.getService(Context.OVERLAY_SERVICE) == null) {
            Log.d(TAG, "Cache miss: OverlayManagerService is not available (local fallback mode)")
            return false
        }

        val allEnabled =
            groupedOverlays.keys.all { targetPkg ->
                val overlayId = getOverlayId(targetPkg)
                val shellIdentifier = OverlayIdentifier("com.android.shell", overlayId)
                val appIdentifier = OverlayIdentifier(context.packageName, overlayId)
                try {
                    val shellInfo = om.getOverlayInfo(shellIdentifier, context.user)
                    val appInfo = om.getOverlayInfo(appIdentifier, context.user)
                    (shellInfo != null && shellInfo.isEnabled) ||
                        (appInfo != null && appInfo.isEnabled)
                } catch (e: Exception) {
                    false
                }
            }
        if (!allEnabled) {
            Log.d(TAG, "Cache miss: Some overlays are not enabled")
            return false
        }

        val resources = context.resources
        val valuesMatch = groupedOverlays.all { (targetPkg, colors) ->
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

        return valuesMatch
    }

    companion object {
        private const val TAG = "SystemOverlayStrategy"
    }
}

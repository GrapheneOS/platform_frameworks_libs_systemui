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
import android.content.om.FabricatedOverlay
import android.content.om.OverlayIdentifier
import android.content.om.OverlayManager
import android.content.om.OverlayManagerTransaction
import android.content.res.Resources
import android.util.Log
import android.util.TypedValue
import androidx.annotation.RequiresApi
import androidx.test.platform.app.InstrumentationRegistry

/**
 * Base class for device-side [OverlayStrategy] implementations.
 *
 * This class handles the shared logic for registering and unregistering [FabricatedOverlay]s
 * system-wide using the [OverlayManager] service. It manages the necessary shell permissions
 * (`CHANGE_OVERLAY_PACKAGES`) required to perform these operations.
 */
@RequiresApi(34)
internal abstract class DeviceOverlayStrategy(
    protected val context: Context,
    protected val resolvedOverlayName: String,
    protected val om: OverlayManager,
) : OverlayStrategy {

    // -- Protected methods --

    protected fun registerOverlays(groupedOverlays: Map<String, Map<String, Int>>) {
        val uiAutomation = InstrumentationRegistry.getInstrumentation().uiAutomation
        uiAutomation.adoptShellPermissionIdentity(PERMISSION_CHANGE_OVERLAY_PACKAGES)
        try {
            val transaction = buildRegisterTransaction(groupedOverlays)
            om.commit(transaction)
            Log.d(
                TAG,
                "Successfully committed overlay transaction for packages: ${groupedOverlays.keys}",
            )
        } catch (e: Exception) {
            Log.e(TAG, "Overlay commit failed.", e)
            throw e
        } finally {
            uiAutomation.dropShellPermissionIdentity()
        }
    }

    protected fun unregisterOverlays(targetPackages: Set<String>) {
        val uiAutomation = InstrumentationRegistry.getInstrumentation().uiAutomation
        uiAutomation.adoptShellPermissionIdentity(PERMISSION_CHANGE_OVERLAY_PACKAGES)
        try {
            val transaction = buildUnregisterTransaction(targetPackages)
            om.commit(transaction)
        } catch (e: SecurityException) {
            Log.e(TAG, "Overlay unregistration failed.", e)
            throw e
        } finally {
            uiAutomation.dropShellPermissionIdentity()
        }
    }

    protected fun getResourcesForPackage(targetPkg: String): Resources {
        if (targetPkg == "android") {
            try {
                return context.createPackageContext("android", 0).resources
            } catch (e: Exception) {
                Log.w(
                    TAG,
                    "Failed to create package context for android, falling back to context resources",
                    e,
                )
            }
        }
        return context.resources
    }

    protected fun doResourceValuesMatch(groupedOverlays: Map<String, Map<String, Int>>): Boolean {
        return groupedOverlays.all { (targetPkg, colors) ->
            val resources = getResourcesForPackage(targetPkg)
            colors.all { (resPath, expectedValue) ->
                val entryName = resPath.substringAfter("/")
                val resId = resources.getIdentifier(entryName, "color", targetPkg)
                if (resId == 0) {
                    Log.w(
                        TAG,
                        "Resource not found for $entryName in $targetPkg, skipping validation.",
                    )
                    return@all true
                }
                try {
                    val actualValue = resources.getColor(resId, null)
                    val match = actualValue == expectedValue
                    if (!match) {
                        Log.d(
                            TAG,
                            "Color mismatch for $entryName in $targetPkg. " +
                                "Expected: 0x${"%08X".format(expectedValue)}, Actual: 0x${"%08X".format(actualValue)}",
                        )
                    }
                    match
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to get color for $entryName in $targetPkg", e)
                    false
                }
            }
        }
    }

    protected fun waitForOverlaysToPropagate(groupedOverlays: Map<String, Map<String, Int>>) {
        val startTime = System.currentTimeMillis()
        val timeoutMs = 500L

        while (System.currentTimeMillis() - startTime < timeoutMs) {
            if (doResourceValuesMatch(groupedOverlays)) {
                return
            }
            try {
                Thread.sleep(10)
            } catch (ignored: Exception) {}
        }
    }

    protected fun getOverlayId(targetPackage: String): String {
        return "${resolvedOverlayName}_${targetPackage.replace(".", "_")}"
    }

    // -- Private methods --

    private fun buildRegisterTransaction(
        groupedOverlays: Map<String, Map<String, Int>>
    ): OverlayManagerTransaction {
        val builder = OverlayManagerTransaction.Builder()
        groupedOverlays.forEach { (targetPkg, colors) ->
            val overlay = createFabricatedOverlay(targetPkg, colors)
            if (overlay != null) {
                builder.registerFabricatedOverlay(overlay)
                builder.setEnabled(overlay.identifier, true)
            }
        }
        return builder.build()
    }

    open fun createFabricatedOverlay(
        targetPkg: String,
        colors: Map<String, Int>,
    ): FabricatedOverlay? {
        var entriesAdded = 0
        val builder =
            FabricatedOverlay.Builder(context.packageName, getOverlayId(targetPkg), targetPkg)
        Log.d(TAG, "Building overlay for target package: $targetPkg")
        colors.forEach { (resName, colorValue) ->
            try {
                val qualifiedResName =
                    if (resName.contains(':')) {
                        resName
                    } else {
                        "$targetPkg:$resName"
                    }
                Log.d(TAG, "Setting resource: $qualifiedResName = 0x${"%08X".format(colorValue)}")
                builder.setResourceValue(
                    qualifiedResName,
                    TypedValue.TYPE_INT_COLOR_ARGB8,
                    colorValue,
                    null,
                )
                entriesAdded++
            } catch (e: Exception) {
                Log.w(TAG, "Failed to set resource $resName for overlay", e)
            }
        }
        return if (entriesAdded > 0) builder.build() else null
    }

    private fun buildUnregisterTransaction(targetPackages: Set<String>): OverlayManagerTransaction {
        val builder = OverlayManagerTransaction.Builder()
        targetPackages.forEach { targetPkg ->
            val identifier = OverlayIdentifier(context.packageName, getOverlayId(targetPkg))
            builder.setEnabled(identifier, false)
            builder.unregisterFabricatedOverlay(identifier)
        }
        return builder.build()
    }

    companion object {
        private const val TAG = "DeviceOverlayStrategy"
        private const val PERMISSION_CHANGE_OVERLAY_PACKAGES =
            "android.permission.CHANGE_OVERLAY_PACKAGES"
    }
}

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
import android.util.Log
import android.util.TypedValue
import androidx.annotation.RequiresApi
import androidx.test.platform.app.InstrumentationRegistry

@RequiresApi(34)
internal interface OverlayStrategy {
    fun setup(groupedOverlays: Map<String, Map<String, Int>>)

    fun cleanup(groupedOverlays: Map<String, Map<String, Int>>)
}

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
        } catch (e: SecurityException) {
            Log.e(
                TAG,
                "Overlay commit failed. Ensure test runner possesses CHANGE_OVERLAY_PACKAGES permission.",
                e,
            )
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

    private fun buildRegisterTransaction(
        groupedOverlays: Map<String, Map<String, Int>>
    ): OverlayManagerTransaction {
        return OverlayManagerTransaction.Builder()
            .apply {
                groupedOverlays.forEach { (targetPkg, colors) ->
                    var entriesAdded = 0
                    val fabricatedOverlay =
                        FabricatedOverlay.Builder(
                                context.packageName,
                                getOverlayId(targetPkg),
                                targetPkg,
                            )
                            .apply {
                                colors.forEach { (resName, colorValue) ->
                                    try {
                                        setResourceValue(
                                            resName,
                                            TypedValue.TYPE_INT_COLOR_ARGB8,
                                            colorValue,
                                            null,
                                        )
                                        entriesAdded++
                                    } catch (e: Exception) {
                                        Log.w(TAG, "Failed to set resource $resName for overlay", e)
                                    }
                                }
                            }
                            .build()
                    if (entriesAdded > 0) {
                        registerFabricatedOverlay(fabricatedOverlay)
                        setEnabled(fabricatedOverlay.identifier, true)
                    }
                }
            }
            .build()
    }

    private fun buildUnregisterTransaction(targetPackages: Set<String>): OverlayManagerTransaction {
        return OverlayManagerTransaction.Builder()
            .apply {
                targetPackages.forEach { targetPkg ->
                    val identifier = OverlayIdentifier(context.packageName, getOverlayId(targetPkg))
                    setEnabled(identifier, false)
                    unregisterFabricatedOverlay(identifier)
                }
            }
            .build()
    }

    protected fun waitForOverlaysToPropagate(groupedOverlays: Map<String, Map<String, Int>>) {
        val startTime = System.currentTimeMillis()
        val timeoutMs = 500L
        val resources = context.resources

        while (System.currentTimeMillis() - startTime < timeoutMs) {
            val allMatched = groupedOverlays.all { (targetPkg, colors) ->
                colors.all { (resPath, expectedValue) ->
                    val entryName = resPath.substringAfter("/")
                    val resId = resources.getIdentifier(entryName, "color", targetPkg)
                    if (resId == 0) true
                    else {
                        try {
                            resources.getColor(resId, null) == expectedValue
                        } catch (e: Exception) {
                            false
                        }
                    }
                }
            }
            if (allMatched) {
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

    companion object {
        private const val TAG = "DeviceOverlayStrategy"
        private const val PERMISSION_CHANGE_OVERLAY_PACKAGES =
            "android.permission.CHANGE_OVERLAY_PACKAGES"
    }
}

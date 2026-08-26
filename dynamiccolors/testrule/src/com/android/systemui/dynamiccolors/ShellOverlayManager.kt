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
import android.os.UserManager
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.test.platform.app.InstrumentationRegistry

/**
 * Helper class to manage overlays via shell commands. Encapsulates deadlock-safe command execution
 * and OMS polling.
 */
@RequiresApi(34)
internal class ShellOverlayManager(private val context: Context, private val om: OverlayManager) {
    private val uiAutomation = InstrumentationRegistry.getInstrumentation().uiAutomation

    private fun getTargetUserIds(): List<Int> {
        val userManager = context.getSystemService(UserManager::class.java)
        return userManager?.userProfiles?.map { it.identifier } ?: listOf(context.user.identifier)
    }

    // We write to /data/system/ because the system server can read it, but cannot read our app's
    // cache directory.
    // The app cannot write to /data/system/ directly, so we use UiAutomation (which has root
    // permissions) to write it.
    // We use `tee` instead of `>` because the shell command parser has bugs with spaces and
    // redirection.
    fun fabricate(targetPackage: String, name: String, colors: Map<String, Int>) {
        if (colors.isEmpty()) return

        val xmlContent = buildOverlayXml(colors)
        val tempXmlPath = "/data/system/temp_${name}.xml"

        Log.d(TAG, "Writing XML to $tempXmlPath using tee")
        val writeResult = executeShellCmdRwe("tee $tempXmlPath", xmlContent)
        if (writeResult.stderr.trim().isNotEmpty()) {
            throw RuntimeException("Failed to write temp XML using tee: ${writeResult.stderr}")
        }

        val cmd =
            "/system/bin/cmd overlay fabricate --target $targetPackage --name $name --file $tempXmlPath"
        Log.d(TAG, "Running fab cmd: $cmd")
        val result = executeShellCmdRwe(cmd)

        // Clean up immediately after fabrication attempt
        Log.d(TAG, "Cleaning up $tempXmlPath")
        executeShellCmdRwe("rm $tempXmlPath")

        if (result.stderr.trim().isNotEmpty()) {
            throw RuntimeException("Fabrication failed: ${result.stderr}")
        }
    }

    private fun buildOverlayXml(colors: Map<String, Int>): String {
        val xmlBuilder = StringBuilder()
        xmlBuilder.append("<overlay>\n")
        colors.forEach { (resPath, colorValue) ->
            val hexVal = String.format("0x%08X", colorValue)
            val cleanResPath =
                if (resPath.contains(':')) {
                    resPath.substringAfter(':')
                } else {
                    resPath
                }
            xmlBuilder.append("  <item target=\"$cleanResPath\" value=\"$hexVal\" />\n")
        }
        xmlBuilder.append("</overlay>")
        return xmlBuilder.toString()
    }

    fun enable(overlayId: String) {
        val currentUserId = context.user.identifier
        var currentUserError: String? = null

        for (userId in getTargetUserIds()) {
            val cmd =
                "/system/bin/cmd overlay enable --user $userId ${DynamicColorsTestRule.ACTOR_SHELL}:$overlayId"
            Log.d(TAG, "Running enable cmd: $cmd")
            val result = executeShellCmdRwe(cmd)
            if (result.stderr.trim().isNotEmpty()) {
                if (userId == currentUserId) {
                    // Record error for the active test user to throw after the loop.
                    currentUserError = result.stderr
                } else {
                    Log.w(TAG, "Enable failed for child profile user $userId: ${result.stderr}")
                }
            }
        }

        if (currentUserError != null) {
            throw RuntimeException(
                "Enable failed for current user $currentUserId: $currentUserError"
            )
        }
    }

    fun disable(overlayId: String, ownerPackage: String = DynamicColorsTestRule.ACTOR_SHELL) {
        for (userId in getTargetUserIds()) {
            val cmd = "/system/bin/cmd overlay disable --user $userId $ownerPackage:$overlayId"
            Log.d(TAG, "Running disable cmd: $cmd")
            val result = executeShellCmdRwe(cmd)
            if (result.stderr.trim().isNotEmpty()) {
                Log.w(TAG, "Disable failed for user $userId: ${result.stderr}")
            }
        }
    }

    fun waitForState(
        overlayId: String,
        ownerPackage: String,
        enabled: Boolean,
        timeoutMs: Long = 1000L,
    ): Boolean {
        val identifier = OverlayIdentifier(ownerPackage, overlayId)
        val user = context.user
        val startTime = System.currentTimeMillis()

        while (System.currentTimeMillis() - startTime < timeoutMs) {
            val info = om.getOverlayInfo(identifier, user)
            val isCurrentlyEnabled = info?.isEnabled() ?: false
            if (isCurrentlyEnabled == enabled || (info == null && !enabled)) {
                return true
            }
            try {
                Thread.sleep(10)
            } catch (ignored: Exception) {}
        }
        Log.w(
            TAG,
            "Timed out waiting for overlay $overlayId (owned by $ownerPackage) to be " +
                if (enabled) "enabled" else "disabled",
        )
        return false
    }

    fun cleanUp(targetPackages: List<String>, overlayName: String) {
        uiAutomation.adoptShellPermissionIdentity("android.permission.CHANGE_OVERLAY_PACKAGES")
        try {
            val transaction =
                android.content.om.OverlayManagerTransaction.Builder()
                    .apply {
                        targetPackages.forEach { targetPkg ->
                            val pkgSuffix = targetPkg.replace(".", "_")
                            DynamicColorsVersion.values().forEach { version ->
                                if (version != DynamicColorsVersion.LEGACY) {
                                    val overlayId =
                                        "${overlayName}_${version.name.lowercase()}_$pkgSuffix"
                                    val identifier =
                                        OverlayIdentifier(context.packageName, overlayId)
                                    setEnabled(identifier, false)
                                    unregisterFabricatedOverlay(identifier)
                                }
                            }
                        }
                    }
                    .build()
            om.commit(transaction)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to cleanup app-owned overlays via OverlayManager", e)
        } finally {
            uiAutomation.dropShellPermissionIdentity()
        }

        targetPackages.forEach { targetPkg ->
            val pkgSuffix = targetPkg.replace(".", "_")
            DynamicColorsVersion.values().forEach { version ->
                if (version != DynamicColorsVersion.LEGACY) {
                    val overlayId = "${overlayName}_${version.name.lowercase()}_$pkgSuffix"
                    try {
                        disable(overlayId)
                    } catch (e: Exception) {
                        Log.w(
                            TAG,
                            "Failed disabling shell overlay $overlayId during manual cleanUp",
                            e,
                        )
                    }
                }
            }
        }
    }

    /**
     * Executes a shell command with system privileges and returns [ShellResult].
     *
     * We wrap [UiAutomation.executeShellCommandRwe] here instead of calling it directly to avoid
     * duplicating low-level stream boilerplate (unpacking raw file descriptors, streaming stdin,
     * and reading stdout/stderr on concurrent background threads to prevent IPC deadlocks).
     */
    private fun executeShellCmdRwe(cmd: String, stdinInput: String? = null): ShellResult {
        // Step 1: Run shell command and get raw file descriptors for stdout, stdin, and stderr
        val (stdoutPfd, stdinPfd, stderrPfd) = uiAutomation.executeShellCommandRwe(cmd)

        // Step 2: Start background threads to drain stdout and stderr buffers continuously
        val stdoutVal = java.lang.StringBuilder()
        val stdoutReader = ParcelFileDescriptor.AutoCloseInputStream(stdoutPfd).bufferedReader()
        val stdoutThread = Thread {
            try {
                stdoutReader.use { stdoutVal.append(it.readText()) }
            } catch (e: Exception) {
                Log.e(TAG, "Error reading stdout", e)
            }
        }

        val stderrVal = java.lang.StringBuilder()
        val stderrReader = ParcelFileDescriptor.AutoCloseInputStream(stderrPfd).bufferedReader()
        val stderrThread = Thread {
            try {
                stderrReader.use { stderrVal.append(it.readText()) }
            } catch (e: Exception) {
                Log.e(TAG, "Error reading stderr", e)
            }
        }

        stdoutThread.start()
        stderrThread.start()

        // Step 3: Write input payload to stdin if provided, otherwise close stdin
        val stdinWriter = ParcelFileDescriptor.AutoCloseOutputStream(stdinPfd).bufferedWriter()
        if (stdinInput != null) {
            try {
                stdinWriter.use { it.write(stdinInput) }
            } catch (e: Exception) {
                Log.e(TAG, "Error writing to stdin", e)
            }
        } else {
            try {
                stdinWriter.close()
            } catch (e: Exception) {
                Log.w(TAG, "Failed to close stdin", e)
            }
        }

        // Step 4: Wait until both stdout and stderr threads finish reading
        try {
            stdoutThread.join()
            stderrThread.join()
        } catch (e: InterruptedException) {
            Log.e(TAG, "Interrupted waiting for command output threads", e)
            Thread.currentThread().interrupt()
        }

        // Step 5: Return collected stdout and stderr text
        return ShellResult(stdoutVal.toString(), stderrVal.toString())
    }

    private class ShellResult(val stdout: String, val stderr: String)

    companion object {
        private const val TAG = "ShellOverlayManager"
    }
}

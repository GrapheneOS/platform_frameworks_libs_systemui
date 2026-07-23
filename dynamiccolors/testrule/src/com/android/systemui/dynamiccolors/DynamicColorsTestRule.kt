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

import android.annotation.SuppressLint
import android.content.Context
import android.content.om.OverlayManager
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement

/**
 * The color palette version to load.
 *
 * When system color tokens are updated, unit tests (`DynamicColorsTestRuleTest`) will fail due to
 * token mismatches with the platform output. The failed test will automatically generate an updated
 * XML spec file (e.g. `baked_colors_v2.xml`) and save it to the device files directory. Pull this
 * generated file, place it in `res/xml/`, and add a new enum entry here (e.g.
 * `V2("baked_colors_v2")`).
 */
enum class DynamicColorsVersion(val xmlResName: String) {
    LEGACY(""),
    V1("baked_colors_v1"),
}

/**
 * A JUnit test rule to make dynamic colors stable for screenshot tests. It loads colors from a flat
 * XML file, and applies them to the device using [FabricatedOverlay]. Any new colors added to the
 * system that are not part of the predefined colors will be filled with cyan.
 *
 * This works for both public colors (android:color/) and private/custom colors.
 *
 * @param version The color version to load (like V1 or V2). New versions are added when the
 *   system's color palette is updated.
 * @param targetPackage The app package to overlay (like "com.android.systemui"). If null, it
 *   automatically targets the test app.
 * @param overlayName The name of the fabricated overlay on the device.
 * @param cleanUpAfter Whether to automatically unregister the overlays after the test/class
 *   finishes.
 */
@SuppressLint("NewApi", "VisibleForTests")
@RequiresApi(34)
class DynamicColorsTestRule
@JvmOverloads
constructor(
    private val version: DynamicColorsVersion = DynamicColorsVersion.LEGACY,
    private val targetPackage: String? = null,
    private val overlayName: String = DEFAULT_OVERLAY_NAME,
    private val cleanUpAfter: Boolean = false,
) : TestRule {

    private lateinit var context: Context

    // ============================================================================================
    // Rule Lifecycle
    // ============================================================================================

    override fun apply(base: Statement, description: Description): Statement {
        if (version == DynamicColorsVersion.LEGACY) {
            // Fallback path to use the legacy MaterialYouColorsRule.
            // We use reflection here to avoid a compile-time circular dependency:
            // platform-screenshot-diff-core (which contains MaterialYouColorsRule) depends on
            // this library (dynamiccolors-testrule).
            // TODO(b/508208670): Remove this fallback path once all tests are migrated to V1.
            return try {
                val clazz = Class.forName("platform.test.screenshot.MaterialYouColorsRule")
                val constructor = clazz.getConstructor()
                val legacyRule = constructor.newInstance() as TestRule
                legacyRule.apply(base, description)
            } catch (e: Exception) {
                throw RuntimeException(
                    "Failed to load legacy MaterialYouColorsRule via reflection. " +
                        "Make sure platform-screenshot-diff-core is linked in your test.",
                    e,
                )
            }
        }

        return object : Statement() {
            override fun evaluate() {
                val isRobolectric = Build.FINGERPRINT.contains("robolectric")
                context =
                    if (isRobolectric) {
                        ApplicationProvider.getApplicationContext()
                    } else {
                        InstrumentationRegistry.getInstrumentation().targetContext
                    }

                val strategy = getOverlayStrategy(context, isRobolectric)
                Log.i(TAG, "Selected Overlay Strategy: ${strategy.javaClass.simpleName}")

                val palette = PaletteGenerator(context).generate(version)

                strategy.setup(palette)
                try {
                    base.evaluate()
                } finally {
                    strategy.cleanup(palette)
                }
            }
        }
    }

    private fun getOverlayStrategy(context: Context, isRobolectric: Boolean): OverlayStrategy {
        if (isRobolectric) {
            return RobolectricOverlayStrategy(context)
        }

        val om = context.getSystemService(OverlayManager::class.java)!!
        val resolvedOverlayName = "${overlayName}_${version.name.lowercase()}"

        return SystemOverlayStrategy(context, resolvedOverlayName, cleanUpAfter, om)
    }

    // ============================================================================================
    // Public Constants & Static Initialization (Companion Object)
    // ============================================================================================

    companion object {
        private const val TAG = "DynamicColorsTestRule"

        private const val PKG_ANDROID = "android"
        private const val DEFAULT_OVERLAY_NAME = "DynamicColorsStableOverlay"
        internal const val ACTOR_SHELL = "com.android.shell"

        /** Clean up and unregister any applied overlays for the specified target packages. */
        @JvmStatic
        fun cleanUp(
            context: Context,
            targetPackages: List<String> = listOf(PKG_ANDROID),
            overlayName: String = DEFAULT_OVERLAY_NAME,
        ) {
            val instrumentation = InstrumentationRegistry.getInstrumentation()
            targetPackages.forEach { targetPkg ->
                val pkgSuffix = targetPkg.replace(".", "_")
                DynamicColorsVersion.values().forEach { version ->
                    if (version != DynamicColorsVersion.LEGACY) {
                        val overlayId = "${overlayName}_${version.name.lowercase()}_$pkgSuffix"
                        try {
                            val p =
                                instrumentation.uiAutomation.executeShellCommand(
                                    "su root /system/bin/cmd overlay disable --user 0 com.android.shell:$overlayId"
                                )
                            p.close()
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
    }
}

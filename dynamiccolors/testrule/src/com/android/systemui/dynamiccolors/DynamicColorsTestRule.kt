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
import android.app.Instrumentation
import android.app.ThemeManager
import android.content.Context
import android.content.om.FabricatedOverlay
import android.content.om.OverlayIdentifier
import android.content.om.OverlayManager
import android.content.om.OverlayManagerTransaction
import android.content.res.XmlResourceParser
import android.content.theming.ThemeInfo
import android.content.theming.ThemeStyle
import android.graphics.Color
import android.os.Build
import android.util.Log
import android.util.SparseIntArray
import android.util.TypedValue
import android.widget.RemoteViews
import androidx.test.platform.app.InstrumentationRegistry
import com.google.ux.material.libmonet.dynamiccolor.DynamicScheme
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement
import org.xmlpull.v1.XmlPullParser

/**
 * The color palette version to load. New versions (like V3, V4) are added here when the system's
 * color palette is updated.
 */
enum class DynamicColorsVersion {
    LEGACY,
    V1,
}

/**
 * A JUnit test rule to make dynamic colors stable for screenshot tests. It loads colors from a flat
 * XML file, and applies them to the device using [FabricatedOverlay].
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
@android.annotation.TargetApi(34)
class DynamicColorsTestRule(
    private val version: DynamicColorsVersion = DynamicColorsVersion.LEGACY,
    private val targetPackage: String? = null,
    private val overlayName: String = DEFAULT_OVERLAY_NAME,
    private val cleanUpAfter: Boolean = true,
) : TestRule {

    private lateinit var context: Context
    private lateinit var resContext: Context
    private lateinit var pkgToOverlay: String
    private var xmlResId: Int = 0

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
                val instrumentation = InstrumentationRegistry.getInstrumentation()
                context = instrumentation.targetContext
                pkgToOverlay = targetPackage ?: context.packageName

                if (Build.FINGERPRINT.contains("robolectric")) {
                    applyRobolectricFallback()
                    base.evaluate()
                    return
                }

                val (resolvedResContext, resolvedXmlResId) = findXmlResource()
                resContext = resolvedResContext
                xmlResId = resolvedXmlResId

                val groupedOverlays = getGroupedOverlays()

                registerOverlays(instrumentation, groupedOverlays)

                // Wait for the asynchronous overlay asset path reloading to fully propagate
                // system-wide before running test evaluation
                waitForOverlaysToPropagate(groupedOverlays)
                try {
                    base.evaluate()
                } finally {
                    if (cleanUpAfter) {
                        unregisterOverlays(instrumentation, groupedOverlays.keys)
                    }
                }
            }
        }
    }

    // ============================================================================================
    // Resource Specification Lookup & Parsing (Private Instance Methods)
    // ============================================================================================

    /**
     * Fallback for Robolectric where FabricatedOverlay/OverlayManager is not supported. Applies
     * colors using RemoteViews.ColorResources.
     */
    private fun applyRobolectricFallback() {
        val (resolvedResContext, resolvedXmlResId) = findXmlResource()
        resContext = resolvedResContext
        xmlResId = resolvedXmlResId

        val groupedOverlays = getGroupedOverlays()
        val androidColors = groupedOverlays[PKG_ANDROID] ?: return
        val sparseArray = SparseIntArray(androidColors.size)
        androidColors.forEach { (resPath, colorValue) ->
            val name = resPath.substringAfter("$PKG_ANDROID:color/")
            val resId = context.resources.getIdentifier(name, "color", PKG_ANDROID)
            if (resId != 0) {
                sparseArray.put(resId, colorValue)
            }
        }
        RemoteViews.ColorResources.create(context, sparseArray)?.apply(context)
    }

    /**
     * Locates the XML resource ID containing the stable Material You color overrides. Returns a
     * Pair of the Context containing the resources and the resolved resource ID.
     */
    private fun findXmlResource(): Pair<Context, Int> {
        val xmlResName = RES_PREFIX_BAKED_COLORS + version.name.lowercase()

        fun tryResolve(ctx: Context, pkg: String): Pair<Context, Int>? {
            val id = ctx.resources.getIdentifier(xmlResName, "xml", pkg)
            return if (id != 0) ctx to id else null
        }

        return tryResolve(context, "com.android.systemui.dynamiccolors")
            ?: tryResolve(context, context.packageName)
            ?: try {
                InstrumentationRegistry.getInstrumentation().context?.let { ctx ->
                    tryResolve(ctx, ctx.packageName)
                }
            } catch (e: Exception) {
                Log.d(TAG, "Failed to check instrumentation context for resources", e)
                null
            }
            ?: throw IllegalArgumentException("Failed to find XML resource for $xmlResName")
    }

    /**
     * Loads color overrides from XML, completes missing platform tokens with fallback cyan, and
     * groups the resolved color values by their target package namespaces.
     *
     * Example returned map entry structure: `{ "android" -> {
     * "android:color/system_neutral1_100_light" -> -2562838 } }`
     */
    private fun getGroupedOverlays(): Map<String, Map<String, Int>> {
        val baseMap = loadColorsFromXml()
        val overlayMap = completeWithCyan(baseMap)

        val groupedOverlays = mutableMapOf<String, MutableMap<String, Int>>()
        overlayMap.forEach { (resPath, colorValue) ->
            val parts = resPath.split(":")
            if (parts.size == 2) {
                val targetPkg = parts[0]
                groupedOverlays.getOrPut(targetPkg) { mutableMapOf() }[resPath] = colorValue
            }
        }
        return groupedOverlays
    }

    /** Loads flat color specifications from the specified XML resource ID. */
    private fun loadColorsFromXml(): Map<String, Int> =
        try {
            val result = mutableMapOf<String, Int>()

            // Local function to handle a single tag and flatten the nesting
            fun processColorTag(parser: XmlResourceParser) {
                val name = parser.getAttributeValue(null, "name") ?: return
                val value = parser.getAttributeValue(null, "value") ?: return
                Log.d(TAG, "Parsed XML tag: name=$name, value=$value")

                val targetResId = resContext.resources.getIdentifier(name, "color", PKG_ANDROID)
                if (targetResId == 0) {
                    Log.d(TAG, "Failed to resolve targetResId for $name under $PKG_ANDROID")
                    return
                }

                resolveColor(value)?.let { colorValue ->
                    Log.d(TAG, "Resolved color: $name = $colorValue")
                    result["$PKG_ANDROID:color/$name"] = colorValue
                }
            }

            // .use automatically closes the parser when done, replacing try-finally
            resContext.resources.getXml(xmlResId).use { parser ->
                var eventType = parser.eventType
                while (eventType != XmlPullParser.END_DOCUMENT) {
                    if (eventType == XmlPullParser.START_TAG && parser.name == "color") {
                        processColorTag(parser)
                    }
                    eventType = parser.next()
                }
            }

            Log.d(TAG, "loadColorsFromXml returning map of size ${result.size}")
            result
        } catch (e: Exception) {
            throw RuntimeException("Error parsing XML resources", e)
        }

    /**
     * Resolves an XML color value string, supporting both literal hex values and local color
     * resource reference links.
     */
    private fun resolveColor(refValue: String): Int? =
        when (refValue.firstOrNull()) {
            '#' -> refValue.drop(1).toLongOrNull(16)?.toInt()
            '@' ->
                resContext.resources
                    .getIdentifier(refValue.drop(1), null, null)
                    .takeIf { it != 0 }
                    ?.let { resContext.getColor(it) }

            else -> null
        }

    // ============================================================================================
    // Overlay Transaction Lifecycle (Private Instance Methods)
    // ============================================================================================

    /**
     * Adopts CHANGE_OVERLAY_PACKAGES permission and programmatically registers and enables a
     * FabricatedOverlay instance for each target package namespace inside a single transaction.
     */
    private fun registerOverlays(
        instrumentation: Instrumentation,
        groupedOverlays: Map<String, Map<String, Int>>,
    ) {
        instrumentation.uiAutomation.adoptShellPermissionIdentity(
            PERMISSION_CHANGE_OVERLAY_PACKAGES
        )
        try {
            val om = context.getSystemService(OverlayManager::class.java)

            val transaction =
                OverlayManagerTransaction.Builder()
                    .apply {
                        groupedOverlays.forEach { (targetPkg, colors) ->
                            val overlayId = "${overlayName}_${targetPkg.replace(".", "_")}"

                            val fabricatedOverlay =
                                FabricatedOverlay.Builder(context.packageName, overlayId, targetPkg)
                                    .apply {
                                        colors.forEach { (resPath, colorValue) ->
                                            setResourceValue(
                                                resPath,
                                                TypedValue.TYPE_INT_COLOR_ARGB8,
                                                colorValue,
                                                null,
                                            )
                                        }
                                    }
                                    .build()

                            registerFabricatedOverlay(fabricatedOverlay)
                            setEnabled(fabricatedOverlay.identifier, true)
                        }
                    }
                    .build()

            om.commit(transaction)
        } catch (e: SecurityException) {
            Log.e(
                TAG,
                "Overlay commit failed. Ensure test runner possesses CHANGE_OVERLAY_PACKAGES permission.",
                e,
            )
            throw e
        } finally {
            instrumentation.uiAutomation.dropShellPermissionIdentity()
        }
    }

    /**
     * Adopts CHANGE_OVERLAY_PACKAGES permission and cleanly disables and unregisters the applied
     * FabricatedOverlay instances after test execution is complete.
     */
    private fun unregisterOverlays(instrumentation: Instrumentation, targetPackages: Set<String>) {
        instrumentation.uiAutomation.adoptShellPermissionIdentity(
            PERMISSION_CHANGE_OVERLAY_PACKAGES
        )
        try {
            val om = context.getSystemService(OverlayManager::class.java)

            val transaction =
                OverlayManagerTransaction.Builder()
                    .apply {
                        targetPackages.forEach { targetPkg ->
                            val overlayId = "${overlayName}_${targetPkg.replace(".", "_")}"
                            val identifier = OverlayIdentifier(context.packageName, overlayId)
                            setEnabled(identifier, false)
                            unregisterFabricatedOverlay(identifier)
                        }
                    }
                    .build()

            om.commit(transaction)
        } catch (e: SecurityException) {
            Log.e(TAG, "Overlay unregistration failed.", e)
            throw e
        } finally {
            instrumentation.uiAutomation.dropShellPermissionIdentity()
        }
    }

    // ============================================================================================
    // Fallback Synthesis (Private Instance Methods)
    // ============================================================================================

    /**
     * Polls the active resources context until a representative overridden platform color is
     * resolved to its expected overridden value, ensuring asynchronous asset paths have fully
     * propagated.
     */
    private fun waitForOverlaysToPropagate(groupedOverlays: Map<String, Map<String, Int>>) {
        val androidColors = groupedOverlays[PKG_ANDROID] ?: return
        val (resPath, expectedValue) =
            androidColors.entries.firstOrNull { (path, value) ->
                path.startsWith("$PKG_ANDROID:color/") && value != -1 && value != -16777216
            } ?: return

        val colorName = resPath.substringAfter("$PKG_ANDROID:color/")
        val resId = context.resources.getIdentifier(colorName, "color", PKG_ANDROID)
        if (resId == 0) return

        val startTime = System.currentTimeMillis()
        while (System.currentTimeMillis() - startTime < 1000) {
            try {
                if (context.getColor(resId) == expectedValue) {
                    Log.d(
                        TAG,
                        "Overlays propagated successfully in ${System.currentTimeMillis() - startTime}ms",
                    )
                    return
                }
            } catch (e: Exception) {
                // Ignore temporary resource resolution errors during overlays propagation
            }
            Thread.sleep(10)
        }
        Log.w(TAG, "Timed out waiting for overlays to propagate. Proceeding anyway.")
    }

    /**
     * Fills any missing platform colors with bright cyan (#FF00FFFF).
     *
     * If a platform color is used in System UI but is missing from our XML file, it will render as
     * bright cyan on the screen. This makes it very easy to visually catch missing colors during
     * screenshot tests.
     */
    private fun completeWithCyan(baseMap: Map<String, Int>): Map<String, Int> {
        val themeManager = context.getSystemService(ThemeManager::class.java) ?: return baseMap

        try {
            val systemInfo = themeManager.userThemeInfo
            val options =
                ThemeInfo(
                    DEFAULT_THEME_INFO.seedColors!!,
                    DEFAULT_THEME_INFO.style!!,
                    DEFAULT_THEME_INFO.contrast!!,
                    systemInfo?.specVersion ?: DynamicScheme.DEFAULT_SPEC_VERSION.name,
                    systemInfo?.platform ?: DynamicScheme.DEFAULT_PLATFORM.name,
                )

            val overlay = themeManager.generateDynamicColorOverlay(options) ?: return baseMap
            val colorPairs = ThemeManager.extractColorPairs(overlay) ?: return baseMap

            val result = baseMap.toMutableMap()
            colorPairs.forEach { (resPath, colorValue) ->
                val normalizedPath =
                    if (resPath.startsWith("androidprv:")) {
                        "$PKG_ANDROID:" + resPath.substringAfter("androidprv:")
                    } else {
                        resPath
                    }
                if (!result.containsKey(normalizedPath)) {
                    val colorInt = colorValue.toArgb()
                    Log.w(
                        TAG,
                        "Dynamic color $normalizedPath is missing from XML palette. " +
                            "Value in current theme: 0x${
                            "%08X".format(colorInt)
                        }. Filled with CYAN.",
                    )
                    result[normalizedPath] = CYAN
                }
            }
            return result
        } catch (e: Exception) {
            Log.e(TAG, "Failed to complete with cyan using ThemeManager", e)
            return baseMap
        }
    }

    // ============================================================================================
    // Public Constants & Static Initialization (Companion Object)
    // ============================================================================================

    companion object {
        private const val TAG = "DynamicColorsTestRule"
        private const val CYAN = 0xFF00FFFF.toInt()
        private const val PERMISSION_CHANGE_OVERLAY_PACKAGES =
            "android.permission.CHANGE_OVERLAY_PACKAGES"
        private const val PKG_ANDROID = "android"
        private const val RES_PREFIX_BAKED_COLORS = "baked_colors_"
        private const val DEFAULT_OVERLAY_NAME = "DynamicColorsStableOverlay"

        /** Clean up and unregister any applied overlays for the specified target packages. */
        @JvmStatic
        fun cleanUp(
            context: Context,
            targetPackages: List<String> = listOf(PKG_ANDROID),
            overlayName: String = DEFAULT_OVERLAY_NAME,
        ) {
            val instrumentation = InstrumentationRegistry.getInstrumentation()
            instrumentation.uiAutomation.adoptShellPermissionIdentity(
                PERMISSION_CHANGE_OVERLAY_PACKAGES
            )
            try {
                val om = context.getSystemService(OverlayManager::class.java)
                val transaction =
                    OverlayManagerTransaction.Builder()
                        .apply {
                            targetPackages.forEach { targetPkg ->
                                val overlayId = "${overlayName}_${targetPkg.replace(".", "_")}"
                                val identifier = OverlayIdentifier(context.packageName, overlayId)
                                setEnabled(identifier, false)
                                unregisterFabricatedOverlay(identifier)
                            }
                        }
                        .build()
                om.commit(transaction)
            } catch (e: SecurityException) {
                Log.e(TAG, "Manual overlay cleanup failed.", e)
            } finally {
                instrumentation.uiAutomation.dropShellPermissionIdentity()
            }
        }

        @JvmField
        val DEFAULT_THEME_INFO =
            ThemeInfo(
                listOf(Color.valueOf(0xFF1A73E8.toInt())),
                ThemeStyle.TONAL_SPOT,
                0.0f,
                DynamicScheme.DEFAULT_SPEC_VERSION.name,
                DynamicScheme.DEFAULT_PLATFORM.name,
            )
    }
}

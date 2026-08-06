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

import android.app.ThemeManager
import android.content.Context
import android.content.theming.ThemeInfo
import android.content.theming.ThemeStyle
import android.graphics.Color
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.test.platform.app.InstrumentationRegistry
import com.google.ux.material.libmonet.dynamiccolor.DynamicScheme
import org.xmlpull.v1.XmlPullParser

@RequiresApi(34)
public class PaletteGenerator(private val context: Context) {

    fun generate(version: DynamicColorsVersion): Map<String, Map<String, Int>> {
        val baseMap = loadFromXml(version)
        val completedMap = completeWithCyan(baseMap)
        val groupedOverlays = mutableMapOf<String, MutableMap<String, Int>>()
        groupedOverlays[PKG_ANDROID] = completedMap.toMutableMap()
        return groupedOverlays
    }

    /**
     * Loads the color palette from the baked XML file using its resource name.
     *
     * Why we look up the XML by name (`getIdentifier`) instead of using hardcoded `R.xml` IDs: When
     * this library is compiled, `R.xml.baked_colors_v1` gets a temporary resource ID. However, when
     * a test app (like `NexusLauncherTests` or `SystemUIGoogleTests`) builds its final APK, AAPT2
     * renumbers all resource IDs.
     *
     * Using the hardcoded library ID causes a mismatch, pointing to the wrong file (like a raw
     * binary asset) and crashing with `Corrupt XML binary file`.
     *
     * Looking up `xmlResName` ("baked_colors_v1") dynamically at runtime ensures we always get the
     * correct resource ID in the target test app.
     */
    private fun loadFromXml(version: DynamicColorsVersion): Map<String, Int> {
        if (version == DynamicColorsVersion.LEGACY || version.xmlResName.isEmpty()) {
            return emptyMap()
        }

        val xmlResName = version.xmlResName
        val contextsToTry = mutableListOf<Context>()
        contextsToTry.add(context)

        try {
            val testContext = InstrumentationRegistry.getInstrumentation().context
            if (testContext != context) {
                contextsToTry.add(testContext)
            }
        } catch (ignored: Throwable) {}

        for (ctx in contextsToTry) {
            val resId = ctx.resources.getIdentifier(xmlResName, "xml", ctx.packageName)
            if (resId != 0) {
                try {
                    ctx.resources.getXml(resId).use { parser ->
                        return parseXml(parser)
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to load XML $xmlResName from package ${ctx.packageName}", e)
                }
            }
        }

        Log.e(TAG, "Could not find dynamic colors XML resource: $xmlResName")
        return emptyMap()
    }

    private fun parseXml(parser: XmlPullParser): Map<String, Int> {
        val map = mutableMapOf<String, Int>()
        var eventType = parser.eventType

        while (eventType != XmlPullParser.END_DOCUMENT) {
            if (eventType == XmlPullParser.START_TAG && parser.name == "item") {
                val nameAttr = parser.getAttributeValue(null, "name")
                val valueAttr = parser.getAttributeValue(null, "value")
                if (nameAttr != null && valueAttr != null) {
                    val colorVal = java.lang.Long.decode(valueAttr).toInt()
                    map[nameAttr] = colorVal
                }
            }
            eventType = parser.next()
        }
        return map
    }

    private fun completeWithCyan(baseMap: Map<String, Int>): Map<String, Int> {
        val colorPairs = getSystemColorPairs() ?: return baseMap
        return fillMissingColorAssetsWithCyan(baseMap, colorPairs)
    }

    private fun getSystemColorPairs(): Map<String, Color>? {
        val themeManager = context.getSystemService(ThemeManager::class.java) ?: return null
        return try {
            val systemInfo = themeManager.userThemeInfo
            val options =
                ThemeInfo(
                    DEFAULT_THEME_INFO.seedColors!!,
                    DEFAULT_THEME_INFO.style!!,
                    DEFAULT_THEME_INFO.contrast!!,
                    systemInfo?.specVersion ?: DynamicScheme.DEFAULT_SPEC_VERSION.name,
                    systemInfo?.platform ?: DynamicScheme.DEFAULT_PLATFORM.name,
                )
            val overlay = themeManager.generateDynamicColorOverlay(options) ?: return null
            ThemeManager.extractColorPairs(overlay)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to extract color pairs using ThemeManager", e)
            null
        }
    }

    private fun fillMissingColorAssetsWithCyan(
        baseMap: Map<String, Int>,
        colorPairs: Map<String, Color>,
    ): Map<String, Int> {
        val result = baseMap.toMutableMap()
        colorPairs.forEach { (resPath, colorValue) ->
            val normalizedPath =
                if (resPath.startsWith("androidprv:")) {
                    "$PKG_ANDROID:" + resPath.substringAfter("androidprv:")
                } else {
                    resPath
                }

            val name = normalizedPath.substringAfter("/")
            if (
                !result.containsKey("color/$name") &&
                    !result.containsKey(name) &&
                    !result.containsKey(normalizedPath)
            ) {
                val colorInt = colorValue.toArgb()
                Log.w(
                    TAG,
                    "Dynamic color $normalizedPath is missing from baked palette. " +
                        "Value in current theme: 0x${"%08X".format(colorInt)}. Filled with CYAN.",
                )
                result["color/$name"] = CYAN
            }
        }
        return result
    }

    companion object {
        private const val TAG = "PaletteGenerator"
        private const val PKG_ANDROID = "android"
        private const val CYAN = 0xFF00FFFF.toInt()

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

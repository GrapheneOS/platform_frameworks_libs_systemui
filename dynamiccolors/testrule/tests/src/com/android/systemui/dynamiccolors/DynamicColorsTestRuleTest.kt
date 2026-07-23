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
import android.app.ThemeManager
import android.content.Context
import android.content.om.OverlayIdentifier
import android.content.om.OverlayManager
import android.content.theming.ThemeInfo
import android.content.theming.ThemeStyle
import android.graphics.Color
import android.os.Build
import android.os.ServiceManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.ux.material.libmonet.dynamiccolor.DynamicScheme
import java.io.File
import java.io.FileWriter
import java.util.Calendar
import org.junit.AfterClass
import org.junit.Assert
import org.junit.Assume
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.xmlpull.v1.XmlPullParser

@SuppressLint("VisibleForTests")
@RunWith(AndroidJUnit4::class)
class DynamicColorsTestRuleTest {

    @get:Rule val colorsRule = DynamicColorsTestRule(DynamicColorsVersion.values().last())

    companion object {

        @JvmStatic
        @AfterClass
        fun tearDownClass() {
            val isRobolectric = Build.FINGERPRINT.contains("robolectric")
            if (!isRobolectric) {
                val context = InstrumentationRegistry.getInstrumentation().targetContext
                DynamicColorsTestRule.cleanUp(context)
            }
        }

        val DEFAULT_THEME_INFO: ThemeInfo
            get() =
                ThemeInfo(
                    listOf(Color.valueOf(0xFF1A73E8.toInt())),
                    ThemeStyle.TONAL_SPOT,
                    0.0f,
                    DynamicScheme.DEFAULT_SPEC_VERSION.name,
                    DynamicScheme.DEFAULT_PLATFORM.name,
                )
    }

    @Test
    fun testApplyDynamicColors() {
        val isRobolectric = Build.FINGERPRINT.contains("robolectric")
        Assume.assumeFalse("Skipping color application verification in Robolectric", isRobolectric)

        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val frameworkRes =
            try {
                context.createPackageContext("android", 0).resources
            } catch (e: Exception) {
                context.resources
            }

        // Load expected color values from PaletteGenerator directly to verify rule was applied
        val latestVersion = DynamicColorsVersion.values().last()
        val groupedColors = PaletteGenerator(context).generate(latestVersion)

        val mismatches = mutableListOf<String>()
        groupedColors.forEach { (targetPkg, targetPkgColors) ->
            targetPkgColors.forEach { (resPath, expectedValue) ->
                val entryName = resPath.substringAfter("/")
                val resId = frameworkRes.getIdentifier(entryName, "color", targetPkg)
                if (resId != 0) {
                    try {
                        val actualValue = frameworkRes.getColor(resId)
                        if (expectedValue != actualValue) {
                            mismatches.add(
                                "$entryName: expected 0x${"%08X".format(expectedValue)} " +
                                    "but was 0x${"%08X".format(actualValue)}"
                            )
                        }
                    } catch (e: Exception) {
                        mismatches.add("Resource entry $entryName error: ${e.message}")
                    }
                } else {
                    android.util.Log.w(
                        "DynamicColorsTestRuleTest",
                        "Resource entry $entryName not found in package $targetPkg (possibly flagged/unexposed)",
                    )
                }
            }
        }
        if (mismatches.isNotEmpty()) {
            Assert.fail("Mismatched color values:\n" + mismatches.joinToString("\n"))
        }
    }

    @Test
    fun testLegacyReflectionWorks() {
        val legacyRule = DynamicColorsTestRule(DynamicColorsVersion.LEGACY)
        val dummyStatement =
            object : org.junit.runners.model.Statement() {
                override fun evaluate() {}
            }
        val statement =
            legacyRule.apply(
                dummyStatement,
                org.junit.runner.Description.createTestDescription(
                    DynamicColorsTestRuleTest::class.java,
                    "testLegacyReflectionWorks",
                ),
            )
        Assert.assertNotNull(statement)
        Assert.assertNotEquals(dummyStatement, statement)
    }

    @Test
    fun testAllVersionsExistAndAreAccessible() {
        val ruleDefault = DynamicColorsTestRule()
        Assert.assertNotNull(ruleDefault)

        for (version in DynamicColorsVersion.values()) {
            val rule = DynamicColorsTestRule(version)
            Assert.assertNotNull(rule)
        }
    }

    @Test
    fun testVerifyLatestTokensWithPlatform() {
        val isRobolectric = Build.FINGERPRINT.contains("robolectric")
        Assume.assumeFalse("Skipping platform verification in Robolectric", isRobolectric)

        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val platformTokens = mutableMapOf<String, String>()

        InstrumentationRegistry.getInstrumentation()
            .uiAutomation
            .adoptShellPermissionIdentity(
                "android.permission.MANAGE_THEMES",
                "android.permission.CHANGE_OVERLAY_PACKAGES",
            )

        val themeManager = context.getSystemService(ThemeManager::class.java)
        Assert.assertNotNull("ThemeManager service not available", themeManager)

        val options = DEFAULT_THEME_INFO
        val overlay = themeManager.generateDynamicColorOverlay(options)
        Assert.assertNotNull("Failed to generate dynamic color overlay", overlay)

        val colorPairs = ThemeManager.extractColorPairs(overlay)
        Assert.assertFalse("ThemeManager returned empty color pairs", colorPairs.isEmpty())

        colorPairs.forEach { (resPath, color) ->
            val hexStr = String.format("#%08X", color.toArgb())
            platformTokens[resPath] = hexStr
        }

        val latestVersion = DynamicColorsVersion.values().last()
        val loadedNames = mutableSetOf<String>()

        if (latestVersion != DynamicColorsVersion.LEGACY && latestVersion.xmlResName.isNotEmpty()) {
            val resId =
                context.resources.getIdentifier(
                    latestVersion.xmlResName,
                    "xml",
                    context.packageName,
                )
            if (resId != 0) {
                context.resources.getXml(resId).use { parser ->
                    var eventType = parser.eventType
                    while (eventType != XmlPullParser.END_DOCUMENT) {
                        if (eventType == XmlPullParser.START_TAG && parser.name == "item") {
                            val nameAttr = parser.getAttributeValue(null, "name")
                            if (nameAttr != null) {
                                loadedNames.add(nameAttr.substringAfter("/"))
                            }
                        }
                        eventType = parser.next()
                    }
                }
            }
        }

        val simplePlatformNames = platformTokens.keys.map { it.substringAfter("/") }.toSet()
        val missingInLatest = simplePlatformNames.filter { !loadedNames.contains(it) }
        val extraInLatest = loadedNames.filter { name ->
            !simplePlatformNames.contains(name) &&
                context.resources.getIdentifier(name, "color", "android") != 0
        }

        val isDifferent = missingInLatest.isNotEmpty() || extraInLatest.isNotEmpty()

        if (isDifferent) {
            val nextVersionNumber = latestVersion.ordinal + 1
            val xmlCode = buildXmlCode(colorPairs, nextVersionNumber, options)
            val fileName = "baked_colors_v$nextVersionNumber.xml"

            val file = File(context.filesDir, fileName)
            FileWriter(file).use { writer -> writer.write(xmlCode) }

            Assert.fail(
                "DynamicColors latest version ($latestVersion) has mismatched tokens with platform.\n" +
                    "Missing in XML: $missingInLatest\n" +
                    "Extra in XML: $extraInLatest\n" +
                    "Generated updated FabricatedOverlay XML file has been saved to: ${file.absolutePath}\n" +
                    "Please pull this file and place it in res/xml/$fileName."
            )
        }
    }

    private fun buildXmlCode(
        colorPairs: Map<String, Color>,
        versionNumber: Int,
        themeInfo: ThemeInfo = DEFAULT_THEME_INFO,
    ): String {
        val currentYear = Calendar.getInstance().get(Calendar.YEAR)
        val seedColorHex =
            themeInfo.seedColors?.firstOrNull()?.let { String.format("#%08X", it.toArgb()) }
                ?: "#FF1A73E8"
        val styleStr =
            themeInfo.style?.let {
                try {
                    ThemeStyle.name(it)
                } catch (e: Exception) {
                    "TONAL_SPOT"
                }
            } ?: "TONAL_SPOT"
        val contrastVal = themeInfo.contrast ?: 0.0f
        val platformStr = themeInfo.platform ?: DynamicScheme.DEFAULT_PLATFORM.name
        val specVersionStr = themeInfo.specVersion ?: DynamicScheme.DEFAULT_SPEC_VERSION.name

        val copyrightComment =
            """
  Copyright (C) $currentYear The Android Open Source Project

  Licensed under the Apache License, Version 2.0 (the "License");
  you may not use this file except in compliance with the License.
  You may obtain a copy of the License at

       http://www.apache.org/licenses/LICENSE-2.0

  Unless required by applicable law or agreed to in writing, software
  distributed under the License is distributed on an "AS IS" BASIS,
  WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
  See the License for the specific language governing permissions and
  limitations under the License.
  """

        val inputComment =
            """
  Automatically generated version $versionNumber colors.

  Input Configuration:
  - Seed Color: $seedColorHex (GOOGLE_BLUE)
  - Style: $styleStr
  - Contrast: $contrastVal
  - Platform: $platformStr
  - Spec Version: $specVersionStr
  """

        val itemsXml =
            colorPairs.entries
                .map { (resPath, color) ->
                    val entryName = resPath.substringAfter("/")
                    val hexVal = String.format("%08X", color.toArgb())
                    "    <item name=\"color/$entryName\" type=\"color\" value=\"0x$hexVal\" />"
                }
                .sorted()
                .joinToString("\n")

        return """
<?xml version="1.0" encoding="utf-8"?>
<!--$copyrightComment-->
<fabricated_overlay package="android" name="baked_colors_v$versionNumber">
    <!--$inputComment-->
$itemsXml
</fabricated_overlay>
"""
            .trimStart()
    }

    @Test
    fun testOverlayLifecycles() {
        val isRobolectric = Build.FINGERPRINT.contains("robolectric")
        val useLocalFallback =
            !isRobolectric && ServiceManager.getService(Context.OVERLAY_SERVICE) == null
        Assume.assumeFalse("Skipping OMS lifecycle test in Robolectric", isRobolectric)
        Assume.assumeFalse("Skipping OMS lifecycle test in Local Fallback mode", useLocalFallback)

        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val om = context.getSystemService(OverlayManager::class.java)
        val testOverlayName = "LifecycleTestOverlay"
        val version = DynamicColorsVersion.V1
        val overlayId = "${testOverlayName}_${version.name.lowercase()}_android"
        InstrumentationRegistry.getInstrumentation()
            .uiAutomation
            .adoptShellPermissionIdentity(
                "android.permission.MANAGE_THEMES",
                "android.permission.CHANGE_OVERLAY_PACKAGES",
            )
        val identifier = OverlayIdentifier(context.packageName, overlayId)
        val shellIdentifier = OverlayIdentifier("com.android.shell", overlayId)

        // 1. Test cleanUpAfter = true: unregister should occur automatically
        val perTestRule =
            DynamicColorsTestRule(
                version = version,
                overlayName = testOverlayName,
                cleanUpAfter = true,
            )

        var isOverlayRegisteredDuringTest = false
        val statement =
            perTestRule.apply(
                object : org.junit.runners.model.Statement() {
                    override fun evaluate() {
                        val shellIdentifier = OverlayIdentifier("com.android.shell", overlayId)
                        val info =
                            om.getOverlayInfo(identifier, context.user)
                                ?: om.getOverlayInfo(shellIdentifier, context.user)
                        isOverlayRegisteredDuringTest = info != null && info.isEnabled()
                    }
                },
                org.junit.runner.Description.createTestDescription(
                    DynamicColorsTestRuleTest::class.java,
                    "testMethod",
                ),
            )

        statement.evaluate()
        Assert.assertTrue(
            "Overlay should be registered during test in PER_TEST mode",
            isOverlayRegisteredDuringTest,
        )

        val infoAfter =
            om.getOverlayInfo(identifier, context.user)
                ?: om.getOverlayInfo(shellIdentifier, context.user)
        Assert.assertTrue(
            "Overlay should be unregistered after test in PER_TEST mode",
            infoAfter == null || !infoAfter.isEnabled(),
        )

        // 2. Test cleanUpAfter = false: unregister should NOT occur automatically
        val manualRule =
            DynamicColorsTestRule(
                version = DynamicColorsVersion.V1,
                overlayName = testOverlayName,
                cleanUpAfter = false,
            )

        val manualStatement =
            manualRule.apply(
                object : org.junit.runners.model.Statement() {
                    override fun evaluate() {}
                },
                org.junit.runner.Description.createTestDescription(
                    DynamicColorsTestRuleTest::class.java,
                    "testMethod",
                ),
            )

        manualStatement.evaluate()
        Thread.sleep(100)

        val infoManualAfter =
            om.getOverlayInfo(identifier, context.user)
                ?: om.getOverlayInfo(shellIdentifier, context.user)
        Assert.assertTrue(
            "Overlay should stay registered in MANUAL mode",
            infoManualAfter != null && infoManualAfter.isEnabled(),
        )

        // Now call manual cleanUp
        DynamicColorsTestRule.cleanUp(context, overlayName = testOverlayName)
        Thread.sleep(100)

        val infoManualAfterCleanup =
            om.getOverlayInfo(identifier, context.user)
                ?: om.getOverlayInfo(shellIdentifier, context.user)
        Assert.assertTrue(
            "Overlay should be removed after manual cleanup",
            infoManualAfterCleanup == null || !infoManualAfterCleanup.isEnabled(),
        )
    }
}

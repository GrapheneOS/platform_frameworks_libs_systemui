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
import android.content.theming.ThemeInfo
import android.content.theming.ThemeStyle
import android.graphics.Color
import android.os.UserHandle
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.ux.material.libmonet.dynamiccolor.DynamicScheme
import java.io.File
import java.io.FileWriter
import java.io.StringWriter
import java.util.Calendar
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.transform.OutputKeys
import javax.xml.transform.TransformerFactory
import javax.xml.transform.dom.DOMSource
import javax.xml.transform.stream.StreamResult
import org.junit.Assert
import org.junit.ClassRule
import org.junit.Test
import org.junit.runner.RunWith
import org.w3c.dom.Document
import org.w3c.dom.Element
import org.w3c.dom.Node
import org.xmlpull.v1.XmlPullParser

@SuppressLint("VisibleForTests")
@RunWith(AndroidJUnit4::class)
class DynamicColorsTestRuleTest {

    companion object {
        @get:ClassRule
        @JvmStatic
        val colorsRule = DynamicColorsTestRule(DynamicColorsVersion.values().last())

        val DEFAULT_THEME_INFO =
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
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val resources = context.resources

        // Load expected color values from XML directly to verify rule was applied
        val latestVersion = DynamicColorsVersion.values().last()
        val xmlResName = "baked_colors_" + latestVersion.name.lowercase()
        var xmlResId =
            resources.getIdentifier(xmlResName, "xml", "com.android.systemui.dynamiccolors")
        if (xmlResId == 0) {
            xmlResId = resources.getIdentifier(xmlResName, "xml", context.packageName)
        }
        Assert.assertNotEquals("$xmlResName XML not found", 0, xmlResId)

        val parser = resources.getXml(xmlResId)
        try {
            var eventType = parser.eventType
            while (eventType != XmlPullParser.END_DOCUMENT) {
                if (eventType == XmlPullParser.START_TAG && parser.name == "color") {
                    val name = parser.getAttributeValue(null, "name")
                    val expectedValueStr = parser.getAttributeValue(null, "value")
                    if (
                        name != null && expectedValueStr != null && expectedValueStr.startsWith("#")
                    ) {
                        val expectedValue = java.lang.Long.decode(expectedValueStr).toInt()

                        // Check if standard public or app private
                        var resId = resources.getIdentifier(name, "color", "android")
                        if (resId == 0) {
                            resId = resources.getIdentifier(name, "color", context.packageName)
                        }

                        if (resId != 0) {
                            val actualValue = context.getColor(resId)
                            Assert.assertEquals(
                                "Mismatched color value for $name",
                                expectedValue,
                                actualValue,
                            )
                        }
                    }
                }
                eventType = parser.next()
            }
        } finally {
            parser.close()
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
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val platformTokens = mutableMapOf<String, String>()

        // Use ThemeManager as the single absolute source of truth to obtain up-to-date platform
        // resource paths
        val themeManager = context.getSystemService(ThemeManager::class.java)
        Assert.assertNotNull("ThemeManager service not available", themeManager)

        val options = DEFAULT_THEME_INFO
        Assert.assertNotNull("DEFAULT_THEME_INFO is null", options)
        Assert.assertNotNull("specVersion inside DEFAULT_THEME_INFO is null", options.specVersion)
        Assert.assertNotNull("platform inside DEFAULT_THEME_INFO is null", options.platform)

        val specVersion = options.specVersion!!
        val platform = options.platform!!

        val overlay = themeManager.generateDynamicColorOverlay(options)
        Assert.assertNotNull("Failed to generate dynamic color overlay", overlay)

        val colorPairs = ThemeManager.extractColorPairs(overlay)
        Assert.assertFalse("ThemeManager returned empty color pairs", colorPairs.isEmpty())

        colorPairs.forEach { (resPath, color) ->
            val hexStr = String.format("#%08X", color.toArgb())
            platformTokens[resPath] = hexStr
        }

        // Identify latest version in enum
        val latestVersion = DynamicColorsVersion.values().last()
        val xmlResName = "baked_colors_" + latestVersion.name.lowercase()
        var xmlResId =
            context.resources.getIdentifier(xmlResName, "xml", "com.android.systemui.dynamiccolors")
        if (xmlResId == 0) {
            xmlResId = context.resources.getIdentifier(xmlResName, "xml", context.packageName)
        }
        Assert.assertNotEquals("Failed to find XML resource for $xmlResName", 0, xmlResId)

        val parser = context.resources.getXml(xmlResId)
        val loadedNames = mutableSetOf<String>()
        try {
            var eventType = parser.eventType
            while (eventType != XmlPullParser.END_DOCUMENT) {
                if (eventType == XmlPullParser.START_TAG && parser.name == "color") {
                    val name = parser.getAttributeValue(null, "name")
                    if (name != null) {
                        loadedNames.add(name)
                    }
                }
                eventType = parser.next()
            }
        } finally {
            parser.close()
        }

        val simplePlatformNames = platformTokens.keys.map { it.substringAfter("/") }.toSet()
        val missingInLatest = simplePlatformNames.filter { !loadedNames.contains(it) }
        val extraInLatest = loadedNames.filter { !simplePlatformNames.contains(it) }

        val isDifferent = missingInLatest.isNotEmpty() || extraInLatest.isNotEmpty()

        if (isDifferent) {
            val nextVersionNumber = latestVersion.ordinal + 2
            val nextVersionName = "baked_colors_v$nextVersionNumber"
            val document =
                buildXmlDocument(platformTokens, nextVersionNumber, specVersion, platform)
            val fileName = "${nextVersionName}_generated.xml"
            val file = File(context.filesDir, fileName)
            saveXmlDocument(document, file)

            Assert.fail(
                "DynamicColors latest version ($latestVersion) XML has mismatched tokens with platform.\n" +
                    "Missing in XML: $missingInLatest\n" +
                    "Extra in XML: $extraInLatest\n" +
                    "Generated updated XML file for version $nextVersionNumber has been saved to: ${file.absolutePath}\n" +
                    "Please pull this file and update your color resources."
            )
        }
    }

    private fun buildXmlDocument(
        platformTokens: Map<String, String>,
        nextVersionNumber: Int,
        specVersion: String,
        platform: String,
    ): Document {
        val factory = DocumentBuilderFactory.newInstance()
        val builder = factory.newDocumentBuilder()
        val document = builder.newDocument()

        val currentYear = Calendar.getInstance().get(Calendar.YEAR)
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
        document.appendChild(document.createComment(copyrightComment))

        val rootElement = document.createElement("colors-palette")
        document.appendWithBreak(rootElement)

        val inputComment =
            """
  Automatically generated version $nextVersionNumber.0 colors.

  Input Configuration:
  - Seed Color: ${String.format("#%08X", DEFAULT_THEME_INFO.seedColors!![0].toArgb())} (GOOGLE_BLUE)
  - Style: TONAL_SPOT
  - Contrast: ${DEFAULT_THEME_INFO.contrast}
  - Platform: $platform
  - Spec Version: $specVersion
  """
        rootElement.appendWithBreak(document.createComment(inputComment))

        // Write flat color entries sorted by their simple names
        val sortedColors =
            platformTokens.entries
                .map { entry ->
                    val name = entry.key.substringAfter("/")
                    name to entry.value
                }
                .sortedBy { it.first }

        sortedColors.forEach { (name, hex) ->
            rootElement.appendWithBreak(rootElement.createColorEntry(name, hex), 1)
        }

        rootElement.appendWithBreak(document.createTextNode(""), 0)

        return document
    }

    private fun saveXmlDocument(document: Document, file: File) {
        val transformerFactory = TransformerFactory.newInstance()
        val transformer = transformerFactory.newTransformer()
        transformer.setOutputProperty(OutputKeys.MEDIA_TYPE, "application/xml")
        transformer.setOutputProperty(OutputKeys.METHOD, "xml")
        transformer.setOutputProperty(OutputKeys.INDENT, "yes")
        transformer.setOutputProperty("{http://xml.apache.org/xslt}indent-amount", "4")
        transformer.setOutputProperty(OutputKeys.OMIT_XML_DECLARATION, "no")

        val stringWriter = StringWriter()
        transformer.transform(DOMSource(document), StreamResult(stringWriter))

        FileWriter(file).use { writer -> writer.write(stringWriter.toString()) }
    }

    @Test
    fun testOverlayLifecycles() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val om = context.getSystemService(android.content.om.OverlayManager::class.java)
        val testOverlayName = "LifecycleTestOverlay"
        val overlayId = "${testOverlayName}_android"
        val identifier = android.content.om.OverlayIdentifier(context.packageName, overlayId)

        // 1. Test cleanUpAfter = true: unregister should occur automatically
        val perTestRule =
            DynamicColorsTestRule(
                version = DynamicColorsVersion.V1,
                overlayName = testOverlayName,
                cleanUpAfter = true,
            )

        var isOverlayRegisteredDuringTest = false
        val statement =
            perTestRule.apply(
                object : org.junit.runners.model.Statement() {
                    override fun evaluate() {
                        val info = om.getOverlayInfo(identifier, UserHandle.SYSTEM)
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

        val infoAfter = om.getOverlayInfo(identifier, UserHandle.SYSTEM)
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

        val infoManualAfter = om.getOverlayInfo(identifier, UserHandle.SYSTEM)
        Assert.assertTrue(
            "Overlay should stay registered in MANUAL mode",
            infoManualAfter != null && infoManualAfter.isEnabled(),
        )

        // Now call manual cleanUp
        DynamicColorsTestRule.cleanUp(context, overlayName = testOverlayName)

        val infoManualAfterCleanup = om.getOverlayInfo(identifier, UserHandle.SYSTEM)
        Assert.assertTrue(
            "Overlay should be removed after manual cleanup",
            infoManualAfterCleanup == null || !infoManualAfterCleanup.isEnabled(),
        )
    }
}

private fun Node.appendWithBreak(child: Node, indentLevel: Int = 1): Node {
    val doc = if (this is Document) this else this.ownerDocument
    val node = doc.createTextNode("\n" + "    ".repeat(indentLevel))
    this.appendChild(node)
    return this.appendChild(child)
}

private fun Element.createColorEntry(name: String, value: String): Element {
    val doc = this.ownerDocument
    val child = doc.createElement("color")
    child.setAttribute("name", name)
    child.setAttribute("value", value)
    return child
}

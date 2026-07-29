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

package com.android.systemui.monet.generator

import com.android.systemui.monet.DynamicColors
import java.io.ByteArrayOutputStream
import java.io.PrintStream
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.JUnit4

@RunWith(JUnit4::class)
class MonetColorsGeneratorTest {

    private val mOutContent = ByteArrayOutputStream()
    private val mErrContent = ByteArrayOutputStream()
    private val mOriginalOut = System.out
    private val mOriginalErr = System.err

    @Before
    fun setUpStreams() {
        System.setOut(PrintStream(mOutContent))
        System.setErr(PrintStream(mErrContent))
    }

    @After
    fun restoreStreams() {
        System.setOut(mOriginalOut)
        System.setErr(mOriginalErr)
    }

    @Test
    fun testCoreOutput() {
        MonetColorsGenerator.main(arrayOf("core", "light"))
        val output = mOutContent.toString()

        for (p in DynamicColors.getAllDynamicColorsMapped().entries) {
            val name = MonetColorsGenerator.snakeToLowerCamelCase("material_color_" + p.key)
            val expected = "<color name=\"$name\">@color/system_${p.key}_light</color>"
            assertTrue("Expected output to contain: $expected", output.contains(expected))
        }

        for (p in DynamicColors.getCustomColorsMapped().entries) {
            val name = MonetColorsGenerator.snakeToLowerCamelCase("custom_color_" + p.key)
            val expected = "<color name=\"$name\">@color/system_${p.key}_light</color>"
            assertTrue("Expected output to contain: $expected", output.contains(expected))
        }
    }

    @Test
    fun testLibraryOutput() {
        MonetColorsGenerator.main(arrayOf("library", "dark"))
        val output = mOutContent.toString()

        for (p in DynamicColors.getAllDynamicColorsMapped().entries) {
            val name = MonetColorsGenerator.snakeToLowerCamelCase("material_color_" + p.key)
            val expected = "<color name=\"$name\">@android:color/system_${p.key}_dark</color>"
            assertTrue("Expected output to contain: $expected", output.contains(expected))
        }

        for (p in DynamicColors.getCustomColorsMapped().entries) {
            val name = MonetColorsGenerator.snakeToLowerCamelCase("custom_color_" + p.key)
            val expected = "<color name=\"$name\">@androidprv:color/system_${p.key}_dark</color>"
            assertTrue("Expected output to contain: $expected", output.contains(expected))
        }
    }

    @Test
    fun testPaletteOrderIsDeterministic() {
        val accentKeys = DynamicColors.getAllAccentPalette().keys.toList()
        val accentPalettePrefixes = accentKeys.map { it.substringBefore("_") }.distinct()
        assertEquals(listOf("accent1", "accent2", "accent3"), accentPalettePrefixes)

        val neutralKeys = DynamicColors.getAllNeutralPalette().keys.toList()
        val neutralPalettePrefixes = neutralKeys.map { it.substringBefore("_") }.distinct()
        assertEquals(listOf("neutral1", "neutral2"), neutralPalettePrefixes)
    }
}

/*
 * Copyright (C) 2024 The Android Open Source Project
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

package com.android.systemui.monet.generator;

import static org.junit.Assert.assertTrue;

import com.android.systemui.monet.DynamicColors;

import com.google.ux.material.libmonet.dynamiccolor.DynamicColor;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.JUnit4;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.util.Map;

@RunWith(JUnit4.class)
public class MonetColorsGeneratorTest {

    private final ByteArrayOutputStream mOutContent = new ByteArrayOutputStream();
    private final ByteArrayOutputStream mErrContent = new ByteArrayOutputStream();
    private final PrintStream mOriginalOut = System.out;
    private final PrintStream mOriginalErr = System.err;

    @Before
    public void setUpStreams() {
        System.setOut(new PrintStream(mOutContent));
        System.setErr(new PrintStream(mErrContent));
    }

    @After
    public void restoreStreams() {
        System.setOut(mOriginalOut);
        System.setErr(mOriginalErr);
    }

    @Test
    public void testCoreOutput() {
        MonetColorsGenerator.main(new String[]{"core", "light"});
        String output = mOutContent.toString();

        for (Map.Entry<String, DynamicColor> p :
                DynamicColors.getAllDynamicColorsMapped().entrySet()) {
            String name = MonetColorsGenerator.snakeToLowerCamelCase(
                    "material_color_" + p.getKey());
            String expected =
                    "<color name=\"" + name + "\">@color/system_" + p.getKey() + "_light</color>";
            assertTrue("Expected output to contain: " + expected, output.contains(expected));
        }

        for (Map.Entry<String, DynamicColor> p : DynamicColors.getCustomColorsMapped().entrySet()) {
            String name = MonetColorsGenerator.snakeToLowerCamelCase("custom_color_" + p.getKey());
            String expected =
                    "<color name=\"" + name + "\">@color/system_" + p.getKey() + "_light</color>";
            assertTrue("Expected output to contain: " + expected, output.contains(expected));
        }
    }

    @Test
    public void testLibraryOutput() {
        MonetColorsGenerator.main(new String[]{"library", "dark"});
        String output = mOutContent.toString();

        for (Map.Entry<String, DynamicColor> p :
                DynamicColors.getAllDynamicColorsMapped().entrySet()) {
            String name = MonetColorsGenerator.snakeToLowerCamelCase(
                    "material_color_" + p.getKey());
            String expected = "<color name=\"" + name + "\">@android:color/system_" + p.getKey()
                    + "_dark</color>";
            assertTrue("Expected output to contain: " + expected, output.contains(expected));
        }

        for (Map.Entry<String, DynamicColor> p : DynamicColors.getCustomColorsMapped().entrySet()) {
            String name = MonetColorsGenerator.snakeToLowerCamelCase("custom_color_" + p.getKey());
            String expected = "<color name=\"" + name + "\">@androidprv:color/system_" + p.getKey()
                    + "_dark</color>";
            assertTrue("Expected output to contain: " + expected, output.contains(expected));
        }
    }
}

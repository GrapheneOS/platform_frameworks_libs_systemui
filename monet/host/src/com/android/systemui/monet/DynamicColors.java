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

package com.android.systemui.monet;

import static com.android.systemui.monet.TonalPalette.SHADE_KEYS;

import com.google.ux.material.libmonet.dynamiccolor.DynamicColor;
import com.google.ux.material.libmonet.dynamiccolor.DynamicScheme;
import com.google.ux.material.libmonet.dynamiccolor.MaterialDynamicColors;
import com.google.ux.material.libmonet.palettes.TonalPalette;

import java.util.AbstractMap;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;

public class DynamicColors {

    private DynamicColors() {}

    private static final Map<String, DynamicColor> ALL_NEUTRAL_PALETTE_CACHE;
    private static final Map<String, DynamicColor> ALL_ACCENT_PALETTE_CACHE;
    private static final Map<String, DynamicColor> ALL_ERROR_PALETTE_CACHE;
    private static final Map<String, DynamicColor> ALL_DYNAMIC_COLORS_MAPPED_CACHE;
    private static final Map<String, DynamicColor> CUSTOM_COLORS_MAPPED_CACHE;

    static {
        ALL_NEUTRAL_PALETTE_CACHE =
                generatePaletteColors(
                        Map.of(
                                "neutral1", (s) -> s.neutralPalette,
                                "neutral2", (s) -> s.neutralVariantPalette));
        ALL_ACCENT_PALETTE_CACHE =
                generatePaletteColors(
                        Map.of(
                                "accent1", (s) -> s.primaryPalette,
                                "accent2", (s) -> s.secondaryPalette,
                                "accent3", (s) -> s.tertiaryPalette));
        ALL_ERROR_PALETTE_CACHE = generatePaletteColors(Map.of("error", (s) -> s.errorPalette));

        MaterialDynamicColors mdc = new MaterialDynamicColors();
        ALL_DYNAMIC_COLORS_MAPPED_CACHE = generateSysUINames(mdc.allDynamicColors());

        CUSTOM_COLORS_MAPPED_CACHE = generateSysUINames(CustomDynamicColors.ALL_COLORS);
    }

    /** Gets all DynamicColor tokens for the neutral palettes. */
    public static Map<String, DynamicColor> getAllNeutralPalette() {
        return ALL_NEUTRAL_PALETTE_CACHE;
    }

    /** Gets all DynamicColor tokens for the accent palettes. */
    public static Map<String, DynamicColor> getAllAccentPalette() {
        return ALL_ACCENT_PALETTE_CACHE;
    }

    /** Gets all DynamicColor tokens for the error palette */
    public static Map<String, DynamicColor> getAllErrorPalette() {
        return ALL_ERROR_PALETTE_CACHE;
    }

    /**
     * List of all public Dynamic Color (Light and Dark) resources
     *
     * @return Map of Resource Names / DynamicColor
     */
    public static Map<String, DynamicColor> getAllDynamicColorsMapped() {
        return ALL_DYNAMIC_COLORS_MAPPED_CACHE;
    }

    /**
     * List of all private SystemUI Color resources
     *
     * @return Map of Resource Names / DynamicColor
     */
    public static Map<String, DynamicColor> getCustomColorsMapped() {
        return CUSTOM_COLORS_MAPPED_CACHE;
    }

    private static Map<String, DynamicColor> generateSysUINames(
            List<Supplier<DynamicColor>> allColors) {
        return allColors.stream()
                .map(Supplier::get)
                .map(
                        dc -> {
                            String name = dc.name;

                            // Fix tokens containing `palette_key_color` for SysUI requirements:
                            // In SysUI palette_key_color should come first in the token name;
                            String paletteMark = "palette_key_color";
                            if (name.contains("_" + paletteMark)) {
                                name = paletteMark + "_" + name.replace("_" + paletteMark, "");
                            }
                            return new AbstractMap.SimpleImmutableEntry<>(name, dc);
                        })
                .sorted(Comparator.comparing(Map.Entry::getKey))
                .collect(
                        Collectors.toMap(
                                Map.Entry::getKey,
                                Map.Entry::getValue,
                                (oldValue, newValue) -> oldValue,
                                LinkedHashMap::new));
    }

    private static Map<String, DynamicColor> generatePaletteColors(
            Map<String, Function<DynamicScheme, TonalPalette>> paletteMap) {

        return paletteMap.entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .flatMap(
                        palettePair -> {
                            String paletteName = palettePair.getKey();
                            Function<DynamicScheme, TonalPalette> paletteExtractor =
                                    palettePair.getValue();

                            // Stream over the shades for the current palette
                            return SHADE_KEYS.stream()
                                    .map(
                                            shade -> {
                                                String tokenName = paletteName + "_" + shade;

                                                DynamicColor token =
                                                        new DynamicColor(
                                                                /* name= */ tokenName,
                                                                /* palette= */ paletteExtractor,
                                                                /* tone= */ (s) ->
                                                                        (double)
                                                                                ((1000.0f - shade)
                                                                                        / 10f),
                                                                /* isBackground= */ true,
                                                                /* background= */ null,
                                                                /* secondBackground= */ null,
                                                                /* contrastCurve= */ null,
                                                                /* toneDeltaPair= */ null);

                                                return new AbstractMap.SimpleImmutableEntry<>(
                                                        tokenName, token);
                                            });
                        })
                .collect(
                        Collectors.toMap(
                                Map.Entry::getKey,
                                Map.Entry::getValue,
                                (oldValue, newValue) -> oldValue,
                                LinkedHashMap::new));
    }
}

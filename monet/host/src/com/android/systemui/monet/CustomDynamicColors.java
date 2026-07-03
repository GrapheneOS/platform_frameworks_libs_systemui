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

import static com.google.ux.material.libmonet.dynamiccolor.ToneDeltaPair.DeltaConstraint.FARTHER;
import static com.google.ux.material.libmonet.dynamiccolor.TonePolarity.RELATIVE_LIGHTER;

import com.google.ux.material.libmonet.dynamiccolor.ContrastCurve;
import com.google.ux.material.libmonet.dynamiccolor.DynamicColor;
import com.google.ux.material.libmonet.dynamiccolor.MaterialDynamicColors;
import com.google.ux.material.libmonet.dynamiccolor.ToneDeltaPair;
import com.google.ux.material.libmonet.dynamiccolor.TonePolarity;
import com.google.ux.material.libmonet.hct.Hct;
import com.google.ux.material.libmonet.palettes.TonalPalette;
import com.google.ux.material.libmonet.utils.MathUtils;

import java.util.Arrays;
import java.util.List;
import java.util.function.Supplier;

public class CustomDynamicColors {
    private static final MaterialDynamicColors MATERIAL_DYNAMIC_COLORS =
            new MaterialDynamicColors();

    public static final List<Supplier<DynamicColor>> ALL_COLORS =
            Arrays.asList(
                    CustomDynamicColors::widgetBackground,
                    CustomDynamicColors::clockHour,
                    CustomDynamicColors::clockMinute,
                    CustomDynamicColors::clockSecond,
                    CustomDynamicColors::weatherTemp,
                    CustomDynamicColors::themeApp,
                    CustomDynamicColors::onThemeApp,
                    CustomDynamicColors::themeAppRing,
                    CustomDynamicColors::themeNotif,
                    CustomDynamicColors::brandA,
                    CustomDynamicColors::brandB,
                    CustomDynamicColors::brandC,
                    CustomDynamicColors::brandD,
                    CustomDynamicColors::underSurface,
                    CustomDynamicColors::shadeActive,
                    CustomDynamicColors::onShadeActive,
                    CustomDynamicColors::onShadeActiveVariant,
                    CustomDynamicColors::shadeInactive,
                    CustomDynamicColors::onShadeInactive,
                    CustomDynamicColors::onShadeInactiveVariant,
                    CustomDynamicColors::shadeDisabled,
                    CustomDynamicColors::overviewBackground,
                    CustomDynamicColors::surfaceEffect0,
                    CustomDynamicColors::surfaceEffect1,
                    CustomDynamicColors::surfaceEffect2,
                    CustomDynamicColors::surfaceEffect3,
                    CustomDynamicColors::surfaceEffect0Fallback,
                    CustomDynamicColors::surfaceEffect4,
                    CustomDynamicColors::genWidget);

    private CustomDynamicColors() {}

    // CLOCK COLORS
    /** Widget background color. */
    public static DynamicColor widgetBackground() {
        return new DynamicColor.Builder()
                .setName("widget_background")
                .setPalette((s) -> s.secondaryPalette)
                .setTone((s) -> s.isDark ? 20.0 : 95.0)
                .setIsBackground(true)
                .build();
    }

    /** Clock Hour color. */
    public static DynamicColor clockHour() {
        return new DynamicColor.Builder()
                .setName("clock_hour")
                .setPalette((s) -> s.isDark ? s.primaryPalette : s.secondaryPalette)
                .setTone((s) -> s.isDark ? 80.0 : 30.0)
                .setIsBackground(false)
                .setBackground((s) -> widgetBackground())
                .setContrastCurve((s) -> new ContrastCurve(4.0, 4.0, 5.0, 15.0))
                .setToneDeltaPair(
                        (s) ->
                                new ToneDeltaPair(
                                        clockHour(),
                                        clockMinute(),
                                        10.0,
                                        TonePolarity.DARKER,
                                        ToneDeltaPair.DeltaConstraint.FARTHER))
                .build();
    }

    /** Clock Minute color. */
    public static DynamicColor clockMinute() {
        return new DynamicColor.Builder()
                .setName("clock_minute")
                .setPalette((s) -> s.primaryPalette)
                .setTone((s) -> s.isDark ? 90.0 : 40.0)
                .setIsBackground(false)
                .setBackground((s) -> widgetBackground())
                .setContrastCurve((s) -> new ContrastCurve(6.5, 6.5, 10.0, 15.0))
                .build();
    }

    /** Clock Second color. */
    public static DynamicColor clockSecond() {
        return new DynamicColor.Builder()
                .setName("clock_second")
                .setPalette((s) -> s.tertiaryPalette)
                .setTone((s) -> s.isDark ? 90.0 : 40.0)
                .setIsBackground(false)
                .setBackground((s) -> widgetBackground())
                .setContrastCurve((s) -> new ContrastCurve(5.0, 5.0, 70.0, 11.0))
                .build();
    }

    /** Weather Temp color. */
    public static DynamicColor weatherTemp() {
        return new DynamicColor.Builder()
                .setName("weather_temp")
                .setPalette((s) -> s.primaryPalette)
                .setTone((s) -> s.isDark ? 80.0 : 40.0)
                .setIsBackground(false)
                .setBackground((s) -> widgetBackground())
                .setContrastCurve((s) -> new ContrastCurve(5.0, 5.0, 70.0, 11.0))
                .build();
    }

    // THEME APP ICONS
    /** Theme App color. */
    public static DynamicColor themeApp() {
        return new DynamicColor.Builder()
                .setName("theme_app")
                .setPalette((s) -> s.isDark ? s.secondaryPalette : s.primaryPalette)
                .setTone(
                        (s) -> {
                            if (s.isDark) {
                                return switch (s.variant) {
                                    case TONAL_SPOT, EXPRESSIVE ->
                                            tMinC(s.primaryPalette, 20.0, 93.0);
                                    case VIBRANT -> tMinC(s.primaryPalette, 66.0, 93.0);
                                    default -> 20.0;
                                };
                            } else {
                                return switch (s.variant) {
                                    case TONAL_SPOT -> tMaxC(s.primaryPalette, 0.0, 90.0);
                                    case EXPRESSIVE ->
                                            Hct.isCyan(s.primaryPalette.getHue())
                                                    ? 88.0
                                                    : tMaxC(s.primaryPalette, 78.0, 90.0);
                                    case VIBRANT ->
                                            Hct.isCyan(s.primaryPalette.getHue())
                                                    ? 88.0
                                                    : tMaxC(s.primaryPalette, 0.0, 66.0);
                                    default -> 90.0;
                                };
                            }
                        })
                .setIsBackground(true)
                .build();
    }

    /** On Theme App color. */
    public static DynamicColor onThemeApp() {
        return new DynamicColor.Builder()
                .setName("on_theme_app")
                .setPalette((s) -> s.primaryPalette)
                .setTone((s) -> s.isDark ? 80.0 : 30.0)
                .setIsBackground(false)
                .setBackground((s) -> themeApp())
                .setContrastCurve((s) -> new ContrastCurve(7, 7, 11, 21))
                .build();
    }

    /** Theme App Ring color. */
    public static DynamicColor themeAppRing() {
        return new DynamicColor.Builder()
                .setName("theme_app_ring")
                .setPalette((s) -> s.primaryPalette)
                .setTone(
                        (s) -> {
                            return switch (s.variant) {
                                case TONAL_SPOT, EXPRESSIVE -> tMaxC(s.primaryPalette, 0.0, 70.0);
                                case VIBRANT -> tMaxC(s.primaryPalette);
                                default -> 70.0;
                            };
                        })
                .setIsBackground(true)
                .setBackground((s) -> MATERIAL_DYNAMIC_COLORS.surfaceContainerHigh())
                .setContrastCurve((s) -> new ContrastCurve(1.8, 1.8, 3.0, 4.5))
                .build();
    }

    /** Theme Notif color. */
    public static DynamicColor themeNotif() {
        return new DynamicColor.Builder()
                .setName("theme_notif")
                .setPalette((s) -> s.tertiaryPalette)
                .setTone((s) -> tMinC(s.tertiaryPalette, 80.0, 93))
                .setBackground((s) -> themeAppRing())
                .setContrastCurve((s) -> new ContrastCurve(1.0, 1.0, 1.0, 1.0))
                .setToneDeltaPair(
                        (s) ->
                                new ToneDeltaPair(
                                        themeNotif(),
                                        themeAppRing(),
                                        5.0,
                                        RELATIVE_LIGHTER,
                                        FARTHER))
                .build();
    }

    // SUPER G COLORS
    /** Brand A color. */
    public static DynamicColor brandA() {
        return new DynamicColor.Builder()
                .setName("brand_a")
                .setPalette((s) -> s.primaryPalette)
                .setTone((s) -> s.isDark ? 80.0 : 40.0)
                .setBackground((s) -> MATERIAL_DYNAMIC_COLORS.surfaceContainerLow())
                .setContrastCurve(
                        (s) ->
                                s.isDark
                                        ? new ContrastCurve(10.0, 10.0, 12.0, 13.0)
                                        : new ContrastCurve(6.0, 6.0, 9.0, 12.0))
                .build();
    }

    /** Brand B color. */
    public static DynamicColor brandB() {
        return new DynamicColor.Builder()
                .setName("brand_b")
                .setPalette((s) -> s.secondaryPalette)
                .setTone((s) -> s.isDark ? 98.0 : 70.0)
                .setBackground((s) -> MATERIAL_DYNAMIC_COLORS.surfaceContainerLow())
                .setContrastCurve(
                        (s) ->
                                s.isDark
                                        ? new ContrastCurve(16.0, 16.0, 16.5, 17.0)
                                        : new ContrastCurve(2.0, 2.0, 3.0, 4.5))
                .build();
    }

    /** Brand C color. */
    public static DynamicColor brandC() {
        return new DynamicColor.Builder()
                .setName("brand_c")
                .setPalette((s) -> s.primaryPalette)
                .setTone((s) -> s.isDark ? 60.0 : 50.0)
                .setBackground((s) -> MATERIAL_DYNAMIC_COLORS.surfaceContainerLow())
                .setContrastCurve(
                        (s) ->
                                s.isDark
                                        ? new ContrastCurve(6.0, 6.0, 9.0, 11.0)
                                        : new ContrastCurve(4.0, 4.0, 7.0, 8.0))
                .build();
    }

    /** Brand D color. */
    public static DynamicColor brandD() {
        return new DynamicColor.Builder()
                .setName("brand_d")
                .setPalette((s) -> s.tertiaryPalette)
                .setTone((s) -> s.isDark ? 90.0 : 59.0)
                .setBackground((s) -> MATERIAL_DYNAMIC_COLORS.surfaceContainerLow())
                .setContrastCurve(
                        (s) ->
                                s.isDark
                                        ? new ContrastCurve(13.0, 13.0, 14.0, 15.0)
                                        : new ContrastCurve(3.0, 3.0, 4.5, 6.0))
                .build();
    }

    // QUICK SETTING TILES
    /** Under Surface color. */
    public static DynamicColor underSurface() {
        return new DynamicColor.Builder()
                .setName("under_surface")
                .setPalette((s) -> s.primaryPalette)
                .setTone((s) -> 0.0)
                .setIsBackground(true)
                .build();
    }

    /** Shade Active color. */
    public static DynamicColor shadeActive() {
        return new DynamicColor.Builder()
                .setName("shade_active")
                .setPalette((s) -> s.primaryPalette)
                .setTone((s) -> 90.0)
                .setIsBackground(true)
                .setBackground((s) -> underSurface())
                .setContrastCurve((s) -> new ContrastCurve(3.0, 3.0, 4.5, 7.0))
                .setToneDeltaPair(
                        (s) ->
                                new ToneDeltaPair(
                                        shadeActive(),
                                        shadeInactive(),
                                        30.0,
                                        TonePolarity.LIGHTER,
                                        ToneDeltaPair.DeltaConstraint.FARTHER))
                .build();
    }

    /** On Shade Active color. */
    public static DynamicColor onShadeActive() {
        return new DynamicColor.Builder()
                .setName("on_shade_active")
                .setPalette((s) -> s.primaryPalette)
                .setTone((s) -> 10.0)
                .setIsBackground(false)
                .setBackground((s) -> shadeActive())
                .setContrastCurve((s) -> new ContrastCurve(4.5, 4.5, 7.0, 11.0))
                .setToneDeltaPair(
                        (s) ->
                                new ToneDeltaPair(
                                        onShadeActive(),
                                        onShadeActiveVariant(),
                                        20.0,
                                        TonePolarity.RELATIVE_LIGHTER,
                                        ToneDeltaPair.DeltaConstraint.FARTHER))
                .build();
    }

    /** On Shade Active Variant color. */
    public static DynamicColor onShadeActiveVariant() {
        return new DynamicColor.Builder()
                .setName("on_shade_active_variant")
                .setPalette((s) -> s.primaryPalette)
                .setTone((s) -> 30.0)
                .setIsBackground(false)
                .setBackground((s) -> shadeActive())
                .setContrastCurve((s) -> new ContrastCurve(4.5, 4.5, 7.0, 11.0))
                .build();
    }

    /** Shade Inactive color. */
    public static DynamicColor shadeInactive() {
        return new DynamicColor.Builder()
                .setName("shade_inactive")
                .setPalette((s) -> s.neutralPalette)
                .setTone((s) -> 20.0)
                .setIsBackground(true)
                .setBackground((s) -> underSurface())
                .setContrastCurve((s) -> new ContrastCurve(1.0, 1.0, 1.0, 1.0))
                .setToneDeltaPair(
                        (s) ->
                                new ToneDeltaPair(
                                        shadeInactive(),
                                        shadeDisabled(),
                                        15.0,
                                        TonePolarity.LIGHTER,
                                        ToneDeltaPair.DeltaConstraint.FARTHER))
                .build();
    }

    /** On Shade Inactive color. */
    public static DynamicColor onShadeInactive() {
        return new DynamicColor.Builder()
                .setName("on_shade_inactive")
                .setPalette((s) -> s.neutralVariantPalette)
                .setTone((s) -> 90.0)
                .setIsBackground(false)
                .setBackground((s) -> shadeInactive())
                .setContrastCurve((s) -> new ContrastCurve(4.5, 4.5, 7.0, 11.0))
                .setToneDeltaPair(
                        (s) ->
                                new ToneDeltaPair(
                                        onShadeInactive(),
                                        onShadeInactiveVariant(),
                                        10.0,
                                        TonePolarity.RELATIVE_LIGHTER,
                                        ToneDeltaPair.DeltaConstraint.FARTHER))
                .build();
    }

    /** On Shade Inactive Variant color. */
    public static DynamicColor onShadeInactiveVariant() {
        return new DynamicColor.Builder()
                .setName("on_shade_inactive_variant")
                .setPalette((s) -> s.neutralVariantPalette)
                .setTone((s) -> 80.0)
                .setIsBackground(false)
                .setBackground((s) -> shadeInactive())
                .setContrastCurve((s) -> new ContrastCurve(4.5, 4.5, 7.0, 11.0))
                .build();
    }

    /** Shade Disabled color. */
    public static DynamicColor shadeDisabled() {
        return new DynamicColor.Builder()
                .setName("shade_disabled")
                .setPalette((s) -> s.neutralPalette)
                .setTone((s) -> 4.0)
                .setIsBackground(false)
                .setBackground((s) -> underSurface())
                .setContrastCurve((s) -> new ContrastCurve(1.0, 1.0, 1.0, 1.0))
                .build();
    }

    /** Overview Background color. */
    public static DynamicColor overviewBackground() {
        return new DynamicColor.Builder()
                .setName("overview_background")
                .setPalette((s) -> s.neutralVariantPalette)
                .setTone((s) -> s.isDark ? 35.0 : 80.0)
                .setIsBackground(true)
                .build();
    }

    /** Surface Effect0 color. */
    public static DynamicColor surfaceEffect0() {
        return new DynamicColor.Builder()
                .setName("surface_effect_0")
                .setPalette((s) -> s.primaryPalette)
                .setTone((s) -> s.isDark ? 20.0 : 90.0)
                .setIsBackground(true)
                .setOpacity((s) -> .5)
                .build();
    }

    /** Surface Effect1 color. */
    public static DynamicColor surfaceEffect1() {
        return new DynamicColor.Builder()
                .setName("surface_effect_1")
                .setPalette((s) -> s.neutralPalette)
                .setTone((s) -> s.isDark ? 6.0 : 98.0)
                .setIsBackground(true)
                .setOpacity((s) -> .54)
                .build();
    }

    /** Surface Effect2 color. */
    public static DynamicColor surfaceEffect2() {
        return new DynamicColor.Builder()
                .setName("surface_effect_2")
                .setPalette((s) -> s.primaryPalette)
                .setTone((s) -> s.isDark ? 90.0 : 100.0)
                .setIsBackground(true)
                .setOpacity((s) -> s.isDark ? .15 : .32)
                .build();
    }

    /** Surface Effect3 color. */
    public static DynamicColor surfaceEffect3() {
        return new DynamicColor.Builder()
                .setName("surface_effect_3")
                .setPalette((s) -> s.primaryPalette)
                .setTone((s) -> s.isDark ? 90.0 : 40.0)
                .setIsBackground(true)
                .setOpacity((s) -> s.isDark ? .10 : .15)
                .build();
    }

    /** Surface Effect0 Fallback color. */
    public static DynamicColor surfaceEffect0Fallback() {
        return new DynamicColor.Builder()
                .setName("surface_effect_0_fallback")
                .setPalette((s) -> s.secondaryPalette)
                .setTone((s) -> s.isDark ? 20.0 : 80.0)
                .setIsBackground(true)
                .build();
    }

    /** Fifth layer color for blurred surface effects. */
    public static DynamicColor surfaceEffect4() {
        return new DynamicColor.Builder()
                .setName("surface_effect_4")
                .setPalette((s) -> s.primaryPalette)
                .setTone((s) -> s.isDark ? 85.0 : 16.0)
                .setIsBackground(true)
                .setOpacity((s) -> s.isDark ? .85 : .70)
                .build();
    }

    /** Color for Generative UX widgets. */
    public static DynamicColor genWidget() {
        return new DynamicColor.Builder()
                .setName("gen_widget")
                .setPalette((s) -> s.primaryPalette)
                .setTone((s) -> s.isDark ? 45.0 : 75.0)
                .setIsBackground(true)
                .build();
    }

    private static double findBestToneForChroma(
            double hue, double chroma, double tone, boolean byDecreasingTone) {
        double answer = tone;
        Hct bestCandidate = Hct.from(hue, chroma, answer);
        while (bestCandidate.getChroma() < chroma) {
            if (tone < 0 || tone > 100) {
                break;
            }
            tone += byDecreasingTone ? -1.0 : 1.0;
            Hct newCandidate = Hct.from(hue, chroma, tone);
            if (bestCandidate.getChroma() < newCandidate.getChroma()) {
                bestCandidate = newCandidate;
                answer = tone;
            }
        }
        return answer;
    }

    private static double tMaxC(TonalPalette palette) {
        return tMaxC(palette, 0, 100);
    }

    private static double tMaxC(TonalPalette palette, double lowerBound, double upperBound) {
        return tMaxC(palette, lowerBound, upperBound, 1);
    }

    private static double tMaxC(
            TonalPalette palette, double lowerBound, double upperBound, double chromaMultiplier) {
        double answer =
                findBestToneForChroma(
                        palette.getHue(), palette.getChroma() * chromaMultiplier, 100, true);
        return MathUtils.clampDouble(lowerBound, upperBound, answer);
    }

    private static double tMinC(TonalPalette palette) {
        return tMinC(palette, 0, 100);
    }

    private static double tMinC(TonalPalette palette, double lowerBound, double upperBound) {
        double answer = findBestToneForChroma(palette.getHue(), palette.getChroma(), 0, false);
        return MathUtils.clampDouble(lowerBound, upperBound, answer);
    }

}

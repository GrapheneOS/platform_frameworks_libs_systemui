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

package com.android.tunable

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.SpringSpec
import androidx.compose.material3.MotionScheme
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SpringsTest {

    @Test
    fun createAnimationSpec_custom_returnsCustomSpringSpec() {
        val params =
            SpringParameters.newBuilder()
                .setCustom(
                    SpringParameters.Custom.newBuilder().setDampingRatio(0.75f).setStiffness(150f)
                )
                .build()

        val spec = params.createSpringSpec<Float>(MaterialMotionDomain.Spatial, fakeMotionScheme)

        assertThat(spec).isInstanceOf(SpringSpec::class.java)
        val springSpec = spec as SpringSpec<Float>
        assertThat(springSpec.dampingRatio).isEqualTo(0.75f)
        assertThat(springSpec.stiffness).isEqualTo(150f)
    }

    @Test
    fun createAnimationSpec_token_unspecifiedScheme_spatial_default() {
        val params =
            createTokenParams(
                scheme = MaterialMotionScheme.UNSPECIFIED,
                type = MaterialSpringType.DEFAULT,
            )
        val spec = params.createSpringSpec<Float>(MaterialMotionDomain.Spatial, fakeMotionScheme)
        assertThat(spec).isSameInstanceAs(fakeDefaultSpatialSpec)
    }

    @Test
    fun createAnimationSpec_token_unspecifiedScheme_spatial_fast() {
        val params =
            createTokenParams(
                scheme = MaterialMotionScheme.UNSPECIFIED,
                type = MaterialSpringType.FAST,
            )
        val spec = params.createSpringSpec<Float>(MaterialMotionDomain.Spatial, fakeMotionScheme)
        assertThat(spec).isSameInstanceAs(fakeFastSpatialSpec)
    }

    @Test
    fun createAnimationSpec_token_unspecifiedScheme_spatial_slow() {
        val params =
            createTokenParams(
                scheme = MaterialMotionScheme.UNSPECIFIED,
                type = MaterialSpringType.SLOW,
            )
        val spec = params.createSpringSpec<Float>(MaterialMotionDomain.Spatial, fakeMotionScheme)
        assertThat(spec).isSameInstanceAs(fakeSlowSpatialSpec)
    }

    @Test
    fun createAnimationSpec_token_unspecifiedScheme_effect_default() {
        val params =
            createTokenParams(
                scheme = MaterialMotionScheme.UNSPECIFIED,
                type = MaterialSpringType.DEFAULT,
            )
        val spec = params.createSpringSpec<Float>(MaterialMotionDomain.Effects, fakeMotionScheme)
        assertThat(spec).isSameInstanceAs(fakeDefaultEffectsSpec)
    }

    @Test
    fun createAnimationSpec_token_unspecifiedScheme_effect_fast() {
        val params =
            createTokenParams(
                scheme = MaterialMotionScheme.UNSPECIFIED,
                type = MaterialSpringType.FAST,
            )
        val spec = params.createSpringSpec<Float>(MaterialMotionDomain.Effects, fakeMotionScheme)
        assertThat(spec).isSameInstanceAs(fakeFastEffectsSpec)
    }

    @Test
    fun createAnimationSpec_token_unspecifiedScheme_effect_slow() {
        val params =
            createTokenParams(
                scheme = MaterialMotionScheme.UNSPECIFIED,
                type = MaterialSpringType.SLOW,
            )
        val spec = params.createSpringSpec<Float>(MaterialMotionDomain.Effects, fakeMotionScheme)
        assertThat(spec).isSameInstanceAs(fakeSlowEffectsSpec)
    }

    @Test
    fun createAnimationSpec_token_standardScheme_returnsSpec() {
        val params =
            createTokenParams(
                scheme = MaterialMotionScheme.STANDARD,
                type = MaterialSpringType.DEFAULT,
            )
        val spec = params.createSpringSpec<Float>(MaterialMotionDomain.Spatial, fakeMotionScheme)

        val expectedSpec = MotionScheme.standard().defaultSpatialSpec<Float>()
        assertThat(spec).isEqualTo(expectedSpec)
    }

    @Test
    fun createAnimationSpec_token_expressiveScheme_returnsSpec() {
        val params =
            createTokenParams(
                scheme = MaterialMotionScheme.EXPRESSIVE,
                type = MaterialSpringType.DEFAULT,
            )
        val spec = params.createSpringSpec<Float>(MaterialMotionDomain.Spatial, fakeMotionScheme)

        val expectedSpec = MotionScheme.expressive().defaultSpatialSpec<Float>()
        assertThat(spec).isEqualTo(expectedSpec)
    }

    @Test
    fun createAnimationSpec_specNotSet_spatial_usesDefaultSpatialSpec() {
        val params = SpringParameters.getDefaultInstance()
        val spec = params.createSpringSpec<Float>(MaterialMotionDomain.Spatial, fakeMotionScheme)
        assertThat(spec).isSameInstanceAs(fakeDefaultSpatialSpec)
    }

    @Test
    fun createAnimationSpec_specNotSet_effects_usesDefaultEffectsSpec() {
        val params = SpringParameters.getDefaultInstance()
        val spec = params.createSpringSpec<Float>(MaterialMotionDomain.Effects, fakeMotionScheme)
        assertThat(spec).isSameInstanceAs(fakeDefaultEffectsSpec)
    }

    private fun createTokenParams(
        scheme: MaterialMotionScheme,
        type: MaterialSpringType,
    ): SpringParameters {
        return SpringParameters.newBuilder()
            .setToken(SpringParameters.MaterialToken.newBuilder().setScheme(scheme).setType(type))
            .build()
    }

    private val fakeDefaultEffectsSpec = SpringSpec<Float>(1f, 1f)
    private val fakeFastEffectsSpec = SpringSpec<Float>(2f, 2f)
    private val fakeSlowEffectsSpec = SpringSpec<Float>(3f, 3f)
    private val fakeDefaultSpatialSpec = SpringSpec<Float>(4f, 4f)
    private val fakeFastSpatialSpec = SpringSpec<Float>(5f, 5f)
    private val fakeSlowSpatialSpec = SpringSpec<Float>(6f, 6f)

    @Suppress("UNCHECKED_CAST")
    private val fakeMotionScheme =
        object : MotionScheme {
            override fun <T> defaultEffectsSpec(): FiniteAnimationSpec<T> =
                fakeDefaultEffectsSpec as FiniteAnimationSpec<T>

            override fun <T> fastEffectsSpec(): FiniteAnimationSpec<T> =
                fakeFastEffectsSpec as FiniteAnimationSpec<T>

            override fun <T> slowEffectsSpec(): FiniteAnimationSpec<T> =
                fakeSlowEffectsSpec as FiniteAnimationSpec<T>

            override fun <T> defaultSpatialSpec(): FiniteAnimationSpec<T> =
                fakeDefaultSpatialSpec as FiniteAnimationSpec<T>

            override fun <T> fastSpatialSpec(): FiniteAnimationSpec<T> =
                fakeFastSpatialSpec as FiniteAnimationSpec<T>

            override fun <T> slowSpatialSpec(): FiniteAnimationSpec<T> =
                fakeSlowSpatialSpec as FiniteAnimationSpec<T>
        }
}

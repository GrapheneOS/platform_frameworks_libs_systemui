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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember

/**
 * Remembers a Spatial [SpringSpec], resolved from this [SpringParameters].
 *
 * Recomposes when these parameters or the ambient [MotionScheme] change.
 */
@Composable
fun <T> SpringParameters.rememberSpatialSpringSpec(): SpringSpec<T> {
    return rememberSpringSpec(MaterialMotionDomain.Spatial)
}

/**
 * Remembers an Effects [SpringSpec], resolved from this [SpringParameters].
 *
 * Recomposes when these parameters or the ambient [MotionScheme] change.
 */
@Composable
fun <T> SpringParameters.rememberEffectsSpringSpec(): SpringSpec<T> {
    return rememberSpringSpec(MaterialMotionDomain.Effects)
}

/** The domain of the animation, see go/motion-system. */
sealed interface MaterialMotionDomain {

    /**
     * Spatial spring tokens.
     *
     * Used for a nimations that move something on screen, for example the x and y position,
     * rotation, size, rounded corners.
     *
     * See go/motion-system#b99b0d12-e9c8-4605-96dd-e3f17bfe9538
     */
    object Spatial : MaterialMotionDomain

    /**
     * Effects spring tokens.
     *
     * Used to animate properties such as color and opacity animations.
     *
     * See go/motion-system#142c8835-7474-4f74-b2eb-e1187051ec1f
     */
    object Effects : MaterialMotionDomain
}

/**
 * Remembers a [SpringSpec] resolved from this [SpringParameters] for the given [domain].
 *
 * Recomposes when these parameters, the [domain], or the ambient [MotionScheme] change.
 *
 * @param domain The motion domain to resolve the spec for.
 */
@Composable
fun <T> SpringParameters.rememberSpringSpec(domain: MaterialMotionDomain): SpringSpec<T> {
    val motionScheme = MaterialTheme.motionScheme
    return remember(this, motionScheme, domain) {
        createSpringSpec(domain = domain, defaultMotionScheme = motionScheme)
    }
}

/**
 * Resolves this [SpringParameters] into a [SpringSpec] for the given [domain].
 * - For [SpringParameters.MaterialToken] specs, maps the token's [MaterialMotionScheme] and
 *   [MaterialSpringType] to the corresponding spec in the resolved [MotionScheme] based on the
 *   [domain].
 * - For [SpringParameters.Custom] specs, constructs a raw [SpringSpec] using the damping ratio and
 *   stiffness.
 *
 * @param domain The motion domain determining whether to use spatial or effects specs for tokens.
 * @param defaultMotionScheme Fallback [MotionScheme] when the token's scheme is
 *   [MaterialMotionScheme.UNSPECIFIED].
 */
fun <T> SpringParameters.createSpringSpec(
    domain: MaterialMotionDomain,
    defaultMotionScheme: MotionScheme,
): SpringSpec<T> {
    return when (specCase) {
        SpringParameters.SpecCase.TOKEN -> {

            val scheme =
                when (token.scheme) {
                    MaterialMotionScheme.STANDARD -> MotionScheme.standard()
                    MaterialMotionScheme.EXPRESSIVE -> MotionScheme.expressive()
                    MaterialMotionScheme.UNSPECIFIED -> defaultMotionScheme
                    MaterialMotionScheme.UNRECOGNIZED -> defaultMotionScheme
                }

            when (token.type) {
                MaterialSpringType.DEFAULT -> scheme.defaultSpec(domain)
                MaterialSpringType.FAST -> scheme.fastSpec(domain)
                MaterialSpringType.SLOW -> scheme.slowSpec(domain)
                MaterialSpringType.UNRECOGNIZED -> scheme.defaultSpec(domain)
            }
        }

        SpringParameters.SpecCase.CUSTOM -> SpringSpec(custom.dampingRatio, custom.stiffness)

        SpringParameters.SpecCase.SPEC_NOT_SET -> defaultMotionScheme.defaultSpec(domain)
    }
}

private fun <T> MotionScheme.defaultSpec(domain: MaterialMotionDomain): SpringSpec<T> {
    return when (domain) {
        MaterialMotionDomain.Effects -> checkSpringSpec(defaultEffectsSpec())
        MaterialMotionDomain.Spatial -> checkSpringSpec(defaultSpatialSpec())
    }
}

private fun <T> MotionScheme.fastSpec(domain: MaterialMotionDomain): SpringSpec<T> {
    return when (domain) {
        MaterialMotionDomain.Effects -> checkSpringSpec(fastEffectsSpec())
        MaterialMotionDomain.Spatial -> checkSpringSpec(fastSpatialSpec())
    }
}

private fun <T> MotionScheme.slowSpec(domain: MaterialMotionDomain): SpringSpec<T> {
    return when (domain) {
        MaterialMotionDomain.Effects -> checkSpringSpec(slowEffectsSpec())
        MaterialMotionDomain.Spatial -> checkSpringSpec(slowSpatialSpec())
    }
}

private fun <T> checkSpringSpec(spec: FiniteAnimationSpec<T>): SpringSpec<T> {
    check(spec is SpringSpec<T>) {
        "MotionScheme-returned spring types are expected to be SpringSpec, but got $spec"
    }
    return spec
}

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

package com.android.tools.dagger.mutation

import com.android.tools.dagger.mutation.AnnotationListValueRef.Companion.asValueRef
import com.android.tools.dagger.mutation.TypeUtils.className
import com.google.devtools.ksp.symbol.KSClassDeclaration
import dagger.Component
import dagger.Subcomponent

data class TargetType(
    val type: AnnotationRef,
    val builderType: AnnotationRef,
    val modules: AnnotationListValueRef,
    val generateHelper: Boolean,
) {

    companion object {

        private val COMPONENT_TYPE =
            TargetType(
                type = AnnotationRef.COMPONENT,
                builderType = AnnotationRef.COMPONENT_BUILDER,
                modules = Component::modules.asValueRef(),
                generateHelper = true,
            )

        private val SUBCOMPONENT_TYPE =
            TargetType(
                type = AnnotationRef.SUBCOMPONENT,
                builderType = AnnotationRef.SUBCOMPONENT_BUILDER,
                modules = Subcomponent::modules.asValueRef(),
                generateHelper = false,
            )

        fun KSClassDeclaration.resolveTargetType() =
            if (annotations.any { it.className() == COMPONENT_TYPE.modules.className })
                COMPONENT_TYPE
            else SUBCOMPONENT_TYPE
    }
}

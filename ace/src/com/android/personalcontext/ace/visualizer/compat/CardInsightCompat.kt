/*
 * Copyright (C) 2026 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
@file:Suppress("FlaggedApi", "NewApi")

package com.android.personalcontext.ace.visualizer.compat

import android.service.personalcontext.insight.ContextInsight

/** Note: Before accessing any of the vals, first check [isCardInsight]. */
interface CardInsightCompat {

    /** Whether the [ContextInsight] is a card insight. */
    fun ContextInsight.isCardInsight(): Boolean = false

    /** Returns the title of this card insight. */
    val ContextInsight.title: ContextInsight?
        get() = throw UnsupportedOperationException()

    /** Returns the header of this card insight. */
    val ContextInsight.header: ContextInsight?
        get() = throw UnsupportedOperationException()

    /** Returns the body of this card insight. */
    val ContextInsight.body: ContextInsight
        get() = throw UnsupportedOperationException()

    /** Returns the footer of this card insight. */
    val ContextInsight.footer: ContextInsight?
        get() = throw UnsupportedOperationException()

    /** Returns the actions of this card insight. */
    val ContextInsight.actions: ContextInsight?
        get() = throw UnsupportedOperationException()
}

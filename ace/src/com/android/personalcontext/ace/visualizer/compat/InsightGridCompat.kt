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
import com.android.personalcontext.ace.common.InsightGridItem

/** Note: Before accessing any of the vals, first check [isInsightGrid]. */
interface InsightGridCompat {

    /** Whether the [ContextInsight] is an insight grid. */
    fun ContextInsight.isInsightGrid(): Boolean = false

    /** The total span capacity for phone devices. */
    val totalSpanCapacityPhone: Int
        get() = throw UnsupportedOperationException()

    /** The total span capacity for watch devices. */
    val totalSpanCapacityWatch: Int
        get() = throw UnsupportedOperationException()

    /** Returns the items of this insight grid. */
    val ContextInsight.items: List<InsightGridItem>
        get() = throw UnsupportedOperationException()
}

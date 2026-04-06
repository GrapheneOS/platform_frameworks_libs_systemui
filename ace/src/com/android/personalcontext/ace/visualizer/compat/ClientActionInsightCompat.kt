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

import android.os.Bundle
import android.service.personalcontext.insight.BundleInsight
import android.service.personalcontext.insight.ContextInsight
import android.service.personalcontext.insight.InsightCollection
import android.service.personalcontext.insight.InsightDisplayDetails

/** Note: Before accessing any of the vals, first check [isClientActionInsight]. */
interface ClientActionInsightCompat {

    /** Whether the [ContextInsight] is a client action insight. */
    fun ContextInsight.isClientActionInsight(): Boolean =
        ((this as? InsightCollection)?.insights?.firstOrNull() as? BundleInsight)
            ?.insightTypeName == CLIENT_ACTION_INSIGHT_TYPE_NAME &&
            runCatching { clientActionParams }.isSuccess &&
            runCatching { insightDisplayDetails }.isSuccess

    /** Returns the client action params as an opaque Bundle to prevent ClassNotFoundException. */
    val ContextInsight.clientActionParams: Bundle?
        get() =
            requireNotNull(
                ((this as InsightCollection).insights.firstOrNull() as BundleInsight)
                    .dataBundle
                    .getBundle(CLIENT_ACTION_PARAMS_KEY)
            )

    /** Returns the insight display details of this client action insight. */
    val ContextInsight.insightDisplayDetails: InsightDisplayDetails?
        get() =
            requireNotNull(
                ((this as InsightCollection).insights.firstOrNull() as BundleInsight)
                    .dataBundle
                    .getParcelable(INSIGHT_DISPLAY_DETAILS_KEY, InsightDisplayDetails::class.java)
            )

    companion object {
        const val CLIENT_ACTION_PARAMS_KEY = "CLIENT_ACTION_PARAMS_KEY"
        const val INSIGHT_DISPLAY_DETAILS_KEY = "INSIGHT_DISPLAY_DETAILS_KEY"
        const val CLIENT_ACTION_INSIGHT_TYPE_NAME = "ClientActionInsight"
    }
}

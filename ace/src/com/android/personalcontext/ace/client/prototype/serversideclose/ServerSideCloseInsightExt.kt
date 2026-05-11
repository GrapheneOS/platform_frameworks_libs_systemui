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
package com.android.personalcontext.ace.client.prototype.serversideclose

import android.service.personalcontext.insight.ContextInsight
import android.service.personalcontext.insight.InsightDisplayDetails
import com.android.personalcontext.ace.client.prototype.PrototypeInsightUtils.toContextInsight
import com.android.personalcontext.ace.common.DisplayableInsight

/**
 * A convenience extension function to convert a framework [ServerSideCloseInsight] into a
 * [DisplayableInsight].
 */
fun ServerSideCloseInsight.asDisplayableInsight(): DisplayableInsight? {
    val insightDisplayDetails = insightDisplayDetails ?: return null

    return object : DisplayableInsight {
        override val displayDetails: InsightDisplayDetails
            get() = insightDisplayDetails

        override val originalInsight: ContextInsight
            get() = this@asDisplayableInsight.toContextInsight()
    }
}

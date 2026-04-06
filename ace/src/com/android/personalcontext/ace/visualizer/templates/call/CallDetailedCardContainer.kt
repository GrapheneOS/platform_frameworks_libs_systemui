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

package com.android.personalcontext.ace.visualizer.templates.call

import android.app.RemoteAction
import android.service.personalcontext.PersonalContextManager
import android.service.personalcontext.insight.ActionableInsight
import android.service.personalcontext.insight.ContextInsight
import android.service.personalcontext.insight.DisplayInsight
import android.service.personalcontext.insight.InsightDisplayDetails
import android.service.personalcontext.insight.interaction.InsightEvent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.android.personalcontext.ace.visualizer.R
import com.android.personalcontext.ace.visualizer.templates.LocalInsightEventReporter
import com.android.personalcontext.ace.visualizer.templates.LocalPublishedContextInsight
import com.android.personalcontext.ace.visualizer.templates.LocalRenderToken
import com.android.personalcontext.ace.visualizer.templates.call.CallWidgetConstants.IconSizeLarge
import com.android.personalcontext.ace.visualizer.templates.call.CallWidgetConstants.RoundedCornerSizeLarge
import com.android.personalcontext.ace.visualizer.templates.call.CallWidgetConstants.RoundedCornerSizeMedium
import com.android.personalcontext.ace.visualizer.templates.ui.common.grid.JustifiedWrapLayout
import com.android.personalcontext.ace.visualizer.templates.utils.RemoteActionUtils.execute

private const val TAG = "CallDetailedCardContainer"

/** The container for a single detailed card in the Magic Cue Call widget. */
@Composable
internal fun CallDetailedCardContainer(card: CallVisualizerDetailedCard) {
    Card(
        colors =
            CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
            ),
        shape = RoundedCornerShape(RoundedCornerSizeLarge),
    ) {
        Column(
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp)
        ) {
            CardHeader(cardTitle = card.title, deeplink = card.deeplink)
            Spacer(modifier = Modifier.height(16.dp))

            val totalSpanCapacity = LocalInsightGridCompat.current.totalSpanCapacityPhone
            JustifiedWrapLayout(items = card.items, totalSpanCapacity = totalSpanCapacity) { item ->
                if (item.insight is DisplayInsight) {
                    CardItem((item.insight as DisplayInsight).details)
                }
            }
            card.feedback?.let { CardFeedback(feedbackInsight = it, shouldReportEvent = true) }
        }
    }
}

/** Represents a single item in a row. This is the smallest unit of data in a row. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CardItem(details: InsightDisplayDetails) {
    Surface(
        modifier = Modifier.fillMaxSize(),
        shape = RoundedCornerShape(RoundedCornerSizeMedium),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(
            modifier =
                Modifier.fillMaxSize()
                    .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 8.dp)
                    .thenIfNotNull(details.contentDescription?.toString()) {
                        Modifier.clearAndSetSemantics { contentDescription = it }
                    }
        ) {
            Text(
                // TODO: b/496451318 - nullOrBlank() should be rejected as a card
                text = details.title?.toString() ?: "",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                // TODO: b/496451318 - nullOrBlank() should be rejected as a card
                text = details.subtitle?.toString() ?: "",
                style = MaterialTheme.typography.titleLargeEmphasized,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CardHeader(cardTitle: DisplayInsight, deeplink: ActionableInsight?) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        // TODO: b/496451318 - nullOrBlank() should be rejected as a card
        CardTitle(title = cardTitle.details.title?.toString() ?: "", titleInsight = cardTitle)
        deeplink?.actionDetails?.remoteAction?.let { SourceNavigationButton(it, deeplink) }
    }
}

@Composable
private fun RowScope.CardTitle(title: String, titleInsight: DisplayInsight) {
    // Metrics logging START
    val context = LocalContext.current
    val insightEventReporter = LocalInsightEventReporter.current
    val publishedInsight = LocalPublishedContextInsight.current
    val renderToken = LocalRenderToken.current

    val personalContextManager = remember {
        context.getSystemService(PersonalContextManager::class.java)
    }

    fun reportEvent(insight: ContextInsight, event: Int) {
        with(insightEventReporter) {
            personalContextManager?.reportChildInsightEvent(
                publishedInsight,
                insight,
                event,
                renderToken,
            )
        }
    }

    var hasReportedImpression by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!hasReportedImpression) {
            reportEvent(titleInsight, InsightEvent.EVENT_SHOW)
            hasReportedImpression = true
        }
    }
    // Metrics logging END

    Text(
        modifier = Modifier.weight(1f),
        // TODO: b/496451318 - nullOrBlank() should be rejected as a card
        text = title,
        style = MaterialTheme.typography.titleLargeEmphasized,
        color = MaterialTheme.colorScheme.onSurface,
    )
}

@Composable
private fun RowScope.SourceNavigationButton(
    dataSource: RemoteAction,
    deeplinkInsight: ActionableInsight,
) {
    // Metrics logging START
    val context = LocalContext.current
    val insightEventReporter = LocalInsightEventReporter.current
    val publishedInsight = LocalPublishedContextInsight.current
    val renderToken = LocalRenderToken.current

    val personalContextManager = remember {
        context.getSystemService(PersonalContextManager::class.java)
    }

    fun reportEvent(insight: ContextInsight, event: Int) {
        with(insightEventReporter) {
            personalContextManager?.reportChildInsightEvent(
                publishedInsight,
                insight,
                event,
                renderToken,
            )
        }
    }

    var hasReportedImpression by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!hasReportedImpression) {
            reportEvent(deeplinkInsight, InsightEvent.EVENT_SHOW)
            hasReportedImpression = true
        }
    }
    // Metrics logging END

    IconButton(
        modifier = Modifier.size(IconSizeLarge),
        onClick = {
            reportEvent(deeplinkInsight, InsightEvent.EVENT_USER_TAP)
            dataSource.execute(context)
        },
    ) {
        Icon(
            modifier = Modifier.size(IconSizeLarge),
            // TODO: b/478370510 - Use whatever icon is in the insight data.
            // gs_open_in_new_vd_theme_24
            // can be used as default
            painter = painterResource(R.drawable.gs_open_in_new_vd_theme_24),
            tint = MaterialTheme.colorScheme.secondary,
            contentDescription = dataSource.contentDescription.toString(),
        )
    }
}

/**
 * Applies [modify] to this modifier if [value] is not null. The non-null [value] is passed as the
 * argument to the [modify] lambda.
 */
private fun <T> Modifier.thenIfNotNull(value: T?, modify: (T) -> Modifier): Modifier =
    if (value != null) {
        this.then(modify(value))
    } else {
        this
    }

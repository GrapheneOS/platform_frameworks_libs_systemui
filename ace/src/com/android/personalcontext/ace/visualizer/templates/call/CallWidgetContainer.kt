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

import android.annotation.SuppressLint
import android.graphics.drawable.Icon
import android.service.personalcontext.PersonalContextManager
import android.service.personalcontext.insight.DisplayInsight
import android.service.personalcontext.insight.interaction.InsightEvent
import android.util.Log
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import com.android.personalcontext.ace.visualizer.R
import com.android.personalcontext.ace.visualizer.templates.LocalInsightEventReporter
import com.android.personalcontext.ace.visualizer.templates.LocalInsightSurfaceClientInfo
import com.android.personalcontext.ace.visualizer.templates.LocalPublishedContextInsight
import com.android.personalcontext.ace.visualizer.templates.LocalRenderToken
import com.android.personalcontext.ace.visualizer.templates.call.CallWidgetConstants.DEFAULT_MAX_GENERAL_CARDS_TO_DISPLAY
import com.android.personalcontext.ace.visualizer.templates.call.CallWidgetConstants.IconSizeMedium
import com.android.personalcontext.ace.visualizer.templates.utils.IconOrImage
import com.android.personalcontext.ace.visualizer.templates.utils.TintableIcon
import com.android.personalcontext.ace.visualizer.templates.utils.asTintableIcon

private const val TAG = "CallWidgetContainer"

/** The container for the Magic Cue Call widget. */
@SuppressLint("FlaggedApi", "NewApi")
@Composable
internal fun CallWidgetContainer(widget: CallVisualizerWidget) {
    val info = LocalInsightSurfaceClientInfo.current
    var isDisplayingMoreResults by remember { mutableStateOf(widget.ctaDisplayMoreResults == null) }

    val detailedCards = widget.detailedCards
    val generalCards = widget.generalCards

    val numGeneralCardsPerSource =
        getNumGeneralCardsPerSource(detailedCards, isDisplayingMoreResults)

    LazyColumn {
        // Custom spacing must be used instead of Arrangement.spacedBy because GeneralCards need to
        // have
        // less spacing between each card

        itemsIndexed(detailedCards, key = { _, card -> card.listUuid }) { index, detailedCard ->
            val isFirstCard = index == 0
            if (!isFirstCard) {
                Spacer(modifier = Modifier.height(8.dp))
            }
            CallDetailedCardContainer(card = detailedCard)
        }

        if (
            isDisplayingMoreResults &&
                detailedCards.isNotEmpty() &&
                generalCards.any { it.isNotEmpty() }
        ) {
            // Add spacing between Detailed Cards and General Cards. This can only happen if both
            // lists
            // have cards and user has clicked on "Show more results" button.
            item { Spacer(modifier = Modifier.height(8.dp)) }
        }

        CallGeneralCardsContainer(
            cards = generalCards,
            numGeneralCardsPerSource = numGeneralCardsPerSource,
        )

        widget.aiDisclaimer?.let { aiDisclaimer ->
            item {
                Spacer(modifier = Modifier.height(8.dp))
                WidgetAiDisclaimer(aiDisclaimer)
            }
        }

        if (widget.ctaDisplayMoreResults != null && !isDisplayingMoreResults) {
            item {
                Spacer(modifier = Modifier.height(8.dp))
                WidgetShowAllResultsButton(
                    widget.ctaDisplayMoreResults,
                    onClick = {
                        Log.i(TAG, "[CallEmbedded] WidgetShowAllResultsButton clicked")
                        isDisplayingMoreResults = true
                        info.onReceiveInsight(widget.ctaDisplayMoreResults.originalInsight)
                    },
                )
            }
        }
    }
}

@Composable
private fun WidgetAiDisclaimer(aiDisclaimer: DisplayInsight) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            modifier = Modifier.size(16.dp),
            painter = painterResource(R.drawable.gs_call_info_vd_theme_24),
            tint = MaterialTheme.colorScheme.onSurface,
            contentDescription = null,
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = aiDisclaimer.details.title.toString(),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun WidgetShowAllResultsButton(
    ctaDisplayMoreResults: CtaDisplayMoreResults,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    val insightEventReporter = LocalInsightEventReporter.current
    val publishedInsight = LocalPublishedContextInsight.current
    val renderToken = LocalRenderToken.current

    val personalContextManager = remember {
        context.getSystemService(PersonalContextManager::class.java)
    }

    fun reportEvent(event: Int) {
        with(insightEventReporter) {
            personalContextManager?.reportChildInsightEvent(
                publishedInsight,
                ctaDisplayMoreResults.originalInsight,
                event,
                renderToken,
            )
        }
    }

    LaunchedEffect(Unit) { reportEvent(InsightEvent.EVENT_SHOW) }

    Button(
        modifier =
            Modifier.fillMaxWidth().thenIfNotNull(ctaDisplayMoreResults.contentDescription) {
                Modifier.clearAndSetSemantics { contentDescription = it }
            },
        onClick = {
            reportEvent(InsightEvent.EVENT_USER_TAP)
            onClick()
        },
        colors =
            ButtonDefaults.buttonColors(
                containerColor = Color.Transparent,
                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        contentPadding =
            PaddingValues(
                horizontal =
                    ButtonDefaults.ContentPadding.calculateLeftPadding(
                        LayoutDirection.Ltr
                    ), // Keep the horizontal defaults of ButtonDefaults
                vertical = 10.dp,
            ),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ctaDisplayMoreResults.icon?.let { icon -> ShowAllResultsIcon(icon) }
            Text(text = ctaDisplayMoreResults.title, style = MaterialTheme.typography.labelLarge)
        }
    }
}

/** Icon for the "Show all results" button. */
@Composable
private fun ShowAllResultsIcon(icon: Icon) {
    val context = LocalContext.current
    val tintableIcon: TintableIcon? =
        remember(icon) { icon.loadDrawable(context)?.toBitmap()?.asTintableIcon(true) }

    if (tintableIcon != null) {
        IconOrImage(modifier = Modifier.size(IconSizeMedium), icon = tintableIcon)
    }
}

/** Returns the number of general cards to display per source. */
private fun getNumGeneralCardsPerSource(
    detailedCards: List<CallVisualizerDetailedCard>,
    isDisplayingMoreResults: Boolean,
): Int {
    return if (isDisplayingMoreResults) {
        // Always display all general cards if user has clicked the "Show more results" button
        Int.MAX_VALUE
    } else if (detailedCards.isEmpty()) {
        // If there are no detailed cards, initially display the default number of general cards per
        // source
        DEFAULT_MAX_GENERAL_CARDS_TO_DISPLAY
    } else {
        // If there are detailed cards (and implied the user has not clicked the "Show more results"
        // button), do not display any general cards by default
        0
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

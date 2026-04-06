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
import android.service.personalcontext.insight.ActionableInsight
import android.service.personalcontext.insight.ContextInsight
import android.service.personalcontext.insight.DisplayInsight
import android.service.personalcontext.insight.InsightActionDetails
import android.service.personalcontext.insight.InsightCollection
import android.util.Log
import com.android.personalcontext.ace.visualizer.compat.CardInsightCompat
import com.android.personalcontext.ace.visualizer.compat.ClientActionInsightCompat
import com.android.personalcontext.ace.visualizer.compat.InsightGridCompat
import java.util.UUID

internal object CallInsightConverter {
    private val TAG = "CallInsightConverter"

    /**
     * Converts a top-level [ContextInsight] to a [CallVisualizerWidget].
     *
     * The top-level [ContextInsight] is expected to be a [CardInsight]. The top-level [CardInsight]
     * is expected to have the following properties:
     * 1. [Required] A body [InsightCollection] representing the dynamic data from OSI
     * 2. [Optional] A footer [DisplayInsight], representing the AI disclaimer
     * 3. [Optional] An actions [InsightCollection] containing a [DisplayInsight], representing the
     *    "Show more" button
     */
    fun ContextInsight.toCallVisualizerWidget(
        // TODO: b/492033816 - Use dagger injection instead of prop drilling
        cardInsightCompat: CardInsightCompat,
        insightGridCompat: InsightGridCompat,
        clientActionInsightCompat: ClientActionInsightCompat,
    ): CallVisualizerWidget =
        with(cardInsightCompat) {
            Log.i(
                TAG,
                "[CallEmbedded] #toCallVisualizerWidget getting top level widget CardInsight",
            )
            val mainInsight = this@toCallVisualizerWidget
            if (!mainInsight.isCardInsight()) {
                error(
                    "[CallEmbedded] #toCallVisualizerWidget Expected mainInsight to be a CardInsight, actual: ${mainInsight.javaClass.simpleName}."
                )
            }

            val dynamicDataInsightCollection =
                (mainInsight.body as? InsightCollection)
                    ?: error(
                        "[CallEmbedded] #toCallVisualizerWidget Expected mainInsight.body to be an InsightCollection, actual: ${mainInsight.body.javaClass.simpleName}."
                    )
            val dynamicDataInsights: List<ContextInsight> = dynamicDataInsightCollection.insights

            val detailedCards: List<CallVisualizerDetailedCard> =
                dynamicDataInsights.mapNotNull {
                    it.toSingleDetailedCard(cardInsightCompat, insightGridCompat)
                }

            val generalCards: List<List<CallVisualizerGeneralCard>> =
                dynamicDataInsights.mapNotNull { it.toCallVisualizerGeneralCards() }

            val aiDisclaimer: DisplayInsight? = mainInsight.footer?.toAiDisclaimer()
            val ctaDisplayMoreResults: CtaDisplayMoreResults? =
                mainInsight.actions?.toCtaDisplayMoreResults(clientActionInsightCompat)

            if (detailedCards.isEmpty() && generalCards.sumOf { it.size } == 0) {
                error(
                    "[CallEmbedded] #toCallVisualizerWidget No actual cards were included in the InsightCollection."
                )
            }

            Log.i(
                TAG,
                "[CallEmbedded] #toCallVisualizerWidget Returning CallVisualizerWidget with ${detailedCards.size} detailed cards, ${generalCards.sumOf { it.size }} general cards",
            )

            return CallVisualizerWidget(
                detailedCards = detailedCards,
                generalCards = generalCards,
                aiDisclaimer = aiDisclaimer,
                ctaDisplayMoreResults = ctaDisplayMoreResults,
            )
        }

    /** Converts an [InsightCollection] to a list of [CallVisualizerDetailedCard]. */
    private fun InsightCollection.toDetailedCards(
        cardInsightCompat: CardInsightCompat,
        insightGridCompat: InsightGridCompat,
    ): List<CallVisualizerDetailedCard> {
        return this.insights.mapNotNull { detailedCardInsight: ContextInsight ->
            detailedCardInsight.toSingleDetailedCard(cardInsightCompat, insightGridCompat)
        }
    }

    /**
     * Converts an [InsightCollection] to a single [CallVisualizerDetailedCard].
     *
     * The [InsightCollection] is expected to have 3 insights in the following order:
     * 1. A header [DisplayInsight], representing the title of the detailed card
     * 2. A rows [InsightCollection], representing a single row of "details"
     * 3. An action [ActionableInsight] for deeplinks
     * 4. A feedback [DisplayInsight] for providing feedback
     *
     * If any of the insights are not in the expected order, or are not the expected type, null will
     * be returned.
     */
    private fun ContextInsight.toSingleDetailedCard(
        cardInsightCompat: CardInsightCompat,
        insightGridCompat: InsightGridCompat,
    ): CallVisualizerDetailedCard? {
        with(cardInsightCompat) {
            with(insightGridCompat) {
                val detailedCardInsight = this@toSingleDetailedCard
                if (!detailedCardInsight.isCardInsight()) {
                    Log.e(
                        TAG,
                        "[CallEmbedded] #toSingleDetailedCard detailedCardInsight is not a CardInsight",
                    )
                    return null
                }
                if (!detailedCardInsight.body.isInsightGrid()) {
                    Log.e(
                        TAG,
                        "[CallEmbedded] #toSingleDetailedCard detailedCardInsight.body is not an InsightGrid",
                    )
                    return null
                }

                val header = (detailedCardInsight.header as? DisplayInsight) ?: return null
                val items = detailedCardInsight.body.items
                val feedback = (detailedCardInsight.footer as? DisplayInsight)
                val deeplink = (detailedCardInsight.actions as? ActionableInsight)

                return CallVisualizerDetailedCard(
                    title = header,
                    items = items,
                    feedback = feedback,
                    deeplink = deeplink,
                    originalInsight = detailedCardInsight,
                    listUuid = UUID.randomUUID().toString(),
                )
            }
        }
    }

    /**
     * Converts a [ContextInsight] to a list of [CallVisualizerGeneralCard]
     *
     * @return null if the [ContextInsight] is not a valid list of general cards. Returned list will
     *   never be empty.
     */
    private fun ContextInsight.toCallVisualizerGeneralCards(): List<CallVisualizerGeneralCard>? {
        val insightCollection = (this as? InsightCollection) ?: return null

        // Check if it's an InsightCollection of ActionableInsights or DisplayInsights. If not,
        // return
        // null
        if (!insightCollection.isActionableOrDisplayInsightCollection()) {
            return null
        }

        // At this point, InsightCollection is confirmed to be a list of ActionableInsights or
        // DisplayInsights. Map them to [CallVisualizerGeneralCard]

        val generalCards =
            insightCollection.insights.mapNotNull { generalCardInsight: ContextInsight ->
                (generalCardInsight as? ActionableInsight)?.toCallVisualizerGeneralCard()
                    ?: (generalCardInsight as? DisplayInsight)?.toCallVisualizerGeneralCard()
            }

        if (generalCards.isEmpty()) {
            return null
        }

        return generalCards
    }

    /**
     * Returns true if the [InsightCollection] is an InsightCollection of ActionableInsights or
     * DisplayInsights.
     */
    private fun InsightCollection.isActionableOrDisplayInsightCollection(): Boolean =
        this.insights.all { it is ActionableInsight || it is DisplayInsight }

    /** Converts an [ActionableInsight] to a [CallVisualizerGeneralCard]. */
    private fun ActionableInsight.toCallVisualizerGeneralCard(): CallVisualizerGeneralCard {
        val displayDetails = this.displayDetails
        val actionDetails = this.actionDetails

        return CallVisualizerGeneralCard(
            title = displayDetails.title?.toString() ?: "",
            date = displayDetails.subtitle?.toString() ?: "",
            detailedText = displayDetails.contentDescription?.toString() ?: "",
            detailedTextIcon = displayDetails.icon,
            dataSource = actionDetails.toRemoteAction(),
            cardExpandButtonAccessibilityContentDescription = "",
            listUuid = UUID.randomUUID().toString(),
            originalInsight = this,
        )
    }

    /**
     * Converts a [DisplayInsight] to a [CallVisualizerGeneralCard]. Only used if the
     * [ActionableInsight] is not available (ie. a deeplink is missing).
     */
    private fun DisplayInsight.toCallVisualizerGeneralCard(): CallVisualizerGeneralCard {
        val displayDetails = this.details

        return CallVisualizerGeneralCard(
            title = displayDetails.title?.toString() ?: "",
            date = displayDetails.subtitle?.toString() ?: "",
            detailedText = displayDetails.contentDescription?.toString() ?: "",
            detailedTextIcon = displayDetails.icon,
            dataSource = null,
            cardExpandButtonAccessibilityContentDescription = "",
            listUuid = UUID.randomUUID().toString(),
            originalInsight = this,
        )
    }

    /** Converts [InsightActionDetails] to [CallVisualizerResponseSource]. */
    private fun InsightActionDetails.toRemoteAction(): RemoteAction? =
        if (this.remoteAction?.actionIntent == null) {
            null
        } else {
            this.remoteAction
        }

    /**
     * The [InsightCollection] is expected to have a single [DisplayInsight] representing the "Show
     * more" button
     */
    private fun ContextInsight.toCtaDisplayMoreResults(
        clientActionInsightCompat: ClientActionInsightCompat
    ): CtaDisplayMoreResults? =
        with(clientActionInsightCompat) {
            val insight = this@toCtaDisplayMoreResults
            if (!insight.isClientActionInsight()) {
                Log.i(
                    TAG,
                    "[CallEmbedded] #toCtaDisplayMoreResults insight is not a ClientActionInsight",
                )
                return null
            }

            val insightDisplayDetails = insight.insightDisplayDetails
            if (insightDisplayDetails == null) {
                Log.i(TAG, "[CallEmbedded] #toCtaDisplayMoreResults insightDisplayDetails is null")
                return null
            }

            // Required fields and disqualify if not present
            val title = insightDisplayDetails.title?.toString()

            if (title.isNullOrBlank()) {
                Log.i(TAG, "[CallEmbedded] #toCtaDisplayMoreResults title is null or blank")
                return null
            }

            // Optional fields
            val contentDescription = insightDisplayDetails.contentDescription?.toString()
            val icon = insightDisplayDetails.icon

            return CtaDisplayMoreResults(
                title = title,
                contentDescription = contentDescription,
                icon = icon,
                originalInsight = insight,
            )
        }

    /** Converts a [ContextInsight] to an AI disclaimer string. */
    private fun ContextInsight.toAiDisclaimer(): DisplayInsight? {
        val insight = (this as? DisplayInsight) ?: return null

        if (insight.details.title?.toString().isNullOrEmpty()) {
            return null
        }

        return insight
    }
}

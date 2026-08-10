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

package com.android.personalcontext.ace.client.clientlib

import android.content.Context
import android.os.OutcomeReceiver
import android.service.personalcontext.PersonalContextManager
import android.service.personalcontext.embedded.ClientUpdateException
import android.service.personalcontext.embedded.InsightSurfaceClient
import android.service.personalcontext.embedded.InsightSurfaceClientUpdate
import android.service.personalcontext.embedded.InsightSurfaceSession
import android.service.personalcontext.embedded.InsightSurfaceSessionException
import android.service.personalcontext.hint.ContextHint
import android.service.personalcontext.insight.ContextInsight
import android.util.Log
import android.view.SurfaceControlViewHost.SurfacePackage
import com.android.personalcontext.ace.client.prototype.PrototypeHintUtils.isPrototypeHint
import com.android.personalcontext.ace.client.prototype.PrototypeHintUtils.toContextHint
import com.android.personalcontext.ace.client.prototype.PrototypeHintUtils.toPrototypeHint
import com.android.personalcontext.ace.client.prototype.session.EmbeddedSessionHint
import com.android.personalcontext.ace.common.MetaTags.ACE_EMBEDDED_TAG
import com.android.personalcontext.ace.common.PrettyPrintUtils.toPrettyPrint
import com.android.personalcontext.ace.common.builders.hintInvalidationHint
import java.util.UUID
import java.util.concurrent.TimeoutException
import kotlin.coroutines.resume
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

internal class AceEmbeddedSessionImpl(
    val backgroundScope: CoroutineScope?,
    val timeout: Duration,
    val invalidatePreviousHintOnUpdate: Boolean,
    val embeddedSessionUuid: UUID,
) : AceEmbeddedSession {

    private lateinit var _context: Context
    private lateinit var _client: InsightSurfaceClient
    private lateinit var _session: InsightSurfaceSession

    private var cachedInputs: AceEmbeddedInputs? = null
    private var updateComplete: CompletableDeferred<Unit>? = null

    suspend fun withConnection(
        context: Context,
        inputs: AceEmbeddedInputs,
        onSizeChange: (AceEmbeddedUiSize) -> Unit,
        onInsight: (ContextInsight) -> Unit,
        block: suspend AceEmbeddedSessionScope.(SurfacePackage) -> Nothing,
    ): Nothing = coroutineScope {
        Log.i(TAG, "Client-lib connect($inputs) [$ACE_EMBEDDED_TAG]")

        _context = context
        checkIsPersonalContextEnabled()

        cachedInputs = inputs

        val surfacePackageReady = CompletableDeferred<SurfacePackage>()

        _client =
            InsightSurfaceClient.Builder(context)
                .setMeasureSpecs(inputs.width.value, inputs.height.value)
                .setBackgroundColor(inputs.backgroundColor)
                .setNestedScrollAxes(inputs.nestedScrollAxes)
                .setNestedScrollAxisLocked(inputs.nestedScrollAxisLocked)
                .setShouldBlur(inputs.shouldBlur)
                .setThemeResourceId(inputs.themeResourceId)
                .addReceiver { insight ->
                    onInsight(insight)
                    true
                }
                .build()

        try {
            Log.i(TAG, "Client-lib client.register() [$ACE_EMBEDDED_TAG]")
            _client.register(
                null,
                object : InsightSurfaceClient.ClientCallback {

                    override fun onSessionCreated(session: InsightSurfaceSession) {
                        Log.d(TAG, "Client-lib register → onSessionCreated [$ACE_EMBEDDED_TAG]")

                        this@AceEmbeddedSessionImpl._session = session

                        val surfacePackage = session.surfacePackage
                        if (surfacePackage != null) {
                            surfacePackageReady.complete(surfacePackage)
                        } else {
                            surfacePackageReady.completeExceptionally(
                                IllegalStateException("Session created with null SurfacePackage.")
                            )
                        }
                    }

                    override fun onSessionUpdated(session: InsightSurfaceSession) {
                        Log.d(TAG, "Client-lib register → onSessionUpdated [$ACE_EMBEDDED_TAG]")
                        updateComplete?.complete(Unit)
                    }

                    override fun onSessionDestroyed(session: InsightSurfaceSession) {
                        Log.d(
                            TAG,
                            "Client-lib register → onSessionDestroyed: $session [$ACE_EMBEDDED_TAG]",
                        )
                    }

                    override fun onError(exception: InsightSurfaceSessionException) {
                        Log.d(TAG, "Client-lib register → onError: $exception [$ACE_EMBEDDED_TAG]")

                        if (!surfacePackageReady.isCompleted) {
                            cancel("onError", SessionNotAvailableException(exception))
                        } else {
                            cancel("onError", SessionErrorException(exception))
                        }
                    }

                    override fun onSizeChanged(width: Int, height: Int) {
                        Log.d(
                            TAG,
                            "Client-lib register → onSizeChanged(width: $width, height: $height) [$ACE_EMBEDDED_TAG]",
                        )

                        onSizeChange(AceEmbeddedUiSize(width, height))
                    }
                },
            )

            // TODO: b/485778056 - Workaround for the ACE bug when you call client.publishHints()
            // too
            //   quickly after client.register().
            delay(20.milliseconds)
            val hints = inputs.decoratedHints
            val hintTypes = hints.toPrettyPrint { it.toPrototypeHint()?.id?.typeName }
            Log.i(TAG, "Client-lib client.publishHints($hintTypes) [$ACE_EMBEDDED_TAG]")
            _client.publishHints(hints)

            Log.d(TAG, "Client-lib surfacePackageReady.await() [$ACE_EMBEDDED_TAG]")
            val surfacePackage =
                withTimeoutOrNull(timeout) { surfacePackageReady.await() }
                    ?: throw TimeoutException("Timed out waiting for SurfacePackage.")

            Log.d(TAG, "Client-lib received surfacePackage: $surfacePackage [$ACE_EMBEDDED_TAG]")
            AceEmbeddedSessionScopeImpl(scope = this).block(surfacePackage)
        } finally {
            _client.unregisterGracefully(delay = 100.milliseconds)
        }
    }

    override suspend fun update(inputs: AceEmbeddedInputs) {
        Log.i(TAG, "Client-lib update($inputs) [$ACE_EMBEDDED_TAG]")

        checkIsPersonalContextEnabled()

        val previousInputs = cachedInputs

        if (inputs == previousInputs) {
            Log.i(TAG, "Client-lib update skipped (no changes) [$ACE_EMBEDDED_TAG]")
            return
        }

        cachedInputs = inputs
        updateComplete = CompletableDeferred()

        val hintsChanged = inputs.hints != previousInputs?.hints
        val paramsChanged =
            previousInputs == null || inputs.copy(hints = previousInputs.hints) != previousInputs

        val result =
            withTimeoutOrNull(timeout) {
                coroutineScope {
                    if (hintsChanged) {
                        launch { updateHints(inputs, previousInputs) }
                    }

                    if (paramsChanged) {
                        launch { updateParams(inputs, previousInputs) }
                    }
                }
            }

        if (result != null) {
            Log.i(TAG, "Client-lib update() completed successfully [$ACE_EMBEDDED_TAG]")
        } else {
            Log.w(TAG, "Client-lib update() timed out [$ACE_EMBEDDED_TAG]")
        }

        updateComplete = null
    }

    private suspend fun updateHints(inputs: AceEmbeddedInputs, previousInputs: AceEmbeddedInputs?) {
        Log.i(TAG, "Client-lib updateHints() [$ACE_EMBEDDED_TAG]")

        val invalidationHints =
            if (invalidatePreviousHintOnUpdate && previousInputs != null) {
                previousInputs.hints.map { hintInvalidationHint(invalidatedHint = it) }
            } else {
                emptyList()
            }

        val invalidationLogSuffix =
            if (invalidationHints.isNotEmpty()) {
                " + ${invalidationHints.size} x HintInvalidationHint"
            } else {
                ""
            }

        val hints = inputs.decoratedHints + invalidationHints
        val hintTypes = hints.toPrettyPrint { it.toPrototypeHint()?.id?.typeName }
        Log.i(TAG, "Client-lib client.publishHints($hintTypes) [$ACE_EMBEDDED_TAG]")
        _client.publishHints(hints)

        Log.d(TAG, "Client-lib updateComplete.await() [$ACE_EMBEDDED_TAG]")
        updateComplete?.await()
    }

    private suspend fun updateParams(
        inputs: AceEmbeddedInputs,
        previousInputs: AceEmbeddedInputs?,
    ) {
        Log.i(TAG, "Client-lib updateParams() [$ACE_EMBEDDED_TAG]")

        @Suppress("CheckReturnValue")
        val update =
            InsightSurfaceClientUpdate.Builder()
                .apply {
                    if (inputs.backgroundColor != previousInputs?.backgroundColor) {
                        setBackgroundColor(inputs.backgroundColor)
                    }
                    if (inputs.width != previousInputs?.width) {
                        setMeasureSpecWidth(inputs.width.value)
                    }
                    if (inputs.height != previousInputs?.height) {
                        setMeasureSpecHeight(inputs.height.value)
                    }
                    if (inputs.nestedScrollAxes != previousInputs?.nestedScrollAxes) {
                        setNestedScrollAxes(inputs.nestedScrollAxes)
                    }
                    if (inputs.nestedScrollAxisLocked != previousInputs?.nestedScrollAxisLocked) {
                        setNestedScrollAxisLocked(inputs.nestedScrollAxisLocked)
                    }
                    if (inputs.shouldBlur != previousInputs?.shouldBlur) {
                        setShouldBlur(inputs.shouldBlur)
                    }
                    if (inputs.themeResourceId != previousInputs?.themeResourceId) {
                        setThemeResourceId(inputs.themeResourceId)
                    }
                    if (
                        inputs.configuration != previousInputs?.configuration &&
                            inputs.configuration != null
                    ) {
                        setConfiguration(inputs.configuration)
                    }
                }
                .build()

        suspendCancellableCoroutine { cont ->
            Log.i(TAG, "Client-lib session.update(): ${update.toLogString()} [$ACE_EMBEDDED_TAG]")
            _session.update(
                update,
                object : OutcomeReceiver<InsightSurfaceClientUpdate, ClientUpdateException> {
                    override fun onResult(update: InsightSurfaceClientUpdate?) {
                        Log.i(TAG, "Client-lib updateParams → onResult [$ACE_EMBEDDED_TAG]")
                        cont.resume(Unit)
                    }

                    override fun onError(error: ClientUpdateException) {
                        Log.w(TAG, "Client-lib updateParams → onError: $error [$ACE_EMBEDDED_TAG]")
                        cont.resume(Unit)
                    }
                },
            )
        }
    }

    private fun checkIsPersonalContextEnabled() {
        val personalContextManager = _context.getSystemService(PersonalContextManager::class.java)
        val packageName = _context.packageName

        check(personalContextManager.isEnabled) { "PersonalContextManager.isEnabled check failed" }
        check(personalContextManager.isPersonalContextModeEnabled(packageName)) {
            "PersonalContextManager.isPersonalContextModeEnabled($packageName) check failed"
        }
    }

    /**
     * [InsightSurfaceClient.unregister] immediately disconnects the session. If the [SurfaceView]
     * happens to be in z-below mode, this will render a black box without giving the UI a chance to
     * react to the session disconnection.
     *
     * This extension function allows us to delay the unregister() call, allowing the UI to detach
     * the SurfaceView from the view hierarchy and preventing the black box from being shown.
     */
    private fun InsightSurfaceClient.unregisterGracefully(delay: Duration) {
        if (backgroundScope?.isActive == true) {
            backgroundScope.launch(NonCancellable) {
                delay(delay)

                Log.i(TAG, "Client-lib client.unregister() [$ACE_EMBEDDED_TAG]")
                unregister()
            }
        } else {
            unregister()
        }
    }

    private fun InsightSurfaceClientUpdate.toLogString(): String {
        val updates = buildList {
            fun addIfUpdated(key: String, label: String) {
                if (hasUpdate(key)) add(label)
            }

            addIfUpdated(
                InsightSurfaceClientUpdate.KEY_MEASURE_SPEC_WIDTH,
                "measureSpecWidth=$measureSpecWidth",
            )
            addIfUpdated(
                InsightSurfaceClientUpdate.KEY_MEASURE_SPEC_HEIGHT,
                "measureSpecHeight=$measureSpecHeight",
            )
            addIfUpdated(
                InsightSurfaceClientUpdate.KEY_BACKGROUND_COLOR,
                "backgroundColor=${backgroundColor?.let { "#${Integer.toHexString(it.toArgb())}" }}",
            )
            addIfUpdated(
                InsightSurfaceClientUpdate.KEY_NESTED_SCROLL_AXES,
                "nestedScrollAxes=$nestedScrollAxes",
            )
            addIfUpdated(
                InsightSurfaceClientUpdate.KEY_NESTED_SCROLL_AXIS_LOCKED,
                "nestedScrollAxisLocked=$isNestedScrollAxisLocked",
            )
            addIfUpdated(InsightSurfaceClientUpdate.KEY_SHOULD_BLUR, "shouldBlur=${shouldBlur()}")
            addIfUpdated(
                InsightSurfaceClientUpdate.KEY_THEME_RESOURCE_NAME,
                "themeResourceId=$themeResourceId",
            )
            addIfUpdated(
                InsightSurfaceClientUpdate.KEY_CONFIGURATION,
                "configuration=$configuration",
            )
        }

        return updates.joinToString(separator = ", ", prefix = "{", postfix = "}").ifEmpty {
            "no changes"
        }
    }

    private val AceEmbeddedInputs.decoratedHints: Set<ContextHint>
        get() =
            hints.filterNot { it.isPrototypeHint<EmbeddedSessionHint>() }.toSet() +
                EmbeddedSessionHint(embeddedSessionUuid).toContextHint()

    companion object {
        private const val TAG = "AceEmbeddedSessionImpl"
    }

    private inner class AceEmbeddedSessionScopeImpl(scope: CoroutineScope) :
        AceEmbeddedSessionScope, AceEmbeddedSession by this, CoroutineScope by scope
}

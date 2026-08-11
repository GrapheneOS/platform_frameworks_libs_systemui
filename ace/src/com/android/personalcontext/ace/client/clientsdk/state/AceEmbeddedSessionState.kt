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

package com.android.personalcontext.ace.client.clientsdk.state

import android.content.Context
import android.service.personalcontext.insight.ContextInsight
import android.util.Log
import com.android.personalcontext.ace.client.clientlib.AceEmbeddedInputs
import com.android.personalcontext.ace.client.clientlib.AceEmbeddedProvider
import com.android.personalcontext.ace.client.clientlib.AceEmbeddedUiSize
import com.android.personalcontext.ace.client.clientlib.ClientSideCancelException
import com.android.personalcontext.ace.client.clientlib.ClientSideCloseException
import com.android.personalcontext.ace.client.clientlib.ServerSideCloseException
import com.android.personalcontext.ace.client.clientlib.SessionErrorException
import com.android.personalcontext.ace.client.clientlib.SessionNotAvailableException
import com.android.personalcontext.ace.client.clientsdk.state.AceEmbeddedUiVisibility.Error
import com.android.personalcontext.ace.client.clientsdk.state.AceEmbeddedUiVisibility.Hidden
import com.android.personalcontext.ace.client.clientsdk.state.AceEmbeddedUiVisibility.Pending
import com.android.personalcontext.ace.client.clientsdk.state.AceEmbeddedUiVisibility.Retryable
import com.android.personalcontext.ace.client.clientsdk.state.AceEmbeddedUiVisibility.Shown
import com.android.personalcontext.ace.client.clientsdk.state.AceEmbeddedUiVisibility.Suspended
import com.android.personalcontext.ace.client.prototype.PrototypeInsightUtils.isPrototypeInsight
import com.android.personalcontext.ace.client.prototype.serversideclose.ServerSideCloseInsight
import com.android.personalcontext.ace.common.MetaTags.ACE_EMBEDDED_TAG
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * The embedded ACE session state of a [AceEmbeddedSurfaceView], allows for observing and
 * controlling the embedded ACE session.
 */
interface AceEmbeddedSessionState {

    /** Ui state of the embedded ACE session. */
    val uiStateFlow: StateFlow<AceEmbeddedUiState>

    /** Insights emitted from the embedded ACE session. */
    val insightFlow: SharedFlow<ContextInsight>

    /**
     * This is typically called by [AceEmbeddedSurfaceView] when it first enters the composition.
     * Only call this manually if you want low-level control over the embedded ACE session.
     *
     * Calls [AceEmbeddedProvider.connect] to connect to a embedded ACE session. A SurfaceView does
     * not have to be attached to the window at this time.
     *
     * Observe the flows on this interface for embedded ACE events while the session is connected.
     *
     * The [AceEmbeddedUiVisibility] state will typically change to `Pending.PendingInputs`, then
     * `Pending.Connecting`, then `Shown.Available` and `Shown.Connected`, but can also sometimes
     * change to `Shown.ClientCancelled`, `Error.ServerCancelled` or `Retryable.ServerError` in
     * exceptional cases.
     *
     * @param initialInputs A lambda providing the initial inputs, only used if [update] has not
     *   been called yet to provide initial inputs.
     */
    fun connect(
        context: Context,
        initialInputs: () -> AceEmbeddedInputs = {
            error("Missing inputs from update(), and you did not provide initialInputs.")
        },
    )

    /**
     * This is typically called by [AceEmbeddedSurfaceView] when its parameters update. Only call
     * this manually if you want low-level control over the embedded ACE session.
     *
     * Updates a connected embedded ACE session with the given inputs.
     *
     * Generally, external callers should prefer to pass inputs into the [AceEmbeddedSurfaceView]
     * composable directly instead.
     */
    fun update(inputs: AceEmbeddedInputs)

    /**
     * This is typically called by [AceEmbeddedSurfaceView] when its SurfaceView leaves the
     * composition, eg: when it is scrolled off-screen and recycled. It can also be called manually
     * to disconnect the ACE embedded session while keeping [AceEmbeddedSurfaceView] in your
     * composition. Should be followed with [connect] when the SurfaceView returns to the
     * composition.
     *
     * When closing the session manually, it's often simpler to just remove the
     * [AceEmbeddedSurfaceView] from your composition rather than calling this method.
     *
     * The [AceEmbeddedUiVisibility] state will change to a new state depending on the [cause].
     */
    fun close(cause: CancellationException? = null)
}

class AceEmbeddedSessionStateImpl(
    private val coroutineScope: CoroutineScope,
    private val provider: AceEmbeddedProvider,
) : AceEmbeddedSessionState {

    private val inputsFlow =
        MutableSharedFlow<AceEmbeddedInputs>(
            replay = 1,
            extraBufferCapacity = 1,
            onBufferOverflow = BufferOverflow.DROP_OLDEST,
        )

    private val _uiStateFlow = MutableStateFlow(AceEmbeddedUiState())
    override val uiStateFlow: StateFlow<AceEmbeddedUiState> = _uiStateFlow.asStateFlow()

    private val _insightFlow =
        MutableSharedFlow<ContextInsight>(
            replay = 0,
            extraBufferCapacity = INSIGHTS_FLOW_CAPACITY,
            onBufferOverflow = BufferOverflow.DROP_OLDEST,
        )
    override val insightFlow: SharedFlow<ContextInsight> = _insightFlow.asSharedFlow()

    private var job: Job? = null

    override fun connect(context: Context, initialInputs: () -> AceEmbeddedInputs) {
        when (_uiStateFlow.value.visibility) {
            is Hidden -> {}
            is Pending -> return
            is Error -> {}
            is Shown -> return
            is Suspended -> {}
            is Retryable -> {}
        }

        if (job != null) {
            Log.v(TAG, "connect() ignored: job not null.")
            return
        }

        Log.i(TAG, "Client-sdk running connect() [$ACE_EMBEDDED_TAG]")
        updateUiState(visibility = Pending.PendingInputs)

        job =
            coroutineScope.launch(CoroutineName("prepareDelegatedUiSession()")) {
                try {
                    val inputs = inputsFlow.replayCache.firstOrNull() ?: initialInputs()

                    updateUiState(visibility = Pending.Connecting)

                    Log.d(TAG, "Client-sdk connecting: $inputs [$ACE_EMBEDDED_TAG]")
                    provider.connect(
                        context = context,
                        inputs = inputs,
                        embeddedSessionUuid = _uiStateFlow.value.embeddedSessionUuid,
                        onSizeChange = { updateUiState(size = it) },
                        onInsight = { insight ->
                            if (insight.isPrototypeInsight<ServerSideCloseInsight>()) {
                                handleServerSideClose()
                            } else {
                                val unused = _insightFlow.tryEmit(insight)
                            }
                        },
                    ) { surfacePackage ->
                        Log.d(TAG, "Client-sdk connect() is connected [$ACE_EMBEDDED_TAG]")
                        updateUiState(visibility = Shown.Connected(surfacePackage))

                        // We want to call update() on strictly new values of inputsFlow. We drop(1)
                        // to
                        // avoid using the same inputs already passed to connect(). But in
                        // that case that inputsFlow already has a new value, then we don't want to
                        // drop that
                        // value, so we end up with these flow operators.
                        inputsFlow
                            .onStart { emit(inputs) }
                            .distinctUntilChanged()
                            .drop(1)
                            .collectLatest { update ->
                                Log.d(TAG, "Client-sdk updating: $update [$ACE_EMBEDDED_TAG]")

                                updateUiState(visibility = Shown.Updating(surfacePackage))
                                update(inputs = update)

                                Log.d(TAG, "Client-sdk update() is complete [$ACE_EMBEDDED_TAG]")
                                updateUiState(visibility = Shown.Connected(surfacePackage))
                            }

                        awaitCancellation()
                    }
                } catch (e: Throwable) {
                    val cause = (e as? CancellationException)?.cause ?: e

                    Log.w(TAG, "Client-sdk connect() catch exception: $cause [$ACE_EMBEDDED_TAG]")

                    val newVisibility =
                        when (cause) {
                            is ServerSideCloseException -> Hidden.ServerClosed
                            is ClientSideCloseException -> Hidden.ClientClosed
                            is ClientSideCancelException -> Suspended.ClientCancelled
                            is SessionNotAvailableException -> Error.NotAvailable
                            is SessionErrorException -> Error.ServerError(cause.cause)
                            else -> Error.ClientError(cause)
                        }

                    updateUiState(visibility = newVisibility)

                    if (newVisibility is Error || newVisibility is Hidden) {
                        updateUiState(size = AceEmbeddedUiSize(0, 0))
                    }
                    if (newVisibility is Hidden || newVisibility is Error) {
                        _uiStateFlow.update { state ->
                            state.copy(embeddedSessionUuid = UUID.randomUUID())
                        }
                    }

                    if (e is CancellationException) {
                        throw e
                    }
                } finally {
                    job = null
                }
            }
    }

    override fun update(inputs: AceEmbeddedInputs) {
        Log.i(TAG, "Client-sdk running update() [$ACE_EMBEDDED_TAG]")

        val unused = inputsFlow.tryEmit(inputs)
    }

    override fun close(cause: CancellationException?) {
        Log.i(TAG, "Client-sdk running close() [$ACE_EMBEDDED_TAG]")
        job?.cancel(cause ?: ClientSideCloseException())
        job = null
    }

    private fun handleServerSideClose() {
        val currentVisibility = _uiStateFlow.value.visibility
        if (currentVisibility is Shown) {
            Log.i(
                TAG,
                "Client-sdk received ServerSideCloseInsight, transitioning to Shown.ServerClosing [$ACE_EMBEDDED_TAG]",
            )
            updateUiState(visibility = Shown.ServerClosing(currentVisibility.surfacePackage))
        } else {
            Log.i(
                TAG,
                "Client-sdk received ServerSideCloseInsight when not Shown, closing [$ACE_EMBEDDED_TAG]",
            )
            close(ServerSideCloseException())
        }
    }

    private fun updateUiState(size: AceEmbeddedUiSize) {
        Log.v(TAG, "Client-sdk updateUiState(size = $size) [$ACE_EMBEDDED_TAG]")

        _uiStateFlow.update { state -> state.copy(size = size) }
    }

    private fun updateUiState(visibility: AceEmbeddedUiVisibility) {
        Log.v(TAG, "Client-sdk updateUiState(visibility = $visibility) [$ACE_EMBEDDED_TAG]")

        _uiStateFlow.update { state -> state.copy(visibility = visibility) }
    }

    companion object {
        private const val TAG = "AceEmbeddedSessionState"
        private const val INSIGHTS_FLOW_CAPACITY = 100
    }
}

/**
 * Ui state for the embedded ACE session.
 *
 * @property visibility The visibility state of the embedded ACE session. Observe this to adjust
 *   your native UI to match the state of the [AceEmbeddedSurfaceView].
 * @property size The current remote size of the embedded ACE UI, or `null` if not yet determined.
 * @property embeddedSessionUuid The unique embedded session identifier, stable across
 *   [Suspended.ClientCancelled].
 */
data class AceEmbeddedUiState(
    val visibility: AceEmbeddedUiVisibility = Hidden.Uninitialized,
    val size: AceEmbeddedUiSize? = null,
    val embeddedSessionUuid: UUID = UUID.randomUUID(),
)

/*
 * Copyright (C) 2023 The Android Open Source Project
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

package com.android.app.tracing

import android.annotation.SuppressLint
import android.os.Trace
import com.android.app.tracing.TraceUtils.traceAsync
import com.android.app.tracing.TrackGroupUtils.trackGroup
import java.util.concurrent.ThreadLocalRandom
import kotlin.contracts.ExperimentalContracts
import kotlin.contracts.InvocationKind
import kotlin.contracts.contract

/**
 * Run a block within a [Trace] section. Calls [Trace.beginSection] before and [Trace.endSection]
 * after the passed block.
 */
@OptIn(ExperimentalContracts::class)
public inline fun <T> traceSection(name: String, block: () -> T): T {
    contract { callsInPlace(block, InvocationKind.EXACTLY_ONCE) }
    return traceSection(Trace.TRACE_TAG_APP, { name }, block)
}

/**
 * Run a block within a [Trace] section. Calls [Trace.beginSection] before and [Trace.endSection]
 * after the passed block.
 */
@OptIn(ExperimentalContracts::class)
public inline fun <T> traceSection(traceTag: Long, name: String, block: () -> T): T {
    contract { callsInPlace(block, InvocationKind.EXACTLY_ONCE) }
    return traceSection(traceTag, { name }, block)
}

/**
 * Same as [traceSection], but the section name is provided as a lambda to help avoiding creating
 * expensive strings when not needed.
 */
@OptIn(ExperimentalContracts::class)
public inline fun <T> traceSection(crossinline name: () -> String, block: () -> T): T {
    contract {
        callsInPlace(name, InvocationKind.AT_MOST_ONCE)
        callsInPlace(block, InvocationKind.EXACTLY_ONCE)
    }
    return traceSection(Trace.TRACE_TAG_APP, name, block)
}

/**
 * Same as [traceSection], but the section name is provided as a lambda to help avoiding creating
 * expensive strings when not needed.
 */
@OptIn(ExperimentalContracts::class)
public inline fun <T> traceSection(
    traceTag: Long,
    crossinline name: () -> String,
    block: () -> T,
): T {
    contract {
        callsInPlace(name, InvocationKind.AT_MOST_ONCE)
        callsInPlace(block, InvocationKind.EXACTLY_ONCE)
    }
    val sliceName = if (Trace.isTagEnabled(traceTag)) name() else null
    val tracingEnabled = sliceName != null
    @SuppressLint("UnclosedTrace") if (tracingEnabled) Trace.traceBegin(traceTag, sliceName)
    return try {
        // Note that as this is inline, the block section would be duplicated if it is called
        // several times. For this reason, we're using the try/finally even if tracing is disabled.
        block()
    } finally {
        if (tracingEnabled) Trace.traceEnd(traceTag)
    }
}

/**
 * Like [com.android.app.tracing.traceSection], but uses `crossinline` so we don't accidentally
 * introduce non-local returns. This is less convenient to use, but it ensures we will not
 * accidentally pass a suspending function to this method.
 */
@OptIn(ExperimentalContracts::class)
internal inline fun <T> traceBlocking(sectionName: String, crossinline block: () -> T): T {
    contract { callsInPlace(block, InvocationKind.EXACTLY_ONCE) }
    Trace.traceBegin(Trace.TRACE_TAG_APP, sectionName)
    return try {
        block()
    } finally {
        Trace.traceEnd(Trace.TRACE_TAG_APP)
    }
}

@OptIn(ExperimentalContracts::class)
public object TraceUtils {
    public const val TAG: String = "TraceUtils"
    public const val DEFAULT_TRACK_NAME: String = "AsyncTraces"

    @JvmStatic
    public inline fun <T> trace(crossinline name: () -> String, block: () -> T): T {
        contract {
            callsInPlace(name, InvocationKind.AT_MOST_ONCE)
            callsInPlace(block, InvocationKind.EXACTLY_ONCE)
        }
        return traceSection(name) { block() }
    }

    @JvmStatic
    public inline fun <T> trace(name: String, crossinline block: () -> T): T {
        contract { callsInPlace(block, InvocationKind.EXACTLY_ONCE) }
        return traceSection(name) { block() }
    }

    @JvmStatic
    public inline fun traceRunnable(name: String, crossinline block: () -> Unit): Runnable {
        return Runnable { traceSection(name) { block() } }
    }

    @JvmStatic
    public inline fun traceRunnable(
        crossinline name: () -> String,
        crossinline block: () -> Unit,
    ): Runnable {
        return Runnable { traceSection(name) { block() } }
    }

    /**
     * Creates an async slice in a track called "AsyncTraces".
     *
     * This can be used to trace coroutine code. Note that all usages of this method will appear
     * under a single track.
     */
    @JvmStatic
    public inline fun <T> traceAsync(method: String, block: () -> T): T {
        contract { callsInPlace(block, InvocationKind.EXACTLY_ONCE) }
        return traceAsync(DEFAULT_TRACK_NAME, method, block)
    }

    /** Creates an async slice in the default track. */
    @JvmStatic
    public inline fun <T> traceAsync(crossinline name: () -> String, block: () -> T): T {
        contract {
            callsInPlace(name, InvocationKind.AT_MOST_ONCE)
            callsInPlace(block, InvocationKind.EXACTLY_ONCE)
        }
        return traceAsync(DEFAULT_TRACK_NAME, name, block)
    }

    /**
     * Creates an async slice in the default track.
     *
     * The [name] is computed only if tracing is enabled. See [traceAsync].
     */
    @JvmStatic
    public inline fun <T> traceAsync(
        trackName: String,
        crossinline name: () -> String,
        block: () -> T,
    ): T {
        contract {
            callsInPlace(name, InvocationKind.AT_MOST_ONCE)
            callsInPlace(block, InvocationKind.EXACTLY_ONCE)
        }
        return traceAsync(Trace.TRACE_TAG_APP, trackName, name, block)
    }

    /**
     * Creates an async slice in a track with [trackName] while [block] runs.
     *
     * This can be used to trace coroutine code. [sliceName] will be the name of the slice,
     * [trackName] of the track. The track is one of the rows visible in a perfetto trace inside the
     * app process.
     */
    @JvmStatic
    public inline fun <T> traceAsync(trackName: String, sliceName: String, block: () -> T): T {
        contract { callsInPlace(block, InvocationKind.EXACTLY_ONCE) }
        return traceAsync(Trace.TRACE_TAG_APP, trackName, sliceName, block)
    }

    public const val INVALID_COOKIE: Int = -1

    /** Creates an async slice in a track with [trackName] while [block] runs. */
    @JvmStatic
    public inline fun <T> traceAsync(
        traceTag: Long,
        trackName: String,
        crossinline sliceName: () -> String,
        block: () -> T,
    ): T {
        contract {
            callsInPlace(sliceName, InvocationKind.AT_MOST_ONCE)
            callsInPlace(block, InvocationKind.EXACTLY_ONCE)
        }
        val cookie =
            if (Trace.isEnabled()) ThreadLocalRandom.current().nextInt(1, Int.MAX_VALUE)
            else INVALID_COOKIE
        if (cookie != INVALID_COOKIE) {
            Trace.asyncTraceForTrackBegin(traceTag, trackName, sliceName(), cookie)
        }
        try {
            return block()
        } finally {
            if (cookie != INVALID_COOKIE) {
                Trace.asyncTraceForTrackEnd(traceTag, trackName, cookie)
            }
        }
    }

    /** Creates an async slice in a track with [trackName] while [block] runs. */
    @JvmStatic
    public inline fun <T> traceAsync(
        traceTag: Long,
        trackName: String,
        sliceName: String,
        block: () -> T,
    ): T {
        contract { callsInPlace(block, InvocationKind.EXACTLY_ONCE) }
        return traceAsync(traceTag, trackName, { sliceName }, block)
    }

    /** Starts an async slice, and returns a runnable that stops the slice. */
    @JvmStatic
    public fun traceAsyncClosable(
        traceTag: Long = Trace.TRACE_TAG_APP,
        trackName: String,
        sliceName: String,
    ): () -> Unit {
        val cookie = ThreadLocalRandom.current().nextInt()
        Trace.asyncTraceForTrackBegin(traceTag, trackName, sliceName, cookie)
        return { Trace.asyncTraceForTrackEnd(traceTag, trackName, cookie) }
    }

    /** Starts an async slice, and returns a runnable that stops the slice. */
    @JvmStatic
    @JvmOverloads
    public fun traceAsyncClosable(
        traceTag: Long = Trace.TRACE_TAG_APP,
        trackGroupName: String,
        trackName: String,
        sliceName: String,
    ): () -> Unit {
        val groupedTrackName = trackGroup(trackGroupName, trackName)
        val cookie = ThreadLocalRandom.current().nextInt()
        Trace.asyncTraceForTrackBegin(traceTag, groupedTrackName, sliceName, cookie)
        return { Trace.asyncTraceForTrackEnd(traceTag, groupedTrackName, cookie) }
    }
}

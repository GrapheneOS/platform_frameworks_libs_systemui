/*
 * Copyright (C) 2026 The Android Open Source Project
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

package com.android.app.tracing.coroutines

import android.os.SystemProperties

/**
 * Object for holding the values of debug properties, which are used for modifying the behavior of
 * coroutine tracing. The system properties are read when the library was first initialized.
 */
@PublishedApi
internal object TracingProperties {
    /**
     * Value of `persist.debug.coroutine_tracing` sysprop
     *
     * @see TraceContextElement
     */
    @JvmField
    val coroutineTracingEnabled =
        SystemProperties.getBoolean("persist.debug.coroutine_tracing", false)

    /**
     * Value of `persist.debug.coroutine_tracing.count_continuations` sysprop
     *
     * @see TraceContextElement
     */
    @JvmField
    val continuationCountingAlwaysEnabled =
        SystemProperties.getBoolean("persist.debug.coroutine_tracing.count_continuations", false)

    /**
     * Value of `persist.debug.coroutine_tracing.inherit_slices` sysprop
     *
     * @see TraceContextElement
     */
    @JvmField
    val inheritParentSlices =
        SystemProperties.getBoolean("persist.debug.coroutine_tracing.inherit_slices", false)

    /**
     * Value of `persist.debug.coroutine_tracing.callstack` sysprop
     *
     * Must be one of: "init" or "resume"; otherwise, assumed to be "none"
     *
     * @see TraceContextElement
     */
    @JvmField
    @CoroutineCallStackConfig
    val callstackConfig: Int =
        SystemProperties.get("persist.debug.coroutine_tracing.callstack", "none").let {
            when (it) {
                "init" -> CALLSTACK_DUMP_INIT
                "resume" -> CALLSTACK_DUMP_RESUME
                else -> CALLSTACK_DUMP_OFF
            }
        }

    /**
     * Value of `persist.debug.coroutine_tracing.flow_values` sysprop
     *
     * @see TraceContextElement
     */
    @JvmField
    val traceFlowValues =
        SystemProperties.getBoolean("persist.debug.coroutine_tracing.flow_values", false)
}

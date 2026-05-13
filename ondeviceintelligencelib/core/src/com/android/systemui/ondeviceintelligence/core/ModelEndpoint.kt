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

package com.android.systemui.ondeviceintelligence.core

/**
 * A generic interface for executing inference on on-device intelligence models.
 *
 * Concrete implementations should bind specific [ModelRequest] and [ModelResponse] types.
 *
 * @param Req The specific type of request this endpoint accepts.
 * @param Resp The specific type of response this endpoint returns.
 */
interface ModelEndpoint<Req : ModelRequest, Resp : ModelResponse> {

    /**
     * Executes inference for the given request.
     *
     * @param request The specific request data model.
     * @return The response from the model, or null if inference failed or was cancelled.
     */
    suspend fun runInference(request: Req): Resp?

    /**
     * Warms up the model to prepare it for inference.
     * This can be used to preload weights or initialize resources.
     */
    suspend fun warmup()
}

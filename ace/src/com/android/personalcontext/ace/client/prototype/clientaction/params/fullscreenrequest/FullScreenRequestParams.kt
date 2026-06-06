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
package com.android.personalcontext.ace.client.prototype.clientaction.params.fullscreenrequest

import android.os.Bundle
import com.android.personalcontext.ace.client.prototype.clientaction.params.ClientActionParamId
import com.android.personalcontext.ace.client.prototype.clientaction.params.ClientActionParams

/** Parameters for FULL_SCREEN_REQUEST ClientAction. */
class FullScreenRequestParams : ClientActionParams() {
  override val id = ClientActionParamId.FULL_SCREEN_REQUEST

  companion object : ClientActionParams.Creator {
    override fun create(bundle: Bundle): FullScreenRequestParams = FullScreenRequestParams()
  }
}

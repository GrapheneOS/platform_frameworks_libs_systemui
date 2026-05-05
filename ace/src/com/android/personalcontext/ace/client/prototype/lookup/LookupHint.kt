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
package com.android.personalcontext.ace.client.prototype.lookup

import android.os.Bundle
import com.android.personalcontext.ace.client.prototype.PrototypeHint
import com.android.personalcontext.ace.client.prototype.PrototypeHintId.LookupHintId

/**
 * A hint for generic lookup.
 *
 * @param lookupId The id used for the lookup.
 * @param type An optional type to differentiate between different lookup usages.
 */
data class LookupHint(val lookupId: String, val type: String? = null) :
  PrototypeHint(LookupHintId, this) {

  override fun exportDataToBundle(bundle: Bundle) {
    bundle.putString(KEY_LOOKUP_ID, lookupId)
    bundle.putString(KEY_LOOKUP_TYPE, type)
  }

  companion object : Creator {
    private const val KEY_LOOKUP_ID = "lookup_id"
    private const val KEY_LOOKUP_TYPE = "lookup_type"

    override fun create(bundle: Bundle): PrototypeHint =
      LookupHint(
        lookupId = bundle.getString(KEY_LOOKUP_ID) ?: "",
        type = bundle.getString(KEY_LOOKUP_TYPE),
      )
  }
}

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
package com.android.personalcontext.ace.common

import androidx.compose.ui.graphics.Color

/** Utility object for packing and unpacking a float value into a Compose Color channel. */
object PackedColorUtils {

  enum class Channel {
    Alpha,
    Red,
    Green,
    Blue,
  }

  /**
   * Packs the [value] parameter into the specified color [channel] of the receiver (`this`). The
   * receiver's other channels are preserved.
   *
   * @param value The value to pack, expected to be between 0.0 and 1.0.
   * @param channel The channel to pack the value into, defaults to [Channel.Blue].
   * @return A new [Color] with the updated channel.
   */
  fun Color.packValue(value: Float, channel: Channel = Channel.Blue): Color {
    val clamped = value.coerceIn(0.0f, 1.0f)
    return when (channel) {
      Channel.Alpha -> this.copy(alpha = clamped)
      Channel.Red -> this.copy(red = clamped)
      Channel.Green -> this.copy(green = clamped)
      Channel.Blue -> this.copy(blue = clamped)
    }
  }

  /**
   * Extracts the float value packed into the specified color [channel] of the receiver (`this`).
   *
   * @param channel The channel to unpack the value from, defaults to [Channel.Blue].
   * @return The unpacked float value.
   */
  fun Color.unpackValue(channel: Channel = Channel.Blue): Float {
    return when (channel) {
      Channel.Alpha -> this.alpha
      Channel.Red -> this.red
      Channel.Green -> this.green
      Channel.Blue -> this.blue
    }.coerceIn(0.0f, 1.0f)
  }
}

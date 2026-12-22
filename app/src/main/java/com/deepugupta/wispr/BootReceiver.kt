/*
 * Wispr by Deepu Gupta. Copyright 2026 Deepu Gupta. SPDX-License-Identifier: Apache-2.0
 */
package com.deepugupta.wispr

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Brings the floating orb back after a restart or an update. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) { OrbService.start(ctx) }
}

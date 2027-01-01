/*
 * Wispr by Deepu Gupta
 * Copyright 2026 Deepu Gupta
 * Licensed under the Apache License, Version 2.0 (see LICENSE).
 * SPDX-License-Identifier: Apache-2.0
 */
package com.deepugupta.wispr

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/**
 * 1-tap Quick Settings tile to pause/resume the Wispr Accessibility service.
 *  - Tap when ON: immediately disables BubbleService via disableSelf() (clean for strict payment/banking apps).
 *  - Tap when OFF: opens the Wispr Accessibility toggle screen to turn it back on in 1 tap.
 */
class WisprTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        syncTile()
    }

    override fun onClick() {
        super.onClick()
        val svc = BubbleService.instance
        if (svc != null) {
            svc.pauseNow()
            syncTile(false)
        } else {
            val intent = Intent(this, MainActivity::class.java)
                .putExtra("ask", "a11y")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            if (Build.VERSION.SDK_INT >= 34) {
                val pi = PendingIntent.getActivity(
                    this, 46, intent,
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
                startActivityAndCollapse(pi)
            } else {
                @Suppress("DEPRECATION")
                startActivityAndCollapse(intent)
            }
        }
    }

    private fun syncTile(forceActive: Boolean? = null) {
        val tile = qsTile ?: return
        val on = forceActive ?: Perms.a11y(this)
        tile.label = "Always Wispr Orb"
        if (Build.VERSION.SDK_INT >= 29) {
            tile.subtitle = if (on) "On · Tap to pause" else "Paused"
        }
        tile.state = if (on) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.updateTile()
    }
}

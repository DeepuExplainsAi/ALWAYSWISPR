// Wispr by Deepu Gupta. Copyright 2026 Deepu Gupta. SPDX-License-Identifier: Apache-2.0
package com.deepugupta.wispr

import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder

/** Keeps Wispr awake while the browser is in front, so the sign-in can come back to it. */
class SignInService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Notif.ensure(this)
        val note = Notif.signingIn(this)
        runCatching {
            if (Build.VERSION.SDK_INT >= 34) startForeground(Notif.ID_SIGNIN, note, ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE)
            else startForeground(Notif.ID_SIGNIN, note)
        }
        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int) = stopSelf()
}

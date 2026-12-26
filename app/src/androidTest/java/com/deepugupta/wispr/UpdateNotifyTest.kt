/*
 * Wispr by Deepu Gupta
 * Copyright 2026 Deepu Gupta
 * Licensed under the Apache License, Version 2.0 (see LICENSE).
 * SPDX-License-Identifier: Apache-2.0
 */
package com.deepugupta.wispr

import android.app.NotificationManager
import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Android's own scheduler runs the job, it asks the real GitHub, and the notification must appear. */
@RunWith(AndroidJUnit4::class)
class UpdateNotifyTest {
    @Test
    fun backgroundJobShowsUpdateNotification() {
        val inst = InstrumentationRegistry.getInstrumentation()
        val app = inst.targetContext
        fun shell(cmd: String) = android.os.ParcelFileDescriptor.AutoCloseInputStream(inst.uiAutomation.executeShellCommand(cmd))
            .use { it.readBytes().decodeToString() }
        if (Build.VERSION.SDK_INT >= 33) shell("pm grant ${app.packageName} android.permission.POST_NOTIFICATIONS")
        app.getSharedPreferences("wispr_update", 0).edit().clear().commit()
        Updater.installedVersion = "1.0.0"
        try {
            UpdateJob.schedule(app)
            val out = shell("cmd jobscheduler run -f ${app.packageName} ${UpdateJob.ID}")
            val nm = app.getSystemService(NotificationManager::class.java)
            val end = System.currentTimeMillis() + 90_000
            fun shown() = nm.activeNotifications.any { "is available" in it.notification.extras.getString("android.title").orEmpty() }
            while (!shown() && System.currentTimeMillis() < end) Thread.sleep(1000)
            assertTrue("no update notification; $out", shown())
        } finally {
            Updater.installedVersion = BuildConfig.VERSION_NAME
        }
    }
}

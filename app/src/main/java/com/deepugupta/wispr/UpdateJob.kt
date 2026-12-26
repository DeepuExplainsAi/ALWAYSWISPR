/*
 * Wispr by Deepu Gupta
 * Copyright 2026 Deepu Gupta
 * Licensed under the Apache License, Version 2.0 (see LICENSE).
 * SPDX-License-Identifier: Apache-2.0
 */
package com.deepugupta.wispr

import android.app.Application
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context

/** Looks for a new release every few hours, so the notification arrives even if Wispr is never opened. */
class UpdateJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        Engine.io { Updater.backgroundCheck(applicationContext); jobFinished(params, false) }
        return true
    }

    override fun onStopJob(params: JobParameters) = true

    companion object {
        const val ID = 71
        private const val EVERY_MS = 3L * 60 * 60 * 1000

        fun schedule(ctx: Context) {
            val js = ctx.getSystemService(JobScheduler::class.java) ?: return
            // Scheduling again would restart the timer, so only do it when the job is missing.
            if (!Updater.configured() || js.getPendingJob(ID) != null) return
            js.schedule(
                JobInfo.Builder(ID, ComponentName(ctx, UpdateJob::class.java))
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setPeriodic(EVERY_MS)
                    .setPersisted(true) // survives a phone restart
                    .build()
            )
        }
    }
}

/** Runs whenever any part of Wispr starts (app, Orb or keyboard). */
class WisprApp : Application() {
    override fun onCreate() {
        super.onCreate()
        UpdateJob.schedule(this)
    }
}

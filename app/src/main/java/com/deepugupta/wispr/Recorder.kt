/*
 * Wispr by Deepu Gupta
 * Copyright 2026 Deepu Gupta
 * Licensed under the Apache License, Version 2.0 (see LICENSE).
 * SPDX-License-Identifier: Apache-2.0
 */
package com.deepugupta.wispr

import android.content.Context
import android.media.MediaRecorder
import android.os.Build
import android.os.SystemClock
import java.io.File

/**
 * Mono AAC tuned for speech recognition (v4 accuracy fix):
 *  - MIC source first: most phones apply gain on it, so quiet or distant speech is still heard (VOICE_RECOGNITION has none);
 *  - 32 kHz / 64 kbps: clearer consonants than the old 16 kHz / 32 kbps (~480 KB per minute, 15 min = ~7 MB, far under Groq's 25 MB).
 * Falls back to the plain MIC / 16 kHz setup on phones that refuse it.
 */
class Recorder(private val ctx: Context) {
    private var mr: MediaRecorder? = null
    private var file: File? = null
    private var t0 = 0L

    val isRecording: Boolean get() = mr != null

    /** True when [level] never saw any signal: Android or another app is holding the mic. */
    var silent = false
        private set

    @Suppress("DEPRECATION")
    private fun newRecorder(): MediaRecorder = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(ctx) else MediaRecorder()

    private class Cfg(val source: Int, val rate: Int, val bits: Int)

    private val configs = listOf(
        Cfg(MediaRecorder.AudioSource.MIC, 32000, 64000),
        Cfg(MediaRecorder.AudioSource.VOICE_RECOGNITION, 32000, 64000),
        Cfg(MediaRecorder.AudioSource.MIC, 16000, 32000)
    )

    @Synchronized
    fun start(): Boolean {
        if (mr != null) return true
        silent = true
        for (c in configs) if (tryStart(c)) { warmUp(); return true }
        return false
    }

    /** Opens the connection while you speak, so the first message doesn't pay for it (or time out). */
    private fun warmUp() {
        val st = Store.get(ctx)
        val key = st.apiKey.ifBlank { return }
        Thread { runCatching { Groq.verify(key, st.str("baseUrl").ifBlank { Groq.DEFAULT_BASE }) } }.start()
    }

    private fun tryStart(c: Cfg): Boolean {
        val f = File(ctx.cacheDir, "rec_${System.currentTimeMillis()}.m4a")
        val r = newRecorder()
        return try {
            r.setAudioSource(c.source)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioChannels(1)
            r.setAudioSamplingRate(c.rate)
            r.setAudioEncodingBitRate(c.bits)
            r.setOutputFile(f.absolutePath)
            r.prepare()
            r.start()
            mr = r
            file = f
            t0 = SystemClock.elapsedRealtime()
            true
        } catch (e: Exception) {
            runCatching { r.release() }
            f.delete()
            false
        }
    }

    fun level(): Float {
        val r = mr ?: return 0f
        val v = try { r.maxAmplitude / 32767f } catch (e: Exception) { 0f }
        if (v > 0f) silent = false
        return v
    }

    @Synchronized
    fun stop(): File? {
        val r = mr ?: return null
        mr = null
        val dur = SystemClock.elapsedRealtime() - t0
        val ok = try { r.stop(); true } catch (e: Exception) { false }
        runCatching { r.release() }
        val f = file
        file = null
        if (!ok || dur < 700 || f == null || f.length() < 1200) {
            f?.delete()
            return null
        }
        return f
    }

    @Synchronized
    fun cancel() {
        val r = mr ?: return
        mr = null
        runCatching { r.stop() }
        runCatching { r.release() }
        file?.delete()
        file = null
    }
}

// Wispr by Deepu Gupta. Copyright 2026 Deepu Gupta. SPDX-License-Identifier: Apache-2.0
package com.deepugupta.wispr

import android.content.Context
import java.io.File

/** Speech to text on the phone itself (tinyasr, Hindi model): no internet and no daily limit. */
object Asr {
    /** Languages the Hindi model can stand in for. */
    val LANGS = setOf("auto", "hinglish", "hi", "bho")

    /** False where the engine was not built into the app (32-bit phones, local builds). */
    val available by lazy { runCatching { System.loadLibrary("wisprasr") }.isSuccess }

    private external fun run(asr: String, vad: String, pcm: FloatArray): ByteArray?

    @Volatile private var warmed = false

    /** Loads the models ahead of time, so the first words after switching on do not wait for them. */
    fun warm(ctx: Context) {
        if (warmed || !available) return
        warmed = true
        val app = ctx.applicationContext
        Thread { runCatching { load(app) }.onFailure { warmed = false } }.start()
    }

    @Synchronized
    private fun load(ctx: Context) {
        run(model(ctx, "hi.tzf"), model(ctx, "vad.onnx"), FloatArray(16000))
    }

    /** The words in a recording, or null if the phone could not do it. */
    @Synchronized
    fun transcribe(ctx: Context, audio: ByteArray): String? {
        if (!available) return null
        val tmp = File.createTempFile("asr", ".m4a", ctx.cacheDir)
        return runCatching {
            tmp.writeBytes(audio)
            val (pcm, rate) = Louder.decode(tmp) ?: return null
            val out = run(model(ctx, "hi.tzf"), model(ctx, "vad.onnx"), padded(to16k(pcm, rate))) ?: return null
            words(out.decodeToString())
        }.also { tmp.delete() }.getOrNull()
    }

    /** Speech that starts with the recording loses its first sentence: give the engine a second of quiet first. */
    private fun padded(pcm: FloatArray) = FloatArray(pcm.size + 24000).also { pcm.copyInto(it, 16000) }

    private fun to16k(pcm: ShortArray, rate: Int) = FloatArray((pcm.size * 16000L / rate).toInt()) { i ->
        val from = (i.toLong() * rate / 16000).toInt()
        val to = maxOf(from + 1, ((i + 1L) * rate / 16000).toInt()).coerceAtMost(pcm.size)
        var sum = 0f
        for (k in from until to) sum += pcm[k]
        sum / (to - from) / 32768f
    }

    private fun words(json: String): String = buildString {
        for (list in Regex("\\{[^{}]*\\}").findAll(json)) {
            val w = org.json.JSONObject(list.value)
            if (isNotEmpty() && !w.optBoolean("join")) append(' ')
            append(w.optString("text"))
        }
    }

    /** The engine reads files: unpacked once per app version. */
    private fun model(ctx: Context, name: String): String {
        val file = File(ctx.noBackupFilesDir, "${BuildConfig.VERSION_CODE}-$name")
        if (!file.exists()) {
            val part = File(file.path + ".part")
            ctx.assets.open("asr/$name").use { i -> part.outputStream().use { i.copyTo(it) } }
            part.renameTo(file)
        }
        return file.path
    }
}

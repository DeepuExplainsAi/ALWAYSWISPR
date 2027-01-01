// Wispr by Deepu Gupta. Copyright 2026 Deepu Gupta. SPDX-License-Identifier: Apache-2.0
package com.deepugupta.wispr

import android.content.Context
import java.io.File

/** Speech to text on the phone itself (tinyasr): no internet and no daily limit. */
object Asr {
    /** One model file per group of languages. Hindi is in the app; the others are downloaded when first needed (~35 MB). */
    private val PACKS = "bn en-es-it-pt fa hi-mr-ur gu-bn-pa-si-or-as ta-te-kn-ml am ar be bg-sr-hr-bs-sl-mk el en-km en-ru-uk fr-de he hu-fi-et id-ms ja ka-hy kk-ky ko ku lt-lv mn my nl-sv-no-da-is-af pl-cs-sk ro-sq tg th-lo tk tr-az tt-ba uz vi yue zh".split(" ")
    private const val SOURCE = "https://github.com/dkaraush/tinyasr/raw/82df8aaa266baacd80f54f80459028dd24e55b31/models/"

    private fun code(lang: String) = if (lang in setOf("auto", "hinglish", "bho")) "hi" else lang
    private fun pack(lang: String) = PACKS.firstOrNull { code(lang) in it.split("-") }
    fun supports(lang: String) = pack(lang) != null

    private val fetching = java.util.Collections.synchronizedSet(mutableSetOf<String>())

    /** The pack's model file, or null while it is still being downloaded (the download starts here). */
    private fun packFile(ctx: Context, lang: String): String? {
        val pack = pack(lang) ?: return null
        if (pack == "hi-mr-ur") return model(ctx, "hi.tzf")
        val file = File(ctx.noBackupFilesDir, "asr-$pack.tzf")
        if (file.exists()) return file.path
        if (fetching.add(pack)) Thread {
            val part = File(file.path + ".part")
            runCatching {
                java.util.zip.GZIPInputStream(java.net.URL("$SOURCE$pack.tzf.gz").openStream()).use { i -> part.outputStream().use { i.copyTo(it) } }
                part.renameTo(file)
            }.onFailure { part.delete() }
            fetching.remove(pack)
        }.start()
        return null
    }

    /** False where the engine was not built into the app (32-bit phones, local builds). */
    val available by lazy { runCatching { System.loadLibrary("wisprasr") }.isSuccess }

    private external fun run(asr: String, vad: String, lang: String, pcm: FloatArray): ByteArray?

    @Volatile private var warmed = ""

    /** Loads the models ahead of time, so the first words after switching on do not wait for them. */
    fun warm(ctx: Context) {
        if (!available) return
        val app = ctx.applicationContext
        val lang = Store.get(app).str("lang")
        if (warmed == lang) return
        warmed = lang
        Thread { runCatching { load(app, lang) }.onFailure { warmed = "" } }.start()
    }

    @Synchronized
    private fun load(ctx: Context, lang: String) {
        val file = packFile(ctx, lang) ?: run { warmed = ""; return }
        run(file, model(ctx, "vad.onnx"), code(lang), FloatArray(16000))
    }

    /** The words in a recording, or null if the phone could not do it. */
    @Synchronized
    fun transcribe(ctx: Context, audio: ByteArray, lang: String = "hi"): String? {
        if (!available) return null
        val file = packFile(ctx, lang) ?: return null
        val tmp = File.createTempFile("asr", ".m4a", ctx.cacheDir)
        return runCatching {
            tmp.writeBytes(audio)
            val (pcm, rate) = Louder.decode(tmp) ?: return null
            val out = run(file, model(ctx, "vad.onnx"), code(lang), padded(to16k(pcm, rate))) ?: return null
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

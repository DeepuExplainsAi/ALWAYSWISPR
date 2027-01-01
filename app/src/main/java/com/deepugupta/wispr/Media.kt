// Wispr by Deepu Gupta. Copyright 2026 Deepu Gupta. SPDX-License-Identifier: Apache-2.0
package com.deepugupta.wispr

import android.content.ClipDescription
import android.inputmethodservice.InputMethodService
import android.os.Handler
import android.os.Looper
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputContentInfo
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File

/** Puts a GIF or sticker into the box being typed in, the way Gboard does. */
object Media {
    private val http = OkHttpClient.Builder().followRedirects(false).build()
    private val HOSTS = listOf("static", "static1", "static2").map { "https://$it.klipy.com/" }
    private const val MAX_BYTES = 8L * 1024 * 1024
    private var busy = false // one download at a time; main thread only

    /** Puts a picture kept on the phone into the box; false when the box does not take it. */
    fun insert(ime: InputMethodService, file: File): Boolean {
        val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(file.extension) ?: return false
        if (ime.currentInputEditorInfo?.contentMimeTypes.orEmpty().none { ClipDescription.compareMimeTypes(mime, it) }) return false
        return ime.currentInputConnection?.commitContent(
            InputContentInfo(FileProvider.getUriForFile(ime, ime.packageName + ".media", file), ClipDescription("image", arrayOf(mime))),
            InputConnection.INPUT_CONTENT_GRANT_READ_URI_PERMISSION, null
        ) == true
    }

    /** [done] gets a message for the status line, empty when the picture went in. */
    fun send(ime: InputMethodService, isGif: Boolean, gif: String, webp: String, done: (String) -> Unit) {
        val accepted = ime.currentInputEditorInfo?.contentMimeTypes.orEmpty()
        val mime = (if (isGif) listOf("image/gif") else listOf("image/webp", "image/gif"))
            .firstOrNull { m -> accepted.any { ClipDescription.compareMimeTypes(m, it) } }
            ?: return done("This box does not take " + if (isGif) "GIFs" else "stickers")
        val url = if (mime == "image/gif") gif else webp
        if (HOSTS.none { url.startsWith(it) }) return done("Could not send")
        val box: InputConnection = ime.currentInputConnection ?: return done("Could not send")
        if (busy) return done("Still sending the last one")
        busy = true
        Thread {
            val file = runCatching {
                http.newCall(Request.Builder().url(url).build()).execute().use { r ->
                    check(r.isSuccessful)
                    val dir = File(ime.cacheDir, "media").apply { mkdirs() }
                    dir.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 3_600_000 }?.forEach { it.delete() }
                    check(!r.body.source().request(MAX_BYTES + 1))
                    // a new file each time: the last one may still be being read
                    File.createTempFile("m", ".${mime.substringAfter('/')}", dir).apply { writeBytes(r.body.bytes()) }
                }
            }.getOrNull()
            Handler(Looper.getMainLooper()).post {
                busy = false
                // never into another box than the one it was picked for
                val sent = file != null && box === ime.currentInputConnection && box.commitContent(
                    InputContentInfo(FileProvider.getUriForFile(ime, ime.packageName + ".media", file), ClipDescription("image", arrayOf(mime))),
                    InputConnection.INPUT_CONTENT_GRANT_READ_URI_PERMISSION, null
                )
                done(if (sent) "" else "Could not send")
            }
        }.start()
    }
}

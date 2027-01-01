package com.deepugupta.wispr

import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.AtomicFile
import android.util.Base64
import android.webkit.MimeTypeMap
import org.json.JSONArray
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest

/** The last things copied, newest first. Kept encrypted on the phone; secrets marked by apps are skipped. */
object ClipHistory {
    private val disk = java.util.concurrent.Executors.newSingleThreadExecutor()
    private const val MAX = 25
    private const val MAX_CHARS = 5000

    private fun file(ctx: Context, name: String = "clips.enc") = File(ctx.filesDir, name)
    private const val PINS = "pins.enc"

    /** Null when a saved list exists but cannot be read right now. */
    private fun read(ctx: Context, name: String = "clips.enc"): List<String>? = if (!file(ctx, name).exists()) emptyList() else runCatching {
        val a = JSONArray(String(Crypto.decrypt(file(ctx, name).readBytes())))
        List(a.length()) { a.getString(it) }
    }.getOrNull()

    /** Pinned ones first; they stay until unpinned or removed. */
    fun list(ctx: Context): List<String> = (pins(ctx) + read(ctx).orEmpty()).distinct()

    fun pins(ctx: Context): List<String> = read(ctx, PINS).orEmpty()

    @Synchronized fun togglePin(ctx: Context, text: String) {
        val old = read(ctx, PINS) ?: return
        if (text !in old) save(ctx, listOf(text) + old, PINS)
        else if (add(ctx, text)) save(ctx, old - text, PINS) // unpinned only once history holds it
    }

    private fun save(ctx: Context, items: List<String>, name: String = "clips.enc"): Boolean =
        runCatching {
            val bytes = Crypto.encrypt(JSONArray(items).toString().toByteArray())
            val f = AtomicFile(file(ctx, name)) // a failed write leaves the old list
            val out = f.startWrite()
            try { out.write(bytes); f.finishWrite(out) } catch (e: Exception) { f.failWrite(out); throw e }
        }.isSuccess

    private const val TIMES = "cliptimes.enc"

    /** When each text was copied, kept as "time text" lines, encrypted like the clips. */
    private fun times(ctx: Context): Map<String, Long> =
        read(ctx, TIMES).orEmpty().associate { it.substringAfter(' ') to it.substringBefore(' ').toLong() }

    fun listTimes(ctx: Context): List<Long> = times(ctx).let { t -> list(ctx).map { t[it] ?: 0L } }

    @Synchronized fun add(ctx: Context, text: String, at: Long = System.currentTimeMillis()): Boolean {
        val t = text.take(MAX_CHARS)
        val old = read(ctx) ?: return false // never replace a list we could not read
        if (t.isBlank()) return false
        val times = times(ctx).toMutableMap()
        times[t] = maxOf(at, times[t] ?: 0)
        val new = (listOf(t) + old.filter { it != t }).sortedByDescending { times[it] ?: 0 }.take(MAX)
        save(ctx, (new + pins(ctx)).distinct().map { "${times[it] ?: 0} $it" }, TIMES)
        return save(ctx, new)
    }

    private const val MAX_IMAGES = 8
    private const val MAX_IMAGE_BYTES = 8 * 1024 * 1024
    private fun imageDir(ctx: Context) = File(ctx.filesDir, "clipimg")

    /** Copied pictures, newest first. */
    fun images(ctx: Context): List<File> = imageDir(ctx).listFiles()?.sortedByDescending { it.lastModified() }.orEmpty()

    fun image(ctx: Context, name: String): File? = images(ctx).find { it.name == name }

    /** A small preview as a data: address for the panel. */
    fun thumb(file: File): String = runCatching {
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, size)
        val small = BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = maxOf(size.outWidth, size.outHeight) / 240 })
        val out = ByteArrayOutputStream()
        small.compress(Bitmap.CompressFormat.PNG, 100, out)
        "data:image/png;base64," + Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }.getOrDefault("")

    /** The picture is copied now: the other app's permission to read it does not last. Named by content, so a repeat is one entry. */
    fun addImage(ctx: Context, uri: Uri, at: Long = System.currentTimeMillis()) {
        val type = ctx.contentResolver.getType(uri)?.takeIf { it.startsWith("image/") } ?: return
        val ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(type) ?: return
        val bytes = ctx.contentResolver.openInputStream(uri)?.use { input ->
            val out = ByteArrayOutputStream()
            val buf = ByteArray(65536)
            while (out.size() <= MAX_IMAGE_BYTES) { val n = input.read(buf); if (n < 0) break; out.write(buf, 0, n) }
            out.toByteArray()
        } ?: return
        if (bytes.isEmpty() || bytes.size > MAX_IMAGE_BYTES) return
        val name = MessageDigest.getInstance("SHA-256").digest(bytes).take(8).joinToString("") { "%02x".format(it) }
        val dir = imageDir(ctx).apply { mkdirs() }
        val file = File(dir, "$name.$ext")
        val last = maxOf(at, file.lastModified())
        file.writeBytes(bytes)
        file.setLastModified(last)
        images(ctx).drop(MAX_IMAGES).forEach { it.delete() }
    }

    /** Takes what is on the clipboard now. Android allows this to the keyboard in use. */
    fun capture(ctx: Context) {
        runCatching {
            val cm = ctx.getSystemService(ClipboardManager::class.java) ?: return
            if (cm.primaryClipDescription?.extras?.getBoolean("android.content.extra.IS_SENSITIVE") == true) return
            val item = cm.primaryClip?.getItemAt(0) ?: return
            // when it was copied, not when it was read: reading it again must not move it up
            val at = cm.primaryClipDescription?.timestamp?.takeIf { it > 0 } ?: System.currentTimeMillis()
            val text = item.text
            if (text != null) disk.execute { add(ctx, text.toString(), at) } // the Keystore is slow: never on the keyboard's thread
            else item.uri?.let { uri -> Thread { runCatching { addImage(ctx, uri, at) } }.start() }
            Unit
        }
    }

    @Synchronized fun remove(ctx: Context, text: String) {
        read(ctx)?.let { old -> save(ctx, old.filter { it != text }) }
        read(ctx, PINS)?.let { old -> save(ctx, old.filter { it != text }, PINS) }
    }

    @Synchronized fun clear(ctx: Context) {
        file(ctx).delete()
        images(ctx).forEach { it.delete() }
        file(ctx, TIMES).delete()
    }
}

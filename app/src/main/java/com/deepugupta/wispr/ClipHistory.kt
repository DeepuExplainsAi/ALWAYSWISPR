package com.deepugupta.wispr

import android.content.ClipboardManager
import android.content.Context
import android.util.AtomicFile
import org.json.JSONArray
import java.io.File

/** The last things copied, newest first. Kept encrypted on the phone; secrets marked by apps are skipped. */
object ClipHistory {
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

    @Synchronized fun add(ctx: Context, text: String): Boolean {
        val t = text.take(MAX_CHARS)
        val old = read(ctx) ?: return false // never replace a list we could not read
        return t.isNotBlank() && save(ctx, (listOf(t) + old.filter { it != t }).take(MAX))
    }

    /** Takes what is on the clipboard now. Android allows this to the keyboard in use. */
    fun capture(ctx: Context) {
        runCatching {
            val cm = ctx.getSystemService(ClipboardManager::class.java) ?: return
            if (cm.primaryClipDescription?.extras?.getBoolean("android.content.extra.IS_SENSITIVE") == true) return
            cm.primaryClip?.getItemAt(0)?.text?.let { add(ctx, it.toString()) }
            Unit
        }
    }

    @Synchronized fun remove(ctx: Context, text: String) {
        read(ctx)?.let { old -> save(ctx, old.filter { it != text }) }
        read(ctx, PINS)?.let { old -> save(ctx, old.filter { it != text }, PINS) }
    }

    @Synchronized fun clear(ctx: Context) { file(ctx).delete() }
}

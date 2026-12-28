package com.deepugupta.wispr

import android.content.ClipboardManager
import android.content.Context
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

    fun togglePin(ctx: Context, text: String) {
        val old = read(ctx, PINS) ?: return
        save(ctx, if (text in old) old - text else listOf(text) + old, PINS)
        if (text in old) add(ctx, text) // unpinned, not lost
    }

    private fun save(ctx: Context, items: List<String>, name: String = "clips.enc") {
        runCatching { file(ctx, name).writeBytes(Crypto.encrypt(JSONArray(items).toString().toByteArray())) }
    }

    fun add(ctx: Context, text: String) {
        val t = text.take(MAX_CHARS)
        val old = read(ctx) ?: return // never replace a list we could not read
        if (t.isNotBlank()) save(ctx, (listOf(t) + old.filter { it != t }).take(MAX))
    }

    /** Takes what is on the clipboard now. Android allows this to the keyboard in use. */
    fun capture(ctx: Context) {
        runCatching {
            val cm = ctx.getSystemService(ClipboardManager::class.java) ?: return
            if (cm.primaryClipDescription?.extras?.getBoolean("android.content.extra.IS_SENSITIVE") == true) return
            cm.primaryClip?.getItemAt(0)?.text?.let { add(ctx, it.toString()) }
        }
    }

    fun remove(ctx: Context, text: String) {
        read(ctx)?.let { old -> save(ctx, old.filter { it != text }) }
        read(ctx, PINS)?.let { old -> save(ctx, old.filter { it != text }, PINS) }
    }

    fun clear(ctx: Context) { file(ctx).delete() }
}

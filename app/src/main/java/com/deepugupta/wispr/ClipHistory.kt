package com.deepugupta.wispr

import android.content.ClipboardManager
import android.content.Context
import org.json.JSONArray
import java.io.File

/** The last things copied, newest first. Kept encrypted on the phone; secrets marked by apps are skipped. */
object ClipHistory {
    private const val MAX = 25
    private const val MAX_CHARS = 5000

    private fun file(ctx: Context) = File(ctx.filesDir, "clips.enc")

    /** Null when a saved list exists but cannot be read right now. */
    private fun read(ctx: Context): List<String>? = if (!file(ctx).exists()) emptyList() else runCatching {
        val a = JSONArray(String(Crypto.decrypt(file(ctx).readBytes())))
        List(a.length()) { a.getString(it) }
    }.getOrNull()

    fun list(ctx: Context): List<String> = read(ctx).orEmpty()

    private fun save(ctx: Context, items: List<String>) {
        runCatching { file(ctx).writeBytes(Crypto.encrypt(JSONArray(items).toString().toByteArray())) }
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

    fun remove(ctx: Context, text: String) { read(ctx)?.let { old -> save(ctx, old.filter { it != text }) } }

    fun clear(ctx: Context) { file(ctx).delete() }
}

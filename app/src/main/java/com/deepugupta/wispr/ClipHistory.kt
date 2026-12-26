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

    fun list(ctx: Context): List<String> = runCatching {
        val a = JSONArray(String(Crypto.decrypt(file(ctx).readBytes())))
        List(a.length()) { a.getString(it) }
    }.getOrDefault(emptyList())

    private fun save(ctx: Context, items: List<String>) {
        runCatching { file(ctx).writeBytes(Crypto.encrypt(JSONArray(items).toString().toByteArray())) }
    }

    fun add(ctx: Context, text: String) {
        val t = text.take(MAX_CHARS)
        if (t.isNotBlank()) save(ctx, (listOf(t) + list(ctx).filter { it != t }).take(MAX))
    }

    /** Takes what is on the clipboard now. Android allows this to the keyboard in use. */
    fun capture(ctx: Context) {
        runCatching {
            val cm = ctx.getSystemService(ClipboardManager::class.java) ?: return
            if (cm.primaryClipDescription?.extras?.getBoolean("android.content.extra.IS_SENSITIVE") == true) return
            cm.primaryClip?.getItemAt(0)?.text?.let { add(ctx, it.toString()) }
        }
    }

    fun remove(ctx: Context, text: String) = save(ctx, list(ctx).filter { it != text })

    fun clear(ctx: Context) { file(ctx).delete() }
}

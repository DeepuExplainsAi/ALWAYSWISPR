// Wispr by Deepu Gupta. Copyright 2026 Deepu Gupta. SPDX-License-Identifier: Apache-2.0
package com.deepugupta.wispr

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import java.io.File

/** A screenshot just taken, offered above the keys like Gboard. Only the Advanced keyboard declares the permission. */
object Screenshots {
    val PERMISSION =
        if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_IMAGES else Manifest.permission.READ_EXTERNAL_STORAGE

    fun allowed(ctx: Context) = ctx.checkSelfPermission(PERMISSION) == PackageManager.PERMISSION_GRANTED

    class Shot(val id: Long, val time: Long, val uri: Uri, val type: String)

    /** The newest screenshot of the last two minutes, or null. */
    @Suppress("DEPRECATION") // DATA is only matched against, never opened
    fun latest(ctx: Context): Shot? = runCatching {
        if (!allowed(ctx)) return null
        val images = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val columns = arrayOf(MediaStore.Images.Media._ID, MediaStore.Images.Media.DATE_ADDED, MediaStore.Images.Media.MIME_TYPE)
        ctx.contentResolver.query(
            images, columns,
            "${MediaStore.Images.Media.DATA} LIKE '%screenshot%' AND ${MediaStore.Images.Media.DATE_ADDED} > ?",
            arrayOf((System.currentTimeMillis() / 1000 - 120).toString()),
            "${MediaStore.Images.Media.DATE_ADDED} DESC"
        )?.use {
            if (!it.moveToFirst()) null
            else Shot(it.getLong(0), it.getLong(1) * 1000, ContentUris.withAppendedId(images, it.getLong(0)), it.getString(2))
        }
    }.getOrNull()

    fun thumbnail(ctx: Context, shot: Shot): Bitmap? = runCatching {
        val options = BitmapFactory.Options().apply { inSampleSize = 16 }
        ctx.contentResolver.openInputStream(shot.uri)!!.use { BitmapFactory.decodeStream(it, null, options) }
    }.getOrNull()

    /** A private copy the typed-in app can be given access to. */
    fun copy(ctx: Context, shot: Shot): File? = runCatching {
        val ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(shot.type) ?: "png"
        val file = File(File(ctx.cacheDir, "media").apply { mkdirs() }, "shot-${shot.id}.$ext")
        ctx.contentResolver.openInputStream(shot.uri)!!.use { from -> file.outputStream().use { from.copyTo(it) } }
        file
    }.getOrNull()
}

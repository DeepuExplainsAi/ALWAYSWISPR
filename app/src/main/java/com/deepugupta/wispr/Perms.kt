/*
 * Wispr by Deepu Gupta
 * Copyright 2026 Deepu Gupta
 * Licensed under the Apache License, Version 2.0 (see LICENSE).
 * SPDX-License-Identifier: Apache-2.0
 */
package com.deepugupta.wispr

import android.Manifest
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import android.view.inputmethod.InputMethodManager
import org.json.JSONObject

object Perms {
    fun mic(ctx: Context): Boolean =
        ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    fun notif(ctx: Context): Boolean = Build.VERSION.SDK_INT < 33 ||
        ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun a11y(ctx: Context): Boolean {
        if (BubbleService.instance != null) return true
        val am = ctx.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
        val list = runCatching { am?.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK) }.getOrNull()
        if (list != null && list.any {
                val si = it.resolveInfo?.serviceInfo
                si?.packageName == ctx.packageName && (si.name == BubbleService::class.java.name || si.name.endsWith(".BubbleService"))
            }) return true
        val s = runCatching { Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) }.getOrNull() ?: return false
        val me = ComponentName(ctx, BubbleService::class.java)
        return s.split(':').any {
            ComponentName.unflattenFromString(it) == me ||
                (it.contains(ctx.packageName) && it.contains("BubbleService"))
        }
    }

    private fun imeId(ctx: Context) = ComponentName(ctx, WisprImeService::class.java)

    /** Keyboard is switched on in Settings. */
    fun imeEnabled(ctx: Context): Boolean {
        val imm = ctx.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        val list = runCatching { imm?.enabledInputMethodList }.getOrNull()
        if (list != null && list.any { it.packageName == ctx.packageName }) return true
        val s = runCatching { Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ENABLED_INPUT_METHODS) }.getOrNull() ?: return false
        return s.split(':').any {
            val part = it.substringBefore(';')
            ComponentName.unflattenFromString(part) == imeId(ctx) ||
                (part.contains(ctx.packageName) && part.contains("WisprImeService"))
        }
    }

    /** Keyboard is the one currently in use. */
    fun imeSelected(ctx: Context): Boolean {
        val s = runCatching { Settings.Secure.getString(ctx.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD) }.getOrNull() ?: return false
        return ComponentName.unflattenFromString(s) == imeId(ctx) ||
            (s.contains(ctx.packageName) && s.contains("WisprImeService"))
    }

    /** Show "On" once Wispr Voice Keyboard is enabled in Keyboard Settings (user can keep Gboard as default and switch anytime). */
    fun ime(ctx: Context): Boolean = imeEnabled(ctx)

    fun battery(ctx: Context): Boolean =
        ctx.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(ctx.packageName) ?: true

    fun json(ctx: Context): String = JSONObject()
        .put("mic", mic(ctx)).put("notif", notif(ctx)).put("ime", ime(ctx)).put("a11y", a11y(ctx)).put("battery", battery(ctx))
        .toString()
}

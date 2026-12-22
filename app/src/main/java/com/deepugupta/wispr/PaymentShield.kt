/*
 * Wispr by Deepu Gupta
 * Copyright 2026 Deepu Gupta
 * Licensed under the Apache License, Version 2.0 (see LICENSE).
 * SPDX-License-Identifier: Apache-2.0
 */
package com.deepugupta.wispr

/**
 * Payment & Banking App Auto-Shield for Android AccessibilityService.
 * Whenever any UPI, wallet, or banking app is active in the foreground,
 * BubbleService immediately hides its overlay and skips all window/node inspection.
 *
 * Note: For 100% zero-block guarantee on strict payment apps (which may also scan for any enabled
 * sideloaded AccessibilityService), users should enable Wispr Voice Keyboard (WisprImeService)
 * and turn Accessibility OFF.
 */
object PaymentShield {
    private val PROTECTED_PACKAGES = setOf(
        // Payment apps (India & Global)
        "com.google.android.apps.nbu.paisa.user",
        "com.google.android.apps.walletnfcrel",
        // Major Indian UPI & Wallets
        "com.phonepe.app",
        "com.phonepe.app.business",
        "net.one97.paytm",
        "com.paytm.business",
        "in.org.npci.upiapp",
        "com.dreamplug.androidapp", // CRED
        "com.mobikwik_new",
        "com.freecharge.android",
        "com.bharatpe.app",
        "com.slice.android",
        "money.jupiter",
        "com.epifi.paisa",
        "com.naviapp",
        "com.myairtelapp",
        "com.jio.myjio",
        // Major Indian Banks
        "com.sbi.lotusintouch",
        "com.sbi.SBIFreedomPlus",
        "com.csam.icici.bank.imobile",
        "com.snapwork.hdfc",
        "com.hdfcbank.payzapp",
        "com.axis.mobile",
        "com.msf.kbank.mobile",
        "com.bankofbaroda.mconnect",
        "com.Version1", // PNB One
        "com.canarabank.mobility",
        "com.unionbank.ecommerce.mobile.android",
        "com.indusind.indusmobile",
        "com.rblbank.mobank",
        "com.idfcfirstbank.optimus",
        "com.federalbank.fedmobile",
        "in.co.bankofindia.boimobile",
        "com.fss.unobmp",
        "com.enstage.wibmo.hdfc"
    )

    private val PROTECTED_KEYWORDS = Regex(
        "paisa|paytm|phonepe|bharatpe|payzapp|npci\\.upi|yono|imobile|netbanking|mobank|bhim",
        RegexOption.IGNORE_CASE
    )

    fun isProtected(packageName: String?): Boolean {
        if (packageName.isNullOrBlank()) return false
        if (packageName in PROTECTED_PACKAGES) return true
        return PROTECTED_KEYWORDS.containsMatchIn(packageName)
    }
}

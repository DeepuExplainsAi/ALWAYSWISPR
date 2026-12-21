/*
 * Wispr by Deepu Gupta
 * Copyright 2026 Deepu Gupta
 * Licensed under the Apache License, Version 2.0 (see LICENSE).
 * SPDX-License-Identifier: Apache-2.0
 */
package com.deepugupta.wispr

import java.util.concurrent.ConcurrentHashMap

/**
 * Rate-limit cooldown manager:
 * Tracks per-model rate-limit cooldowns so subsequent requests skip a rate-limited
 * model immediately and route to a healthy fallback model instead of stalling.
 */
object CooldownManager {
    private const val DAILY_THRESHOLD_MS = 3_600_000L
    private const val DEFAULT_REPROBE_MS = 60_000L
    const val MAX_COOLDOWN_MS = 24L * 3_600_000L

    private val memoryCooldowns = ConcurrentHashMap<String, Long>()

    fun isInCooldown(model: String, nowMs: Long = System.currentTimeMillis()): Boolean {
        val until = memoryCooldowns[model] ?: return false
        if (nowMs < until) return true
        memoryCooldowns.remove(model)
        return false
    }

    fun setCooldown(model: String, retryAfterMs: Long, isDaily: Boolean = false, nowMs: Long = System.currentTimeMillis()) {
        val safeMs = (if (retryAfterMs > 0) retryAfterMs else DEFAULT_REPROBE_MS).coerceAtMost(MAX_COOLDOWN_MS)
        val effectiveMs = if (isDaily && safeMs < DAILY_THRESHOLD_MS) safeMs else safeMs
        memoryCooldowns[model] = nowMs + effectiveMs
    }

    fun clear(model: String? = null) {
        if (model == null) memoryCooldowns.clear() else memoryCooldowns.remove(model)
    }

    /**
     * Filters a model fallback chain to prefer models not currently in cooldown.
     * If all models are in cooldown, returns the original chain so the caller can still attempt/report.
     */
    fun preferHealthy(chain: List<String>, nowMs: Long = System.currentTimeMillis()): List<String> {
        val healthy = chain.filter { !isInCooldown(it, nowMs) }
        return healthy.ifEmpty { chain }
    }

    /**
     * Parses Groq rate-limit headers in priority order:
     * 1) x-ratelimit-remaining-requests <= 0 + x-ratelimit-reset-requests (daily RPD)
     * 2) retry-after
     * 3) x-ratelimit-reset-tokens (per-minute TPM)
     * 4) fallback 60s reprobe
     */
    fun parseRateLimit(
        remainingRequests: String?,
        resetRequests: String?,
        retryAfter: String?,
        resetTokens: String?
    ): Pair<Long, Boolean> {
        val rem = remainingRequests?.trim()?.toDoubleOrNull()
        if (rem != null && rem <= 0.0) {
            val dailyMs = parseDurationMs(resetRequests)
            if (dailyMs != null && dailyMs > 0) return dailyMs.coerceAtMost(MAX_COOLDOWN_MS) to true
        }
        parseDurationMs(retryAfter)?.takeIf { it > 0 }?.let { return it.coerceAtMost(MAX_COOLDOWN_MS) to false }
        parseDurationMs(resetTokens)?.takeIf { it > 0 }?.let { return it.coerceAtMost(MAX_COOLDOWN_MS) to false }
        return DEFAULT_REPROBE_MS to false
    }

    fun parseDurationMs(v: String?): Long? {
        if (v.isNullOrBlank()) return null
        val t = v.trim()
        t.toDoubleOrNull()?.let { d ->
            if (!d.isFinite() || d < 0) return null
            return (d * 1000.0).toLong().coerceAtMost(MAX_COOLDOWN_MS)
        }
        val matches = Regex("([0-9.]+)(ms|h|m|s)").findAll(t).toList()
        if (matches.isEmpty()) return null
        var ms = 0.0
        for (m in matches) {
            val n = m.groupValues[1].toDoubleOrNull() ?: return null
            if (!n.isFinite() || n < 0) return null
            ms += when (m.groupValues[2]) {
                "ms" -> n
                "s" -> n * 1000.0
                "m" -> n * 60_000.0
                else -> n * 3_600_000.0
            }
        }
        return ms.toLong().coerceAtMost(MAX_COOLDOWN_MS)
    }
}

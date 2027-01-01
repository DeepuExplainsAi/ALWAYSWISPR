// Rate-limit cooldown manager (mirrors CooldownManager.kt).
// Wispr by Deepu Gupta. SPDX-License-Identifier: Apache-2.0

const DEFAULT_REPROBE_MS = 60_000;
const MAX_COOLDOWN_MS = 24 * 3_600_000;

const memoryCooldowns = new Map();

function isInCooldown(model, nowMs = Date.now()) {
  const until = memoryCooldowns.get(model);
  if (!until) return false;
  if (nowMs < until) return true;
  memoryCooldowns.delete(model);
  return false;
}

function setCooldown(model, retryAfterMs, isDaily = false, nowMs = Date.now()) {
  const base = retryAfterMs > 0 ? retryAfterMs : DEFAULT_REPROBE_MS;
  const safeMs = Math.min(base, MAX_COOLDOWN_MS);
  memoryCooldowns.set(model, nowMs + safeMs);
  return { model, until: nowMs + safeMs, isDaily };
}

function clear(model = null) {
  if (model == null) memoryCooldowns.clear();
  else memoryCooldowns.delete(model);
}

function preferHealthy(chain, nowMs = Date.now()) {
  const healthy = chain.filter((m) => !isInCooldown(m, nowMs));
  return healthy.length ? healthy : chain;
}

function parseDurationMs(v) {
  if (v == null || !String(v).trim()) return null;
  const t = String(v).trim();
  const n = Number(t);
  if (Number.isFinite(n) && n >= 0) {
    return Math.min(Math.round(n * 1000), MAX_COOLDOWN_MS);
  }
  const matches = [...t.matchAll(/([0-9.]+)(ms|h|m|s)/g)];
  if (!matches.length) return null;
  let ms = 0;
  for (const [, num, unit] of matches) {
    const x = parseFloat(num);
    if (!Number.isFinite(x) || x < 0) return null;
    ms += unit === "ms" ? x : unit === "s" ? x * 1000 : unit === "m" ? x * 60_000 : x * 3_600_000;
  }
  return Math.min(Math.round(ms), MAX_COOLDOWN_MS);
}

function parseRateLimit(headers) {
  const get = (k) => (headers && typeof headers.get === "function" ? headers.get(k) : headers?.[k] ?? headers?.[k.toLowerCase()]);
  const rem = Number(get("x-ratelimit-remaining-requests"));
  if (Number.isFinite(rem) && rem <= 0) {
    const dailyMs = parseDurationMs(get("x-ratelimit-reset-requests"));
    if (dailyMs && dailyMs > 0) return { ms: dailyMs, isDaily: true };
  }
  const retryMs = parseDurationMs(get("retry-after"));
  if (retryMs && retryMs > 0) return { ms: retryMs, isDaily: false };
  const tpmMs = parseDurationMs(get("x-ratelimit-reset-tokens"));
  if (tpmMs && tpmMs > 0) return { ms: tpmMs, isDaily: false };
  return { ms: DEFAULT_REPROBE_MS, isDaily: false };
}

/** [cooldown id, model, key]: each model on the main key, then on the backup one, which has its own limit if it is another account. */
function routes(st, key, models) {
  const k2 = st.str("key2");
  const backup = k2 && k2 !== key && !st.str("baseUrl") ? k2 : null;
  const all = new Map(models.flatMap((m) => [[m, [m, m, key]], ...(backup ? [[`${m}#backup`, [`${m}#backup`, m, backup]]] : [])]));
  return preferHealthy([...all.keys()]).map((id) => all.get(id));
}

module.exports = { routes,
  MAX_COOLDOWN_MS,
  isInCooldown,
  setCooldown,
  clear,
  preferHealthy,
  parseDurationMs,
  parseRateLimit,
};

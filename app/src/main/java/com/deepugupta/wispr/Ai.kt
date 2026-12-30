// Wispr by Deepu Gupta. Copyright 2026 Deepu Gupta. SPDX-License-Identifier: Apache-2.0
package com.deepugupta.wispr

import android.util.Base64
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * AI chat providers, tried in order: ChatGPT plan, OpenRouter, any OpenAI-compatible server, then Groq.
 * ChatGPT signs in the way OpenAI's open-source Codex CLI does, which works on every plan, Free included.
 * (OpenAI's newer "Sign in with ChatGPT" for apps refuses many accounts.) Unofficial for other apps.
 */
object Ai {
    private const val AUTH = "https://auth.openai.com/oauth/"
    private const val CODEX = "https://chatgpt.com/backend-api/codex/"
    private const val CLIENT = "app_EMoamEEZ73f0CkXaXp7hrann"
    private const val PORT = 1455 // the only return address OpenAI accepts for this client
    private const val OPENROUTER = "https://openrouter.ai/api/v1/"
    const val ROUTER_MODEL = "openrouter/auto"

    private val http = OkHttpClient.Builder().connectTimeout(20, TimeUnit.SECONDS).readTimeout(120, TimeUnit.SECONDS).build()

    fun signedIn(st: Store) = "\"account\"" in st.str("gpt")
    fun signOut(st: Store) = st.put("gpt", "")

    /** One provider's request, or null when it is not set up. */
    private fun ask(st: Store, id: String, msgs: JSONArray, search: Boolean): (() -> String)? = when (id) {
        "gpt" -> if (signedIn(st)) ({ chatGpt(st, msgs, search) }) else null
        "or" -> st.str("orKey").takeIf { it.isNotEmpty() }?.let { key -> {
            val model = st.str("orModel").ifBlank { ROUTER_MODEL }
            Groq.plain(key, if (search) "$model:online" else model, msgs, OPENROUTER)
        } }
        // a plain OpenAI-compatible server has no web search to offer
        "cx" -> st.str("cxUrl").takeIf { it.isNotEmpty() && !search }?.let { url -> { Groq.plain(st.str("cxKey"), st.str("cxModel"), msgs, url) } }
        else -> null
    }

    /** Is there anyone but Groq to ask? Picking Groq yourself counts. */
    fun connected(st: Store) = st.str("aiProvider") == "groq" || listOf("gpt", "or", "cx").any { ask(st, it, JSONArray(), false) != null }

    /** The chosen provider answers first, the other set-up ones are the fallback, Groq is last. */
    fun chat(st: Store, msgs: JSONArray, search: Boolean, groq: () -> String): String {
        val chosen = st.str("aiProvider")
        val ids = if (chosen == "groq") emptyList() else (listOf(chosen, "gpt", "or", "cx")).distinct()
        var first: GroqError? = null
        for (id in ids) {
            val call = ask(st, id, msgs, search) ?: continue
            try { return call() } catch (e: Exception) { // any failure moves on
                if (first == null) first = e as? GroqError ?: GroqError("AI provider failed (${e.javaClass.simpleName}).", false)
            }
        }
        val name = mapOf("gpt" to "ChatGPT", "or" to "OpenRouter", "cx" to "Your provider")[chosen]
        if (first == null && name != null && ask(st, chosen, msgs, false) == null) first = GroqError("$name is not connected. Tap ⚙ to connect it.", false)
        return try { groq() } catch (e: GroqError) { throw if (e.retryable) e else first ?: e }
    }

    /** "Test connection": asks only that provider, so the answer proves it works. */
    fun test(st: Store, id: String): String {
        val msgs = JSONArray().put(JSONObject().put("role", "user").put("content", "Reply with the single word OK."))
        val call = if (id == "groq") {
            if (st.apiKey.isBlank()) null else ({ Groq.plain(st.apiKey, st.str("chatModel"), msgs, Groq.DEFAULT_BASE) })
        } else ask(st, id, msgs, false)
        return (call ?: throw GroqError("Not connected yet.", false))()
    }

    /** What the provider offers right now, for the model picker. */
    fun models(st: Store, id: String): List<String> {
        fun get(url: String, key: String) = JSONObject(send(Request.Builder().url(url)
            .apply { if (key.isNotEmpty()) header("Authorization", "Bearer $key") }.build()))
        fun ids(o: JSONObject) = o.getJSONArray("data").let { a -> List(a.length()) { a.getJSONObject(it).getString("id") } }.sorted()
        return when {
            id == "gpt" && signedIn(st) -> {
                val a = JSONObject(send(codex(st, "models?client_version=0.180.0").build())).getJSONArray("models")
                List(a.length()) { a.getJSONObject(it) }.filter { it.optString("visibility") == "list" }.map { it.getString("slug") }
            }
            id == "or" -> get(OPENROUTER + "models", "").getJSONArray("data").let { a -> List(a.length()) { a.getJSONObject(it) } }
                // free ones first
                .sortedWith(compareBy({ m -> m.optJSONObject("pricing")?.let { it.optString("prompt") != "0" || it.optString("completion") != "0" } ?: true }, { it.getString("id") }))
                .map { it.getString("id") }
            id == "cx" && st.str("cxUrl").isNotEmpty() -> ids(get(st.str("cxUrl").trimEnd('/') + "/models", st.str("cxKey"))).sortedBy { !it.endsWith(":free") }
            id == "groq" && st.apiKey.isNotBlank() -> ids(get(Groq.DEFAULT_BASE.trimEnd('/') + "/models", st.apiKey)).filter { "whisper" !in it && "tts" !in it && "guard" !in it }
            else -> emptyList()
        }
    }

    private fun random() = b64(ByteArray(32).also { SecureRandom().nextBytes(it) })
    private fun b64(b: ByteArray) = Base64.encodeToString(b, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    /** Opens the provider's sign-in page and waits (5 minutes at most) for the browser to come back to this phone. */
    fun signIn(st: Store, id: String, pkg: String, open: (String) -> Unit) {
        val state = random(); val verifier = random()
        ServerSocket(if (id == "or") 0 else PORT, 4, InetAddress.getByName("127.0.0.1")).use { server ->
            server.soTimeout = 300_000
            val pending = JSONObject().put("id", id).put("state", state).put("verifier", verifier)
            val url = if (id == "or") {
                val back = "http://localhost:${server.localPort}/auth/callback/$state"
                "https://openrouter.ai/auth?callback_url=${enc(back)}&code_challenge=${challenge(verifier)}&code_challenge_method=S256"
            } else {
                val query = linkedMapOf(
                    "response_type" to "code", "client_id" to CLIENT, "redirect_uri" to "http://localhost:$PORT/auth/callback",
                    "scope" to "openid profile email offline_access", "code_challenge" to challenge(verifier),
                    "code_challenge_method" to "S256", "state" to state, "id_token_add_organizations" to "true",
                    "codex_cli_simplified_flow" to "true", "originator" to "wispr"
                )
                AUTH + "authorize?" + query.entries.joinToString("&") { "${it.key}=${enc(it.value)}" }
            }
            st.put("aiPending", pending.toString())
            open(url)
            val path = callback(server, state, pkg)
            if (st.str("aiPending").isNotEmpty()) finish(st, path)
        }
    }

    private fun challenge(verifier: String) = b64(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray()))

    private fun query(address: String) = address.substringAfter('?', "").split('&').filter { '=' in it }
        .associate { it.substringBefore('=') to URLDecoder.decode(it.substringAfter('='), "UTF-8") }

    /** Turns the address the browser came back to into a saved account. */
    @Synchronized fun finish(st: Store, address: String) {
        val saved = st.str("aiPending")
        if (saved.isEmpty()) throw GroqError("Tap Connect first.", false)
        val p = JSONObject(saved)
        val got = query(address)
        val state = p.getString("state")
        val code = got["code"]
        if (p.getString("id") == "or") {
            if (code == null || state !in address) throw GroqError("This address is not from this sign-in.", false)
            val body = JSONObject().put("code", code).put("code_verifier", p.getString("verifier")).put("code_challenge_method", "S256")
            awaitNetwork(OPENROUTER)
            val reply = run { send(Request.Builder().url(OPENROUTER + "auth/keys")
                .post(body.toString().toRequestBody("application/json".toMediaType())).build()) }
            st.put("orKey", JSONObject(reply).getString("key"))
            st.put("aiProvider", "or")
        } else {
            if (got["state"] != state) throw GroqError("This address is not from this sign-in.", false)
            if (code == null) throw GroqError("ChatGPT said: ${got["error"] ?: "sign-in not allowed"}", false)
            awaitNetwork(AUTH)
            val token = token(mapOf("grant_type" to "authorization_code", "client_id" to CLIENT, "code" to code,
                "code_verifier" to p.getString("verifier"), "redirect_uri" to "http://localhost:$PORT/auth/callback"))
            // the ID token comes straight from OpenAI over TLS
            val claims = JSONObject(String(Base64.decode(token.getString("id_token").split('.')[1], Base64.URL_SAFE)))
            val account = claims.optJSONObject("https://api.openai.com/auth")?.optString("chatgpt_account_id").orEmpty()
            if (account.isEmpty()) throw GroqError("ChatGPT did not return an account. Try again.", false)
            save(st, token, account)
            st.put("aiProvider", "gpt")
        }
        st.put("aiPending", "")
    }

    /** Android can hold back a background app's network while the browser is in front: wait for it. */
    private fun awaitNetwork(url: String) {
        repeat(30) {
            try { http.newCall(Request.Builder().url(url).head().build()).execute().close(); return } catch (e: IOException) { Thread.sleep(2000) }
        }
    }

    private fun callback(server: ServerSocket, state: String, pkg: String): String {
        while (true) server.accept().use { socket ->
            socket.soTimeout = 10_000
            // browsers open spare connections that send nothing
            val path = runCatching { socket.getInputStream().bufferedReader().readLine() }.getOrNull()?.split(' ')?.getOrNull(1).orEmpty()
            val ok = path.startsWith("/auth/callback") && state in path
            val page = if (!ok) "Not found." else "<!doctype html><meta name=viewport content='width=device-width'>" +
                "<body style='font:20px sans-serif;text-align:center;padding:64px 24px'><p>Signed in.</p>" +
                "<a style='display:inline-block;padding:16px 32px;background:#111;color:#fff;border-radius:12px;text-decoration:none' " +
                "href='intent://back#Intent;scheme=wispr;package=$pkg;end'>Return to Wispr</a>"
            socket.getOutputStream().write("HTTP/1.1 ${if (ok) "200 OK" else "404 Not Found"}\r\nContent-Type: text/html; charset=utf-8\r\nConnection: close\r\n\r\n$page".toByteArray())
            if (ok) return path
        }
    }

    private fun send(req: Request): String = try {
        http.newCall(req).execute().use { r ->
            val body = r.body.string()
            if (!r.isSuccessful) throw GroqError("Sign-in or AI error ${r.code}: ${body.take(200)}", false, code = r.code)
            body
        }
    } catch (e: IOException) {
        throw GroqError("Couldn't reach the AI server. Check your internet.", true)
    }

    private fun token(form: Map<String, String>): JSONObject {
        val body = FormBody.Builder().apply { form.forEach { add(it.key, it.value) } }.build()
        return JSONObject(send(Request.Builder().url(AUTH + "oauth/token").post(body).build()))
    }

    private fun save(st: Store, token: JSONObject, account: String, refresh: String = "") = st.put("gpt", JSONObject()
        .put("access", token.getString("access_token"))
        .put("refresh", token.optString("refresh_token", refresh))
        .put("account", account)
        .put("until", System.currentTimeMillis() + (token.optLong("expires_in", 3600) - 60) * 1000).toString())

    /** Refresh tokens rotate, so only one refresh at a time. */
    @Synchronized private fun session(st: Store): JSONObject {
        val t = JSONObject(st.str("gpt"))
        if (System.currentTimeMillis() < t.getLong("until")) return t
        save(st, token(mapOf("grant_type" to "refresh_token", "client_id" to CLIENT, "refresh_token" to t.getString("refresh"))),
            t.getString("account"), t.getString("refresh"))
        return JSONObject(st.str("gpt"))
    }

    private fun codex(st: Store, path: String) = session(st).let { s ->
        Request.Builder().url(CODEX + path).header("Authorization", "Bearer ${s.getString("access")}")
            .header("chatgpt-account-id", s.getString("account")).header("originator", "wispr")
            .header("OpenAI-Beta", "responses=experimental")
    }

    private fun chatGpt(st: Store, msgs: JSONArray, search: Boolean): String {
        val all = List(msgs.length()) { msgs.getJSONObject(it) }
        val input = all.filter { it.getString("role") != "system" }.map {
            val type = if (it.getString("role") == "assistant") "output_text" else "input_text"
            JSONObject().put("type", "message").put("role", it.getString("role"))
                .put("content", JSONArray().put(JSONObject().put("type", type).put("text", it.getString("content"))))
        }
        // no pick: the first model this account is offered
        val model = st.str("gptModel").ifBlank { models(st, "gpt").firstOrNull() ?: throw GroqError("ChatGPT offers this account no model.", false) }
        val body = JSONObject().put("model", model)
            .put("instructions", all.filter { it.getString("role") == "system" }.joinToString("\n") { it.getString("content") }
                .ifBlank { "You are a helpful assistant." })
            .put("input", JSONArray(input)).put("store", false).put("stream", true)
        if (search) body.put("tools", JSONArray().put(JSONObject().put("type", "web_search")))
        return read(send(codex(st, "responses").post(body.toString().toRequestBody("application/json".toMediaType())).build()))
    }

    /** The text of a finished response stream. A stream that did not complete is a failure. */
    fun read(stream: String): String {
        val out = StringBuilder()
        var done = false
        for (line in stream.lineSequence().filter { it.startsWith("data:") }) {
            val e = runCatching { JSONObject(line.substring(5).trim()) }.getOrNull() ?: continue
            when (e.optString("type")) {
                "response.output_text.delta" -> out.append(e.optString("delta"))
                "response.completed" -> done = true
                "response.failed", "response.incomplete", "error" -> throw GroqError("ChatGPT could not finish (plan limit reached?).", false)
            }
        }
        if (!done || out.isBlank()) throw GroqError("ChatGPT sent no answer.", true)
        return out.toString().trim()
    }
}

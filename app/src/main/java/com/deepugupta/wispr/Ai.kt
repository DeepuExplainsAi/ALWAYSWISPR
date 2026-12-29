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
 * ChatGPT uses OpenAI's "Sign in with ChatGPT" flow for open-source apps:
 * https://developers.openai.com/siwc/token-sharing-open-source
 */
object Ai {
    private const val AUTH = "https://auth.openai.com/api/accounts/"
    private const val API = "https://api.openai.com/v1"
    private const val OPENROUTER = "https://openrouter.ai/api/v1/"
    const val GPT_MODEL = "gpt-6-luna"
    const val ROUTER_MODEL = "openrouter/auto"

    private val http = OkHttpClient.Builder().connectTimeout(20, TimeUnit.SECONDS).readTimeout(120, TimeUnit.SECONDS).build()

    fun signedIn(st: Store) = st.str("gpt").isNotEmpty()
    fun signOut(st: Store) = st.put("gpt", "")

    /** The first provider that answers wins. [groq] is the built-in last resort. */
    fun chat(st: Store, msgs: JSONArray, search: Boolean, groq: () -> String): String {
        val providers = buildList<() -> String> {
            if (signedIn(st)) add { chatGpt(st, msgs, search) }
            val router = st.str("orKey")
            if (router.isNotEmpty()) add {
                val model = st.str("orModel").ifBlank { ROUTER_MODEL }
                Groq.plain(router, if (search) "$model:online" else model, msgs, OPENROUTER)
            }
            // a plain OpenAI-compatible server has no web search to offer
            val url = st.str("cxUrl")
            if (url.isNotEmpty() && !search) add { Groq.plain(st.str("cxKey"), st.str("cxModel"), msgs, url) }
        }
        var first: GroqError? = null
        for (ask in providers) try { return ask() } catch (e: Exception) { // any failure moves on
            if (first == null) first = e as? GroqError ?: GroqError("AI provider failed (${e.javaClass.simpleName}).", false)
        }
        return try { groq() } catch (e: GroqError) { throw if (e.retryable) e else first ?: e }
    }

    private fun random() = b64(ByteArray(32).also { SecureRandom().nextBytes(it) })
    private fun b64(b: ByteArray) = Base64.encodeToString(b, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    private fun challenge(verifier: String) = b64(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray()))

    private fun listen() = ServerSocket(0, 4, InetAddress.getByName("127.0.0.1")).apply { soTimeout = 300_000 }

    /** OpenRouter's one-tap connect (OAuth PKCE): it hands this phone its own API key, nothing to copy. */
    fun connectRouter(st: Store, open: (String) -> Unit) {
        val state = random(); val verifier = random()
        listen().use { server ->
            val back = "http://localhost:${server.localPort}/auth/callback/$state"
            open("https://openrouter.ai/auth?callback_url=${enc(back)}&code_challenge=${challenge(verifier)}&code_challenge_method=S256")
            val code = callback(server) { path, _ -> path.startsWith("/auth/callback/$state") }["code"]
                ?: throw GroqError("OpenRouter was not connected.", false)
            val body = JSONObject().put("code", code).put("code_verifier", verifier).put("code_challenge_method", "S256")
            val reply = send(Request.Builder().url(OPENROUTER + "auth/keys")
                .post(body.toString().toRequestBody("application/json".toMediaType())).build())
            st.put("orKey", JSONObject(reply).getString("key"))
        }
    }

    /** Blocks until the browser comes back to this phone (5 minutes at most). [open] shows the sign-in page. */
    fun signIn(st: Store, open: (String) -> Unit) {
        val host = st.str("gptHost").ifEmpty { "urn:uuid:${UUID.randomUUID()}".also { st.put("gptHost", it) } }
        val known = st.str("gptClient")
        val state = random(); val nonce = random(); val verifier = random()
        listen().use { server ->
            val redirect = "http://127.0.0.1:${server.localPort}/auth/callback"
            val query = linkedMapOf(
                "client_id" to known.ifEmpty { "dynamic_agent_client" }, "ext_agent_host_id" to host,
                "response_type" to "code", "redirect_uri" to redirect,
                "scope" to "openid profile email offline_access resource.invoke chatgpt.tokens.use.direct",
                "resource" to API, "state" to state, "nonce" to nonce, "code_challenge_method" to "S256",
                "code_challenge" to challenge(verifier)
            )
            if (known.isEmpty()) query["agent_name_hint"] = "Wispr"
            open(AUTH + "authorize?" + query.entries.joinToString("&") { "${it.key}=${enc(it.value)}" })
            val got = callback(server) { path, got -> path.startsWith("/auth/callback") && got["state"] == state }
            val client = known.ifEmpty { got["client_id"].orEmpty() }
            val code = got["code"]
            if (code == null || client.isEmpty()) throw GroqError("ChatGPT sign-in was not allowed.", false)
            val token = token(mapOf("grant_type" to "authorization_code", "client_id" to client, "code" to code,
                "code_verifier" to verifier, "redirect_uri" to redirect, "resource" to API))
            // the ID token comes straight from OpenAI over TLS; check it was made for this sign-in
            val id = JSONObject(String(Base64.decode(token.getString("id_token").split('.')[1], Base64.URL_SAFE)))
            if (id.optString("nonce") != nonce || id.optString("iss") != "https://auth.openai.com" || !id.optString("aud").contains(client))
                throw GroqError("ChatGPT sign-in could not be verified.", false)
            if ("chatgpt.tokens.use.direct" !in token.optString("scope"))
                throw GroqError("ChatGPT plan use was not allowed for Wispr.", false)
            st.put("gptClient", client)
            save(st, token)
        }
    }

    private fun callback(server: ServerSocket, ours: (String, Map<String, String>) -> Boolean): Map<String, String> {
        while (true) server.accept().use { socket ->
            socket.soTimeout = 10_000
            // browsers open spare connections that send nothing
            val path = runCatching { socket.getInputStream().bufferedReader().readLine() }.getOrNull()?.split(' ')?.getOrNull(1).orEmpty()
            val got = path.substringAfter('?', "").split('&').filter { '=' in it }
                .associate { it.substringBefore('=') to URLDecoder.decode(it.substringAfter('='), "UTF-8") }
            val ok = ours(path, got)
            val page = if (ok) "Done. Go back to Wispr." else "Not found."
            socket.getOutputStream().write("HTTP/1.1 ${if (ok) "200 OK" else "404 Not Found"}\r\nContent-Type: text/plain\r\nConnection: close\r\n\r\n$page".toByteArray())
            if (ok) return got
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

    private fun save(st: Store, token: JSONObject, refresh: String = "") = st.put("gpt", JSONObject()
        .put("access", token.getString("access_token"))
        .put("refresh", token.optString("refresh_token", refresh))
        .put("until", System.currentTimeMillis() + (token.optLong("expires_in", 3600) - 60) * 1000).toString())

    /** Refresh tokens rotate, so only one refresh at a time. */
    @Synchronized private fun access(st: Store): String {
        val t = JSONObject(st.str("gpt"))
        if (System.currentTimeMillis() < t.getLong("until")) return t.getString("access")
        val new = token(mapOf("grant_type" to "refresh_token", "client_id" to st.str("gptClient"),
            "refresh_token" to t.getString("refresh"), "resource" to API))
        save(st, new, t.getString("refresh"))
        return new.getString("access_token")
    }

    private fun chatGpt(st: Store, msgs: JSONArray, search: Boolean): String {
        val all = List(msgs.length()) { msgs.getJSONObject(it) }
        val body = JSONObject().put("model", st.str("gptModel").ifBlank { GPT_MODEL })
            .put("instructions", all.filter { it.getString("role") == "system" }.joinToString("\n") { it.getString("content") })
            .put("input", JSONArray(all.filter { it.getString("role") != "system" }))
            .put("store", false).put("stream", true)
        if (search) body.put("tools", JSONArray().put(JSONObject().put("type", "web_search"))).put("tool_choice", "required")
        return read(send(Request.Builder().url("$API/responses").header("Authorization", "Bearer ${access(st)}")
            .post(body.toString().toRequestBody("application/json".toMediaType())).build()))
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

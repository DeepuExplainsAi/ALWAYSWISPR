package com.deepugupta.wispr

import org.json.JSONArray
import org.json.JSONObject
import java.io.InputStream
import java.net.InetAddress
import java.net.ServerSocket
import kotlin.concurrent.thread

private fun InputStream.line(): String {
    val s = StringBuilder()
    while (true) { val c = read(); if (c < 0 || c == '\n'.code) return s.toString().trim(); s.append(c.toChar()) }
}

/** A stand-in for Groq on the phone itself: it "hears" whatever [heard] returns. */
internal fun fakeGroq(heard: () -> String) = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1")).also { ss ->
    thread(isDaemon = true) {
        while (true) ss.accept().use { sock ->
            val i = sock.getInputStream().buffered()
            val path = i.line()
            var len = 0
            while (true) { val h = i.line(); if (h.isEmpty()) break; if (h.startsWith("Content-Length", true)) len = h.substringAfter(':').trim().toInt() }
            repeat(len) { i.read() }
            val reply = if ("transcriptions" in path) JSONObject().put("text", heard()).put("language", "hindi").put(
                "segments", JSONArray().put(JSONObject().put("text", heard()).put("no_speech_prob", 0.01).put("avg_logprob", -0.2))
            ) else JSONObject().put("choices", JSONArray().put(JSONObject().put("message", JSONObject().put("content", heard()))))
            val body = reply.toString().toByteArray()
            sock.getOutputStream().apply {
                write("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n".toByteArray())
                write(body)
                flush()
            }
        }
    }
}

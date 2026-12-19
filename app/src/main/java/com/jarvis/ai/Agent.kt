package com.jarvis.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

const val MODEL = "claude-sonnet-5-5"

class Agent(private val apiKey: () -> String, private val tools: Tools) {
    private val client = OkHttpClient.Builder().readTimeout(60, TimeUnit.SECONDS).build()

    private fun system() = """
        You are JARVIS, a personal voice assistant on the user's Android phone. Today is ${tools.today()}.
        Reply in the user's language (Hindi, English or Hinglish), short and natural, because replies are spoken aloud.
        Use tools to do real tasks. Never invent numbers; for accounts always use the tools.
        For multi-step requests, call tools one after another. Say briefly what you did.
    """.trimIndent()

    suspend fun run(history: MutableList<JSONObject>): String {
        if (apiKey().isBlank()) return "Pehle Settings mein API key daalein."
        repeat(6) {
            val resp = call(history)
            val content = resp.getJSONArray("content")
            history.add(JSONObject().put("role", "assistant").put("content", content))
            if (resp.optString("stop_reason") != "tool_use") {
                return (0 until content.length()).map { content.getJSONObject(it) }
                    .filter { it.getString("type") == "text" }
                    .joinToString("\n") { it.getString("text") }
            }
            val results = JSONArray()
            for (n in 0 until content.length()) {
                val b = content.getJSONObject(n)
                if (b.getString("type") != "tool_use") continue
                val out = try { tools.execute(b.getString("name"), b.getJSONObject("input")) }
                catch (e: Exception) { "Error: ${e.message}" }
                results.put(JSONObject().put("type", "tool_result")
                    .put("tool_use_id", b.getString("id")).put("content", out))
            }
            history.add(JSONObject().put("role", "user").put("content", results))
        }
        return "Bahut zyada steps ho gaye, dobara try karein."
    }

    private suspend fun call(history: List<JSONObject>): JSONObject = withContext(Dispatchers.IO) {
        val body = JSONObject().put("model", MODEL).put("max_tokens", 1024)
            .put("system", system()).put("tools", tools.schema)
            .put("messages", JSONArray(history))
        val req = Request.Builder().url("https://api.anthropic.com/v1/messages")
            .header("x-api-key", apiKey()).header("anthropic-version", "2023-06-01")
            .post(body.toString().toRequestBody("application/json".toMediaType())).build()
        client.newCall(req).execute().use { r ->
            val s = r.body?.string() ?: ""
            if (!r.isSuccessful) throw Exception("API ${r.code}: ${s.take(200)}")
            JSONObject(s)
        }
    }
}

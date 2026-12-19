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

const val MODEL = "gemini-4-hydrogen"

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
            val cand = resp.optJSONArray("candidates")?.optJSONObject(0)
                ?: return "Jawab nahi mil paya (safety filter ya khaali reply)."
            val parts = cand.optJSONObject("content")?.optJSONArray("parts") ?: JSONArray()
            val content = JSONArray()
            for (i in 0 until parts.length()) {
                val p = parts.getJSONObject(i)
                if (p.has("functionCall")) {
                    val fc = p.getJSONObject("functionCall")
                    val b = JSONObject().put("type", "tool_use")
                        .put("name", fc.getString("name"))
                        .put("input", fc.optJSONObject("args") ?: JSONObject())
                    if (p.has("thoughtSignature")) b.put("sig", p.getString("thoughtSignature"))
                    content.put(b)
                } else if (p.has("text") && !p.optBoolean("thought", false)) {
                    val b = JSONObject().put("type", "text").put("text", p.getString("text"))
                    if (p.has("thoughtSignature")) b.put("sig", p.getString("thoughtSignature"))
                    content.put(b)
                }
            }
            if (content.length() == 0) return "Jawab nahi mil paya, dobara try karein."
            history.add(JSONObject().put("role", "assistant").put("content", content))
            val blocks = (0 until content.length()).map { content.getJSONObject(it) }
            if (blocks.none { it.getString("type") == "tool_use" }) {
                return blocks.filter { it.getString("type") == "text" }
                    .joinToString("\n") { it.getString("text") }
            }
            val results = JSONArray()
            for (b in blocks) {
                if (b.getString("type") != "tool_use") continue
                val out = try { tools.execute(b.getString("name"), b.getJSONObject("input")) }
                catch (e: Exception) { "Error: ${e.message}" }
                results.put(JSONObject().put("type", "tool_result")
                    .put("name", b.getString("name")).put("content", out))
            }
            history.add(JSONObject().put("role", "user").put("content", results))
        }
        return "Bahut zyada steps ho gaye, dobara try karein."
    }

    private fun withSig(p: JSONObject, b: JSONObject): JSONObject {
        if (b.has("sig")) p.put("thoughtSignature", b.getString("sig"))
        return p
    }

    private fun clean(o: JSONObject): JSONObject {
        val r = JSONObject()
        for (k in o.keys()) {
            if (k == "additionalProperties" || k == "\$schema") continue
            val v = o.get(k)
            r.put(k, if (v is JSONObject) clean(v) else v)
        }
        return r
    }

    private suspend fun call(history: List<JSONObject>): JSONObject = withContext(Dispatchers.IO) {
        val contents = JSONArray()
        for (m in history) {
            val role = if (m.optString("role") == "assistant") "model" else "user"
            val c = m.opt("content")
            val parts = JSONArray()
            if (c is JSONArray) {
                for (i in 0 until c.length()) {
                    val b = c.getJSONObject(i)
                    when (b.optString("type")) {
                        "text" -> parts.put(withSig(JSONObject().put("text", b.getString("text")), b))
                        "tool_use" -> parts.put(withSig(JSONObject().put("functionCall",
                            JSONObject().put("name", b.getString("name"))
                                .put("args", b.getJSONObject("input"))), b))
                        "tool_result" -> parts.put(JSONObject().put("functionResponse",
                            JSONObject().put("name", b.optString("name"))
                                .put("response", JSONObject().put("result", b.optString("content")))))
                    }
                }
            } else {
                val t = c?.toString() ?: ""
                if (t.isNotBlank()) parts.put(JSONObject().put("text", t))
            }
            if (parts.length() > 0) contents.put(JSONObject().put("role", role).put("parts", parts))
        }

        val decls = JSONArray()
        val schema = JSONArray(tools.schema.toString())
        for (i in 0 until schema.length()) {
            val t = schema.getJSONObject(i)
            val d = JSONObject().put("name", t.getString("name"))
                .put("description", t.optString("description"))
            val ps = t.optJSONObject("input_schema")
            if (ps != null && (ps.optJSONObject("properties")?.length() ?: 0) > 0) {
                d.put("parameters", clean(ps))
            }
            decls.put(d)
        }

        val body = JSONObject()
            .put("systemInstruction", JSONObject().put("parts",
                JSONArray().put(JSONObject().put("text", system()))))
            .put("contents", contents)
            .put("generationConfig", JSONObject().put("maxOutputTokens", 2048))
        if (decls.length() > 0) {
            body.put("tools", JSONArray().put(JSONObject().put("functionDeclarations", decls)))
        }

        val req = Request.Builder()
            .url("https://generativelanguage.googleapis.com/v1beta/models/$MODEL:generateContent")
            .header("x-goog-api-key", apiKey().trim())
            .post(body.toString().toRequestBody("application/json".toMediaType())).build()
        client.newCall(req).execute().use { r ->
            val s = r.body?.string() ?: ""
            if (r.code == 429) throw Exception("Free limit poora ho gaya, thodi der baad try karein.")
            if (!r.isSuccessful) throw Exception("API ${r.code}: ${s.take(200)}")
            JSONObject(s)
        }
    }
}

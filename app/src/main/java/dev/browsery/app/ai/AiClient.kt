package dev.browsery.app.ai

import java.io.IOException
import java.util.concurrent.TimeUnit
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

class AiException(message: String) : Exception(message)

/** Klien API kompatibel OpenAI (POST /chat/completions). Kunci API hanya dikirim sebagai header Authorization. */
class AiClient {
    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    /** Blocking; panggil dari thread latar. [messages] = pasangan (role, content). */
    fun chat(endpoint: String, key: String, model: String, messages: List<Pair<String, String>>): String {
        val arr = JSONArray()
        messages.forEach { (r, c) -> arr.put(JSONObject().put("role", r).put("content", c)) }
        val body = JSONObject().put("model", model).put("temperature", 0.2).put("messages", arr).toString()
        val rb = Request.Builder().url(endpoint).post(body.toRequestBody("application/json".toMediaType()))
        if (key.isNotBlank()) rb.header("Authorization", "Bearer $key")
        var text = ""
        var code = 0
        try {
            http.newCall(rb.build()).execute().use { r ->
                code = r.code
                text = r.body?.string().orEmpty()
            }
        } catch (e: IOException) {
            throw AiException("Koneksi ke server AI gagal (" + e.javaClass.simpleName + "). Periksa internet dan URL.")
        } catch (e: IllegalArgumentException) {
            throw AiException("URL API tidak valid.")
        }
        if (code !in 200..299) {
            var msg = try {
                JSONObject(text).optJSONObject("error")?.optString("message").orEmpty()
            } catch (e: Exception) {
                ""
            }
            if (msg.isBlank()) msg = text.take(200)
            if (key.isNotBlank()) msg = msg.replace(key, "***")
            throw AiException("Server AI menolak (HTTP $code): $msg")
        }
        val content = try {
            JSONObject(text).getJSONArray("choices").getJSONObject(0).getJSONObject("message").get("content")
        } catch (e: Exception) {
            throw AiException("Balasan server tidak dikenali (bukan format OpenAI chat/completions).")
        }
        return (if (content is String) content else content.toString()).trim()
    }
}

package dev.browsery.app.ai

import java.io.IOException
import java.util.concurrent.TimeUnit
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

/** [retryable]: gangguan sementara (jaringan, 429, 5xx). [badRequest]: HTTP 400/422 (mis. parameter tidak dikenal). */
class AiException(message: String, val retryable: Boolean = false, val badRequest: Boolean = false) : Exception(message)

/**
 * Klien API kompatibel OpenAI (POST /chat/completions). Kunci API hanya dikirim sebagai header Authorization.
 * Mode cepat: menambahkan max_tokens dan reasoning_effort=none (mematikan "berpikir" pada model yang mendukung).
 * Bila server menolaknya (HTTP 400/422), permintaan diulang tanpa tambahan itu dan model tersebut diingat.
 * [image] (JPEG base64, opsional) dilampirkan pada pesan user TERAKHIR sebagai image_url.
 */
class AiClient {
    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    private val plain = HashSet<String>()

    /** Blocking; panggil dari thread latar. [messages] = pasangan (role, content). */
    fun chat(endpoint: String, key: String, model: String, messages: List<Pair<String, String>>, image: String? = null): String {
        val id = "$endpoint|$model"
        val fast = id !in plain
        try {
            return call(endpoint, key, model, messages, fast, image)
        } catch (e: AiException) {
            if (fast && e.badRequest) {
                plain.add(id)
                return call(endpoint, key, model, messages, false, image)
            }
            throw e
        }
    }

    private fun call(endpoint: String, key: String, model: String, messages: List<Pair<String, String>>, fast: Boolean, image: String?): String {
        val arr = JSONArray()
        messages.forEachIndexed { idx, (r, c) ->
            val o = JSONObject().put("role", r)
            if (image != null && idx == messages.lastIndex && r == "user") {
                val parts = JSONArray()
                    .put(JSONObject().put("type", "text").put("text", c))
                    .put(JSONObject().put("type", "image_url").put("image_url", JSONObject().put("url", "data:image/jpeg;base64,$image")))
                o.put("content", parts)
            } else {
                o.put("content", c)
            }
            arr.put(o)
        }
        val b = JSONObject().put("model", model).put("temperature", 0.2).put("messages", arr)
        if (fast) b.put("max_tokens", 1600).put("reasoning_effort", "none")
        val rb = Request.Builder().url(endpoint).post(b.toString().toRequestBody("application/json".toMediaType()))
        if (key.isNotBlank()) rb.header("Authorization", "Bearer $key")
        var text = ""
        var code = 0
        try {
            http.newCall(rb.build()).execute().use { r ->
                code = r.code
                text = r.body?.string().orEmpty()
            }
        } catch (e: IOException) {
            throw AiException("Koneksi ke server AI gagal (" + e.javaClass.simpleName + "). Periksa internet dan URL.", retryable = true)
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
            throw AiException(
                "Server AI menolak (HTTP $code): $msg",
                retryable = code == 429 || code >= 500,
                badRequest = code == 400 || code == 422,
            )
        }
        val content = try {
            JSONObject(text).getJSONArray("choices").getJSONObject(0).getJSONObject("message").get("content")
        } catch (e: Exception) {
            throw AiException("Balasan server tidak dikenali (bukan format OpenAI chat/completions).")
        }
        return (if (content is String) content else content.toString()).trim()
    }
}

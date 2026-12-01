package dev.browsery.app.ai

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Pengaturan asisten AI. API key dienkripsi AES-256-GCM dengan kunci Android Keystore (tidak dapat diekspor),
 * tidak pernah ditulis sebagai teks biasa, tidak disinkronkan, tidak masuk Supabase, tidak ikut backup, dan tidak
 * ditampilkan lagi setelah disimpan. Bila Keystore gagal, kunci TIDAK disimpan.
 */
class AiConfigStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("ai", Context.MODE_PRIVATE)

    var enabled by mutableStateOf(prefs.getBoolean("enabled", false))
        private set
    var baseUrl by mutableStateOf(prefs.getString("url", "").orEmpty())
        private set
    var model by mutableStateOf(prefs.getString("model", "").orEmpty())
        private set
    var hasKey by mutableStateOf(prefs.contains("key"))
        private set

    /** Posisi bot sebagai pecahan layar (0..1); negatif = belum pernah digeser. */
    var botX by mutableFloatStateOf(prefs.getFloat("botX", -1f))
        private set
    var botY by mutableFloatStateOf(prefs.getFloat("botY", -1f))
        private set

    fun enable(v: Boolean) {
        enabled = v
        prefs.edit().putBoolean("enabled", v).apply()
    }

    fun saveEndpoint(url: String, modelName: String) {
        baseUrl = url.trim()
        model = modelName.trim()
        prefs.edit().putString("url", baseUrl).putString("model", model).apply()
    }

    /** false bila enkripsi gagal (kunci tidak disimpan). */
    fun saveKey(key: String): Boolean {
        return try {
            val c = Cipher.getInstance(TRANSFORM)
            c.init(Cipher.ENCRYPT_MODE, secretKey())
            val ct = c.doFinal(key.toByteArray(Charsets.UTF_8))
            prefs.edit().putString("key", Base64.encodeToString(c.iv + ct, Base64.NO_WRAP)).apply()
            hasKey = true
            true
        } catch (e: Exception) {
            false
        }
    }

    fun clearKey() {
        prefs.edit().remove("key").apply()
        hasKey = false
    }

    /** Kunci terdekripsi, atau null bila tidak ada/gagal dibaca. Jangan pernah dicatat ke log. */
    fun apiKey(): String? {
        val b64 = prefs.getString("key", null) ?: return null
        return try {
            val raw = Base64.decode(b64, Base64.NO_WRAP)
            if (raw.size <= IV_LEN) return null
            val c = Cipher.getInstance(TRANSFORM)
            c.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, raw.copyOfRange(0, IV_LEN)))
            String(c.doFinal(raw, IV_LEN, raw.size - IV_LEN), Charsets.UTF_8)
        } catch (e: Exception) {
            null
        }
    }

    fun saveBotPos(x: Float, y: Float) {
        botX = x
        botY = y
        prefs.edit().putFloat("botX", x).putFloat("botY", y).apply()
    }

    private fun secretKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return gen.generateKey()
    }

    private companion object {
        const val ALIAS = "browsery_ai_key"
        const val TRANSFORM = "AES/GCM/NoPadding"
        const val IV_LEN = 12
    }
}

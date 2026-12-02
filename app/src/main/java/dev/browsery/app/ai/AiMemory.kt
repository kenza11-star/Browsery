package dev.browsery.app.ai

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray

/**
 * Memori lokal bot: catatan, data formulir, dan opsi (vision, rencana dulu). Disimpan di SharedPreferences
 * perangkat (TIDAK dienkripsi, tidak disinkronkan). Isinya ikut dikirim ke server AI Anda saat dipakai.
 * Sandi, OTP, kartu, dan kunci ditolak.
 */
class AiMemory(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("ai_mem", Context.MODE_PRIVATE)

    val notes = mutableStateListOf<String>()
    val profile = mutableStateMapOf<String, String>()

    var vision by mutableStateOf(prefs.getBoolean("vision", false))
        private set
    var planFirst by mutableStateOf(prefs.getBoolean("plan", false))
        private set

    /** true bila model menolak gambar pada sesi ini (tidak disimpan). */
    var visionBroken = false

    init {
        try {
            val a = JSONArray(prefs.getString("notes", "[]"))
            for (i in 0 until a.length()) notes.add(a.getString(i))
        } catch (e: Exception) {
            // data rusak diabaikan
        }
        MemoryRules.PROFILE_KEYS.forEach { k ->
            val v = prefs.getString("p_$k", null)
            if (!v.isNullOrBlank()) profile[k] = v
        }
    }

    fun updateVision(v: Boolean) {
        vision = v
        visionBroken = false
        prefs.edit().putBoolean("vision", v).apply()
    }

    fun updatePlanFirst(v: Boolean) {
        planFirst = v
        prefs.edit().putBoolean("plan", v).apply()
    }

    private fun saveNotes() {
        val a = JSONArray()
        notes.forEach { a.put(it) }
        prefs.edit().putString("notes", a.toString()).apply()
    }

    fun addNote(t: String): Boolean {
        val s = t.trim()
        if (!MemoryRules.acceptable(s) || notes.contains(s)) return false
        if (notes.size >= MemoryRules.MAX_NOTES) notes.removeAt(0)
        notes.add(s)
        saveNotes()
        return true
    }

    fun removeNote(i: Int) {
        if (i in notes.indices) {
            notes.removeAt(i)
            saveNotes()
        }
    }

    fun clearNotes() {
        notes.clear()
        saveNotes()
    }

    fun putProfile(k: String, v: String) {
        if (k !in MemoryRules.PROFILE_KEYS) return
        val s = v.take(120)
        if (s.isBlank()) {
            profile.remove(k)
            prefs.edit().remove("p_$k").apply()
        } else {
            profile[k] = s
            prefs.edit().putString("p_$k", s).apply()
        }
    }

    fun promptBlock(): String = MemoryRules.block(notes.toList(), profile.toMap())
}

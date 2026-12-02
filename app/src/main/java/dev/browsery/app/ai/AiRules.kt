package dev.browsery.app.ai

/** Rencana langkah dari balasan model (satu baris per langkah, diawali nomor atau tanda -). */
object AgentPlan {
    private val LINE = Regex("^\\s*(?:\\d{1,2}[.)]|[-*•])\\s*(.+)$")

    fun parse(raw: String): List<String> {
        val out = ArrayList<String>()
        for (l in AiProtocol.stripThink(raw).lines()) {
            val m = LINE.find(l) ?: continue
            val t = m.groupValues[1].trim().take(140)
            if (t.isNotEmpty()) out.add(t)
            if (out.size >= 7) break
        }
        return out
    }
}

/** Aturan memori lokal: tidak menyimpan data rahasia (sandi, OTP, kartu, kunci). */
object MemoryRules {
    const val MAX_NOTES = 30
    const val MAX_LEN = 160
    val PROFILE_KEYS: List<String> = listOf("nama", "email", "telepon", "alamat", "kota", "kodepos")

    private val SECRET = Regex(
        "(?i)(password|kata\\s*sandi|sandi|passcode|\\botp\\b|\\bpin\\b|cvv|cvc|kartu|card\\s*number|nomor\\s*rekening|api[\\s_-]*key|secret|token|seed\\s*phrase|private\\s*key|\\b\\d{13,19}\\b)",
    )

    fun acceptable(t: String): Boolean {
        val s = t.trim()
        return s.length in 3..MAX_LEN && !SECRET.containsMatchIn(s)
    }

    fun block(notes: List<String>, profile: Map<String, String>): String {
        val sb = StringBuilder()
        if (notes.isNotEmpty()) {
            sb.append("CATATAN PENGGUNA (milik pengguna, boleh dipakai sebagai konteks):\n")
            notes.forEach { sb.append("- ").append(it).append('\n') }
        }
        val filled = profile.filterValues { it.isNotBlank() }
        if (filled.isNotEmpty()) {
            sb.append("DATA FORMULIR pengguna (isi ke formulir HANYA bila pengguna memintanya; sandi/OTP/kartu tidak ada di sini):\n")
            filled.forEach { (k, v) -> sb.append("- ").append(k).append(": ").append(v).append('\n') }
        }
        return sb.toString().trim()
    }
}

data class Verdict(val notify: Boolean, val message: String, val hash: String, val has: Boolean)

/** Logika murni pantauan halaman (tanpa jaringan/Android agar teruji). */
object WatchLogic {
    fun htmlToText(html: String): String {
        var s = html.replace(Regex("(?is)<(script|style|noscript|svg)[^>]*>.*?</\\1>"), " ")
        s = s.replace(Regex("(?s)<!--.*?-->"), " ")
        s = s.replace(Regex("(?s)<[^>]*>"), " ")
        s = s.replace("&nbsp;", " ").replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">")
            .replace("&quot;", "\"").replace("&#39;", "'")
        return s.replace(Regex("\\s+"), " ").trim()
    }

    fun hash(t: String): String = t.take(20000).hashCode().toString()

    fun evaluate(prevHash: String?, prevHas: Boolean?, text: String, keyword: String?): Verdict {
        val h = hash(text)
        val kw = keyword?.trim().orEmpty()
        if (kw.isNotEmpty()) {
            val has = text.contains(kw, ignoreCase = true)
            val notify = has && prevHas != true
            return Verdict(notify, if (notify) "Kata \"$kw\" muncul di halaman." else "", h, has)
        }
        val notify = prevHash != null && prevHash != h
        return Verdict(notify, if (notify) "Isi halaman berubah." else "", h, false)
    }

    private val PRIVATE = Regex(
        "(?i)^(localhost|.*\\.local|.*\\.internal|127\\..*|10\\..*|192\\.168\\..*|172\\.(1[6-9]|2\\d|3[01])\\..*|169\\.254\\..*|0\\.0\\.0\\.0|\\[.*\\])$",
    )

    /** Hanya https ke host publik (bukan localhost/jaringan lokal). */
    fun allowedUrl(url: String): Boolean {
        val u = url.trim()
        if (!u.startsWith("https://", ignoreCase = true) || u.length > 500 || u.any { it.isWhitespace() }) return false
        val host: String? = try {
            java.net.URI(u).host
        } catch (e: Exception) {
            null
        }
        if (host == null) return false
        return host.contains('.') && !PRIVATE.matches(host)
    }
}

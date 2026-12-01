package dev.browsery.app.ai

import android.content.Context
import android.os.SystemClock
import dev.browsery.app.engine.GeckoRuntimeProvider
import java.util.WeakHashMap
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.WebExtension

class AgentException(message: String) : Exception(message)

/**
 * Jembatan ke skrip konten ekstensi "agent@browsery.dev" lewat port native GeckoView. Satu port per tab (session).
 * Tidak ada jaringan di sini; hanya pesan lokal antara aplikasi dan halaman.
 */
class AgentBridge(private val context: Context) {
    private val ports = WeakHashMap<GeckoSession, WebExtension.Port>()
    private val bound = WeakHashMap<GeckoSession, Boolean>()
    private val pending = ConcurrentHashMap<Long, CompletableDeferred<JSONObject>>()
    private val seq = AtomicLong()
    private var extension: WebExtension? = null

    /** Memasang delegasi pesan pada session; aman dipanggil berulang. */
    fun bind(session: GeckoSession) {
        if (bound.containsKey(session)) return
        val ext = extension
        if (ext != null) {
            attach(session, ext)
            return
        }
        try {
            GeckoRuntimeProvider.get(context).webExtensionController.list().then<Void>(
                { list ->
                    val we = list.orEmpty().firstOrNull { it.id == AGENT_ID }
                    if (we != null) {
                        extension = we
                        attach(session, we)
                    }
                    null
                },
                { _ -> null },
            )
        } catch (e: Exception) {
            // runtime belum siap; dicoba lagi pada pemanggilan berikutnya
        }
    }

    private fun attach(session: GeckoSession, ext: WebExtension) {
        if (bound.containsKey(session)) return
        bound[session] = true
        session.webExtensionController.setMessageDelegate(
            ext,
            object : WebExtension.MessageDelegate {
                override fun onConnect(port: WebExtension.Port) {
                    ports[session] = port
                    port.setDelegate(
                        object : WebExtension.PortDelegate {
                            override fun onPortMessage(message: Any, port: WebExtension.Port) {
                                handle(message)
                            }

                            override fun onDisconnect(port: WebExtension.Port) {
                                if (ports[session] === port) ports.remove(session)
                            }
                        },
                    )
                }
            },
            NATIVE_APP,
        )
    }

    private fun handle(message: Any) {
        val obj = if (message is JSONObject) {
            message
        } else {
            try {
                JSONObject(message.toString())
            } catch (e: Exception) {
                return
            }
        }
        val id = obj.optLong("id", -1L)
        if (id >= 0) pending.remove(id)?.complete(obj)
    }

    /** Kirim perintah ke halaman dan tunggu jawabannya. Panggil dari thread utama. */
    suspend fun call(session: GeckoSession, cmd: JSONObject, timeoutMs: Long = 8000): JSONObject {
        bind(session)
        val deadline = SystemClock.uptimeMillis() + 8000
        while (ports[session] == null) {
            if (SystemClock.uptimeMillis() > deadline) {
                throw AgentException(
                    "Halaman belum tersambung ke asisten. Pastikan asisten aktif di Pengaturan, bukan tab privat, " +
                        "lalu coba lagi setelah halaman selesai dimuat.",
                )
            }
            delay(250)
            bind(session)
        }
        val id = seq.incrementAndGet()
        cmd.put("id", id)
        val d = CompletableDeferred<JSONObject>()
        pending[id] = d
        try {
            ports[session]?.postMessage(cmd)
        } catch (e: Exception) {
            pending.remove(id)
            throw AgentException("Gagal mengirim perintah ke halaman.")
        }
        return try {
            withTimeout(timeoutMs) { d.await() }
        } catch (e: TimeoutCancellationException) {
            pending.remove(id)
            throw AgentException("Halaman tidak merespons.")
        }
    }

    companion object {
        const val AGENT_ID = "agent@browsery.dev"
        const val NATIVE_APP = "browser"
    }
}

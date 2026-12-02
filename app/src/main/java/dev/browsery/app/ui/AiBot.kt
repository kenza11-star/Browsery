package dev.browsery.app.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Build
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.browsery.app.BrowseryApp
import dev.browsery.app.R
import dev.browsery.app.ai.AiAgent
import dev.browsery.app.ai.AiProtocol
import dev.browsery.app.ai.AppNav
import dev.browsery.app.ai.ChatMsg
import dev.browsery.app.ai.Role
import dev.browsery.app.browser.TabManager
import dev.browsery.app.extensions.ExtensionCatalog
import kotlin.math.roundToInt
import kotlin.random.Random
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Nama halaman (Inggris/Indonesia) -> halaman aplikasi; null bila tidak dikenal. */
fun pageOf(name: String): Page? = when (name.trim().lowercase()) {
    "browser", "beranda", "home", "web" -> Page.Browser
    "tabs", "tab", "daftar tab" -> Page.Tabs
    "bookmarks", "bookmark", "markah", "penanda", "favorit" -> Page.Bookmarks
    "history", "riwayat" -> Page.History
    "downloads", "download", "unduhan" -> Page.Downloads
    "settings", "pengaturan", "setelan" -> Page.Settings
    "privacy", "privasi" -> Page.Privacy
    "extensions", "ekstensi" -> Page.Extensions
    "account", "akun" -> Page.Account
    "authenticator", "autentikator" -> Page.Authenticator
    else -> null
}

/** Bot bulat hitam bermata yang mengambang di atas aplikasi: seret untuk memindah, ketuk untuk membuka menu chat/perintah. */
@Composable
fun AiBotOverlay(app: BrowseryApp, tabs: TabManager, page: Page, onPage: (Page) -> Unit) {
    val ai = app.ai
    val agent = app.agent
    val settings by app.settings.state.collectAsState()
    val ctl = tabs.state.active?.let { tabs.controllerOf(it.id) }
    val agentInstalled = app.extensions.installed.containsKey(ExtensionCatalog.AGENT.id)
    // Pastikan ekstensi jembatan terpasang (persetujuan sudah diberikan saat asisten diaktifkan di Pengaturan).
    LaunchedEffect(ai.enabled) {
        if (ai.enabled) app.extensions.install(ExtensionCatalog.AGENT, persist = false)
    }
    LaunchedEffect(ctl, agentInstalled) {
        ctl?.let { agent.bridge.bind(it.session) }
    }
    // Agen memakai ini untuk mengetahui halaman aktif dan membuka halaman aplikasi.
    SideEffect {
        agent.nav = AppNav(
            current = { page.name.lowercase() },
            open = { n ->
                val p = pageOf(n)
                if (p != null) onPage(p)
                p != null
            },
        )
    }
    // Izin notifikasi untuk pantauan halaman (Android 13+), diminta setelah pengguna mengizinkan pantauan.
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(agent.notifPermissionNeeded) {
        if (agent.notifPermissionNeeded) {
            agent.permissionHandled()
            if (Build.VERSION.SDK_INT >= 33) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    var open by remember { mutableStateOf(false) }
    // Permintaan izin dan pertanyaan bot harus selalu terlihat, meski panel sempat ditutup.
    LaunchedEffect(agent.confirm, agent.question) {
        if (agent.confirm != null || agent.question != null) open = true
    }
    val botSize = 56.dp

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val wPx = with(density) { maxWidth.toPx() }
        val hPx = with(density) { maxHeight.toPx() }
        val bPx = with(density) { botSize.toPx() }
        val maxX = (wPx - bPx).coerceAtLeast(0f)
        val maxY = (hPx - bPx).coerceAtLeast(0f)
        var pos by remember {
            mutableStateOf(
                if (ai.botX >= 0f && ai.botY >= 0f) {
                    Offset(ai.botX.coerceIn(0f, 1f) * maxX, ai.botY.coerceIn(0f, 1f) * maxY)
                } else {
                    Offset(maxX - with(density) { 12.dp.toPx() }, hPx * 0.62f)
                },
            )
        }

        // Kursor untuk aksi pada UI browser (bilah alamat, tombol navigasi, tab, menu); di dalam halaman web kursornya digambar skrip ekstensi.
        if (agent.running && agent.cursorNative) {
            NativeCursor(agent, settings.toolbarBottom, wPx, hPx)
        }

        Box(
            Modifier
                .offset { IntOffset(pos.x.roundToInt(), pos.y.roundToInt()) }
                .shadow(10.dp, CircleShape, clip = false)
                .pointerInput(Unit) { detectTapGestures(onTap = { open = !open }) }
                .pointerInput(maxX, maxY) {
                    detectDragGestures(
                        onDragEnd = {
                            if (maxX > 0f && maxY > 0f) ai.saveBotPos(pos.x / maxX, pos.y / maxY)
                        },
                    ) { change, drag ->
                        change.consume()
                        pos = Offset((pos.x + drag.x).coerceIn(0f, maxX), (pos.y + drag.y).coerceIn(0f, maxY))
                    }
                },
        ) {
            BotFace(botSize, running = agent.running)
        }

        // Saat panel ditutup dan AI masih bekerja: pil status + tombol Stop (halaman tetap terlihat penuh).
        if (!open && agent.running) {
            Surface(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(start = 16.dp, end = 16.dp, bottom = 84.dp)
                    .clip(RoundedCornerShape(50))
                    .clickable { open = true },
                shape = RoundedCornerShape(50),
                color = Color(0xE60A0A10),
                shadowElevation = 10.dp,
            ) {
                Row(Modifier.padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        agent.status.ifBlank { "..." },
                        color = Color(0xFFEAF7FF),
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    TextButton(onClick = { agent.stop() }) { Text(stringResource(R.string.ai_stop), color = Color(0xFFFF8A8A)) }
                }
            }
        }

        AnimatedVisibility(
            visible = open,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = fadeIn(tween(160)) + scaleIn(tween(200), initialScale = 0.92f),
            exit = fadeOut(tween(120)) + scaleOut(tween(140), targetScale = 0.92f),
        ) {
            BotPanel(
                app = app,
                tabs = tabs,
                maxPanelHeight = maxHeight * 0.62f,
                onClose = { open = false },
                onOpenSettings = {
                    open = false
                    onPage(Page.Settings)
                },
            )
        }
    }
}

/** Perkiraan letak tombol UI browser (pecahan layar) untuk animasi kursor; aksinya sendiri dijalankan langsung lewat API. */
private fun targetPoint(name: String, bottomBar: Boolean, w: Float, h: Float): Offset {
    val ay = if (bottomBar) 0.865f else 0.076f
    val p = when (name) {
        "address" -> Offset(0.42f, ay)
        "menu" -> Offset(0.917f, ay)
        "back" -> Offset(0.185f, 0.93f)
        "forward" -> Offset(0.395f, 0.93f)
        "newtab" -> Offset(0.605f, 0.93f)
        "tabs" -> Offset(0.817f, 0.93f)
        else -> Offset(0.5f, 0.5f)
    }
    return Offset(w * p.x, h * p.y)
}

/** Kursor panah "AI" yang meluncur ke tombol UI browser, dengan efek ketukan dan teks yang diketik di bilah alamat. */
@Composable
private fun NativeCursor(agent: AiAgent, bottomBar: Boolean, wPx: Float, hPx: Float) {
    val target = targetPoint(agent.cursorTarget, bottomBar, wPx, hPx)
    val ax = remember { Animatable(wPx * 0.5f) }
    val ay = remember { Animatable(hPx * 0.5f) }
    LaunchedEffect(target) {
        launch { ax.animateTo(target.x, tween(520, easing = FastOutSlowInEasing)) }
        ay.animateTo(target.y, tween(520, easing = FastOutSlowInEasing))
    }
    val ripple = remember { Animatable(1f) }
    LaunchedEffect(agent.pressTick) {
        if (agent.pressTick > 0) {
            ripple.snapTo(0f)
            ripple.animateTo(1f, tween(520))
        }
    }
    val density = LocalDensity.current
    Box(Modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize()) {
            if (ripple.value < 1f) {
                drawCircle(
                    Color(0xFF7CD4FF).copy(alpha = 0.7f * (1f - ripple.value)),
                    radius = 8.dp.toPx() + 34.dp.toPx() * ripple.value,
                    center = Offset(ax.value, ay.value),
                    style = Stroke(2.dp.toPx()),
                )
            }
        }
        Box(
            Modifier.offset {
                IntOffset((ax.value - 3.dp.toPx()).roundToInt(), (ay.value - 2.dp.toPx()).roundToInt())
            },
        ) {
            Canvas(Modifier.size(30.dp)) {
                val k = size.width / 30f
                val path = Path().apply {
                    moveTo(3f * k, 2f * k)
                    lineTo(3f * k, 22f * k)
                    lineTo(8.4f * k, 17.2f * k)
                    lineTo(12f * k, 25f * k)
                    lineTo(15.4f * k, 23.5f * k)
                    lineTo(11.8f * k, 15.8f * k)
                    lineTo(19f * k, 15.6f * k)
                    close()
                }
                drawPath(path, Color.White)
                drawPath(path, Color(0xFF0B0B10), style = Stroke(1.7f * k, join = StrokeJoin.Round))
            }
            Box(
                Modifier
                    .offset(17.dp, 21.dp)
                    .background(Brush.linearGradient(listOf(Color(0xFF7CD4FF), Color(0xFFB69BFF))), RoundedCornerShape(50))
                    .padding(horizontal = 7.dp, vertical = 3.dp),
            ) {
                Text("AI", color = Color(0xFF07070A), fontSize = 10.sp, fontWeight = FontWeight.Bold)
            }
        }
        agent.typing?.let { t ->
            val below = target.y < hPx / 2f
            val py = with(density) { if (below) target.y + 28.dp.toPx() else target.y - 64.dp.toPx() }
            Surface(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .offset { IntOffset(0, py.roundToInt()) }
                    .padding(horizontal = 24.dp)
                    .border(1.dp, Color(0x807CD4FF), RoundedCornerShape(14.dp)),
                shape = RoundedCornerShape(14.dp),
                color = Color(0xE60A0A10),
                shadowElevation = 8.dp,
            ) {
                Text(
                    "⌨ " + t.takeLast(42) + "▌",
                    color = Color(0xFFEAF7FF),
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                )
            }
        }
    }
}

/** Wajah bot: lingkaran hitam, dua mata bercahaya yang berkedip; saat bekerja mata menoleh dan cincin denyut menyala. */
@Composable
fun BotFace(size: Dp, running: Boolean, modifier: Modifier = Modifier) {
    val blink = remember { Animatable(1f) }
    val look = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(Random.nextLong(2200, 5200))
            blink.animateTo(0.08f, tween(70))
            blink.animateTo(1f, tween(110))
        }
    }
    LaunchedEffect(running) {
        if (running) {
            while (true) {
                look.animateTo(1f, tween(520))
                look.animateTo(-1f, tween(900))
            }
        } else {
            look.animateTo(0f, tween(250))
        }
    }
    val pulse = if (running) {
        val t = rememberInfiniteTransition(label = "pulse")
        t.animateFloat(0f, 1f, infiniteRepeatable(tween(1100, easing = LinearEasing), RepeatMode.Restart), label = "ring").value
    } else {
        0f
    }
    Canvas(modifier.size(size)) {
        val r = this.size.minDimension / 2f
        if (running) {
            drawCircle(Color(0xFF7CD4FF).copy(alpha = (1f - pulse) * 0.75f), radius = r * (1f + 0.45f * pulse), style = Stroke(width = r * 0.08f))
        }
        drawCircle(
            Brush.radialGradient(
                listOf(Color(0xFF2B2B33), Color(0xFF070709)),
                center = Offset(center.x - r * 0.3f, center.y - r * 0.35f),
                radius = r * 1.5f,
            ),
        )
        drawCircle(Color.White.copy(alpha = 0.14f), radius = r - r * 0.03f, style = Stroke(width = r * 0.05f))
        val ew = r * 0.27f
        val eh = r * 0.52f * blink.value
        val dx = r * 0.36f
        val lx = look.value * r * 0.1f
        val eye = Color(0xFFA8E8FF)
        for (s in listOf(-1f, 1f)) {
            val left = center.x + s * dx + lx - ew / 2f
            val top = center.y - eh / 2f - r * 0.03f
            drawRoundRect(eye.copy(alpha = 0.25f), Offset(left - ew * 0.25f, top - ew * 0.25f), Size(ew * 1.5f, eh + ew * 0.5f), CornerRadius(ew * 0.75f))
            drawRoundRect(eye, Offset(left, top), Size(ew, eh), CornerRadius(ew / 2f))
        }
    }
}

@Composable
private fun BotPanel(app: BrowseryApp, tabs: TabManager, maxPanelHeight: Dp, onClose: () -> Unit, onOpenSettings: () -> Unit) {
    val ai = app.ai
    val agent = app.agent
    var input by remember { mutableStateOf("") }
    var showMem by remember { mutableStateOf(false) }
    val configured = AiProtocol.endpoint(ai.baseUrl) != null && ai.model.isNotBlank()
    val asking = agent.question != null
    val canType = configured && (!agent.running || asking)
    val listState = rememberLazyListState()
    LaunchedEffect(agent.messages.size, agent.running) {
        if (agent.messages.isNotEmpty()) listState.animateScrollToItem(agent.messages.size - 1)
    }
    // Input suara lewat layanan pengenalan suara perangkat (Google/produsen); hasilnya langsung dikirim sebagai perintah/jawaban.
    val voice = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val t = r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (!t.isNullOrBlank() && configured) {
            if (agent.question != null) agent.reply(t) else agent.send(t, tabs)
        }
    }
    fun startVoice() {
        try {
            voice.launch(
                Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, "id-ID")
                    putExtra(RecognizerIntent.EXTRA_PROMPT, "Ucapkan perintah")
                },
            )
        } catch (e: ActivityNotFoundException) {
            agent.note("Pengenalan suara tidak tersedia di perangkat ini.")
        }
    }

    Surface(
        modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 76.dp).imePadding(),
        shape = Glass.Card,
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.97f),
        tonalElevation = 6.dp,
        shadowElevation = 14.dp,
    ) {
        Column(Modifier.heightIn(max = maxPanelHeight).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BotFace(30.dp, running = agent.running)
                Column(Modifier.weight(1f).padding(start = 10.dp)) {
                    Text(stringResource(R.string.ai_panel_title), style = MaterialTheme.typography.titleSmall)
                    val sub = if (agent.running) agent.status else ai.model.ifBlank { stringResource(R.string.ai_not_set) }
                    Text(sub, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                }
                TextButton(onClick = { showMem = !showMem }) { Text(if (showMem) "Chat" else "Memori") }
                if (agent.messages.isNotEmpty() && !agent.running && !showMem) {
                    TextButton(onClick = { agent.clear() }) { Text(stringResource(R.string.ai_clear)) }
                }
                IconButton(onClick = onClose) { Icon(Icons.Filled.Close, stringResource(R.string.ai_close)) }
            }

            if (!configured) {
                Text(stringResource(R.string.ai_need_setup), style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = onOpenSettings) { Text(stringResource(R.string.ai_open_settings)) }
            }

            if (showMem) {
                MemoryPanel(app, Modifier.weight(1f, fill = false))
            } else if (agent.messages.isEmpty() && !agent.running) {
                Text(stringResource(R.string.ai_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                val quick = listOf(R.string.ai_q_analyze, R.string.ai_q_summary, R.string.ai_q_scroll).map { stringResource(it) }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    quick.forEach { q -> AssistChip(onClick = { if (configured) agent.send(q, tabs) }, label = { Text(q) }) }
                }
            } else {
                LazyColumn(Modifier.weight(1f, fill = false), state = listState, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(agent.messages.size) { i -> Bubble(agent.messages[i]) }
                }
            }

            agent.confirm?.let { c ->
                Column(
                    Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.errorContainer, RoundedCornerShape(14.dp)).padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(c.text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onErrorContainer)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { agent.answer(true) }) { Text(stringResource(R.string.ai_allow)) }
                        TextButton(onClick = { agent.answer(false) }) { Text(stringResource(R.string.ai_deny)) }
                    }
                }
            }

            if (!showMem) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = input,
                        onValueChange = { input = it },
                        modifier = Modifier.weight(1f),
                        placeholder = { Text(if (asking) "Jawab pertanyaan bot" else stringResource(R.string.ai_input_hint)) },
                        maxLines = 3,
                        enabled = canType,
                    )
                    TextButton(onClick = { startVoice() }, enabled = canType) { Text("🎙") }
                    if (agent.running && !asking) {
                        TextButton(onClick = { agent.stop() }) { Text(stringResource(R.string.ai_stop)) }
                    } else {
                        TextButton(
                            onClick = {
                                if (asking) agent.reply(input) else agent.send(input, tabs)
                                input = ""
                            },
                            enabled = canType && input.isNotBlank(),
                        ) { Text(stringResource(R.string.ai_send)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun Bubble(m: ChatMsg) {
    val cs = MaterialTheme.colorScheme
    val user = m.role == Role.USER
    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (user) Arrangement.End else Arrangement.Start) {
        when (m.role) {
            Role.ACTION -> Text(
                "→ " + m.text,
                style = MaterialTheme.typography.labelMedium,
                fontStyle = FontStyle.Italic,
                color = cs.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 6.dp),
            )
            else -> {
                val bg = when (m.role) {
                    Role.USER -> cs.primaryContainer
                    Role.ERROR -> cs.errorContainer
                    else -> cs.surfaceVariant
                }
                val fg = when (m.role) {
                    Role.USER -> cs.onPrimaryContainer
                    Role.ERROR -> cs.onErrorContainer
                    else -> cs.onSurfaceVariant
                }
                Text(
                    m.text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = fg,
                    modifier = Modifier
                        .background(bg, RoundedCornerShape(14.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }
        }
    }
}

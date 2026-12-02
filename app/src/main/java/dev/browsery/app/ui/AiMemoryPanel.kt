package dev.browsery.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.browsery.app.BrowseryApp
import dev.browsery.app.ai.MemoryRules

/** Opsi bot (vision, rencana dulu), data formulir, catatan, dan pantauan halaman. Semua lokal di perangkat. */
@Composable
fun MemoryPanel(app: BrowseryApp, modifier: Modifier = Modifier) {
    val mem = app.memory
    val watches = app.watches
    LaunchedEffect(Unit) { watches.reload() }
    Column(modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Opsi", style = MaterialTheme.typography.titleSmall)
        SwitchRow(
            "Vision: kirim tangkapan layar ke model",
            "Hanya bila model Anda mendukung gambar. Gambar dikirim ke server AI Anda; tab privat tidak pernah.",
            mem.vision,
        ) { mem.updateVision(it) }
        SwitchRow(
            "Rencana dulu",
            "Bot menulis rencana langkah dan menunggu persetujuan Anda sebelum bekerja.",
            mem.planFirst,
        ) { mem.updatePlanFirst(it) }

        Text("Data formulir", style = MaterialTheme.typography.titleSmall)
        Text(
            "Dipakai hanya bila Anda meminta bot mengisi formulir. Disimpan di perangkat (tidak dienkripsi) dan ikut dikirim ke server AI Anda saat dipakai. Jangan isi sandi, OTP, atau kartu.",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        MemoryRules.PROFILE_KEYS.forEach { k ->
            OutlinedTextField(
                value = mem.profile[k].orEmpty(),
                onValueChange = { mem.putProfile(k, it) },
                label = { Text(k) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        Text("Catatan bot (${mem.notes.size})", style = MaterialTheme.typography.titleSmall)
        if (mem.notes.isEmpty()) {
            Text(
                "Kosong. Katakan \"ingat bahwa ...\" kepada bot.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        mem.notes.toList().forEachIndexed { i, n ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(n, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = { mem.removeNote(i) }) { Text("Hapus") }
            }
        }
        if (mem.notes.isNotEmpty()) TextButton(onClick = { mem.clearNotes() }) { Text("Hapus semua catatan") }

        Text("Pantauan halaman (${watches.items.size})", style = MaterialTheme.typography.titleSmall)
        Text(
            "Dicek sistem Android berkala (sekitar 15 menit atau lebih), hanya halaman https publik tanpa login dan tanpa JavaScript.",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        watches.items.toList().forEach { w ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    w.url + (if (w.keyword.isNotEmpty()) " [${w.keyword}]" else "") + " / ${w.everyMin} mnt",
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                TextButton(onClick = { watches.remove(w.id) }) { Text("Hapus") }
            }
        }
    }
}

@Composable
private fun SwitchRow(title: String, desc: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 8.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            Text(desc, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

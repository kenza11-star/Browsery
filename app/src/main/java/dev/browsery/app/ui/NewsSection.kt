package dev.browsery.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.browsery.app.R
import dev.browsery.app.news.NewsFilter
import dev.browsery.app.news.NewsParser
import dev.browsery.app.news.NewsSources
import dev.browsery.app.news.NewsStore
import dev.browsery.app.news.NewsTab
import dev.browsery.app.news.Topic
import java.util.Locale

/** Judul bagian berita: sembunyikan/tampilkan, pengaturan sumber, segarkan, dan filter kategori. */
@Composable
fun NewsHeader(news: NewsStore, tab: NewsTab, ink: Color, onTab: (NewsTab) -> Unit, onSources: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.news_heading), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = ink)
                if (news.updatedAt > 0 && !news.collapsed) {
                    Text(
                        stringResource(R.string.news_updated, NewsParser.timeAgo(news.updatedAt, System.currentTimeMillis())),
                        style = MaterialTheme.typography.labelSmall,
                        color = ink.copy(alpha = 0.72f),
                    )
                }
            }
            TextButton(onClick = { news.collapse(!news.collapsed) }) {
                Text(stringResource(if (news.collapsed) R.string.news_show else R.string.news_hide), color = ink)
            }
            IconButton(onClick = onSources) { Icon(Icons.Filled.Settings, stringResource(R.string.news_sources), tint = ink) }
            IconButton(onClick = { news.refresh() }, enabled = !news.loading) {
                Icon(Icons.Filled.Refresh, stringResource(R.string.news_refresh), tint = ink)
            }
        }
        if (!news.collapsed) {
            val tabs = NewsTab.entries
            GlassSegmented(
                options = listOf(R.string.news_all, R.string.news_ai, R.string.news_code, R.string.news_github).map { stringResource(it) },
                selected = tabs.indexOf(tab),
                onSelect = { onTab(tabs[it]) },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** Kartu berita (kosong bila bagian disembunyikan). */
fun LazyGridScope.newsItems(news: NewsStore, tab: NewsTab, ink: Color, onOpen: (String) -> Unit) {
    if (news.collapsed) return
    val shown = news.visibleItems.filter { NewsFilter.matches(it, tab) }.take(30)
    if (shown.isEmpty()) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Text(
                stringResource(
                    when {
                        news.activeSources().isEmpty() -> R.string.news_none_selected
                        news.loading -> R.string.news_loading
                        news.failed && news.items.isEmpty() -> R.string.news_failed
                        else -> R.string.news_empty
                    },
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = ink.copy(alpha = 0.8f),
                modifier = Modifier.padding(vertical = 12.dp),
            )
        }
    }
    items(shown, key = { it.url }, span = { GridItemSpan(maxLineSpan) }) { n ->
        Column(
            Modifier.fillMaxWidth().padding(vertical = 4.dp).glassSurface(RoundedCornerShape(16.dp))
                .pressScale({ onOpen(n.url) }, 0.98f).padding(horizontal = 14.dp, vertical = 11.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(n.title, style = MaterialTheme.typography.titleSmall, color = ink, maxLines = 3, overflow = TextOverflow.Ellipsis)
            val ago = NewsParser.timeAgo(n.time, System.currentTimeMillis())
            Text(
                if (ago.isEmpty()) n.source else "${n.source} · $ago",
                style = MaterialTheme.typography.labelSmall,
                color = ink.copy(alpha = 0.72f),
            )
        }
    }
}

/** Pilih mode Auto (topik + wilayah perangkat) atau Manual (centang sumber). */
@Composable
fun NewsSourcesDialog(news: NewsStore, onDismiss: () -> Unit) {
    val regionName = if (news.region.isBlank()) "-" else Locale("", news.region).displayCountry.ifBlank { news.region }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = Glass.Card,
        title = { Text(stringResource(R.string.news_sources)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassSegmented(
                    options = listOf(R.string.news_mode_auto, R.string.news_mode_manual).map { stringResource(it) },
                    selected = if (news.auto) 0 else 1,
                    onSelect = { news.useAuto(it == 0) },
                    modifier = Modifier.fillMaxWidth(),
                )
                if (news.auto) {
                    Text(stringResource(R.string.news_auto_note, regionName), style = MaterialTheme.typography.bodySmall)
                    Topic.entries.forEach { t ->
                        CheckRow(t.label, null, t in news.topics) { news.toggleTopic(t) }
                    }
                    val names = news.activeSources().joinToString(", ") { it.name }
                    Text(
                        if (names.isEmpty()) stringResource(R.string.news_none_selected) else stringResource(R.string.news_active, names),
                        style = MaterialTheme.typography.labelSmall,
                    )
                } else {
                    Text(stringResource(R.string.news_manual_note), style = MaterialTheme.typography.bodySmall)
                    NewsSources.ALL.forEach { s ->
                        val desc = buildString {
                            append(s.topics.joinToString(", ") { it.label })
                            if (s.region != null) append(" · ").append(stringResource(R.string.news_local, s.region))
                        }
                        CheckRow(s.name, desc, s.id in news.manual) { news.toggleSource(s.id) }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.news_done)) } },
    )
}

@Composable
private fun CheckRow(title: String, desc: String?, checked: Boolean, onToggle: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(value = checked, role = Role.Checkbox, onValueChange = { onToggle() }).padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = null)
        Column(Modifier.padding(start = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (desc != null) Text(desc, style = MaterialTheme.typography.labelSmall)
        }
    }
}

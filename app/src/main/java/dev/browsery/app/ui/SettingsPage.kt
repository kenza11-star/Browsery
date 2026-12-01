package dev.browsery.app.ui

import android.widget.Toast
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import dev.browsery.app.BrowseryApp
import dev.browsery.app.R
import dev.browsery.app.browser.UrlUtils
import dev.browsery.app.data.AppDatabase
import dev.browsery.app.data.ShortcutEntity
import dev.browsery.app.download.DownloadManager
import dev.browsery.app.download.DownloadSettings
import dev.browsery.app.engine.GeckoRuntimeProvider
import dev.browsery.app.settings.AppSettings
import dev.browsery.app.settings.SearchEngine
import dev.browsery.app.settings.ThemeMode
import kotlinx.coroutines.launch
import org.mozilla.geckoview.StorageController

private enum class Pending { SiteData, Cache, History, Reset }

@Composable
fun SettingsPage(settings: AppSettings, db: AppDatabase, downloads: DownloadManager, onClose: () -> Unit, onAppearance: () -> Unit = {}) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val s by settings.state.collectAsState()
    var pending by remember { mutableStateOf<Pending?>(null) }
    var addShortcut by remember { mutableStateOf(false) }
    val news = (ctx.applicationContext as BrowseryApp).news
    var custom by remember { mutableStateOf(s.customTemplate) }
    var conn by remember { mutableStateOf(downloads.settings.connections) }
    val customValid = UrlUtils.isValidSearchTemplate(custom)
    val version = remember {
        try {
            ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName.orEmpty()
        } catch (e: Exception) {
            ""
        }
    }

    fun done(ok: Boolean) {
        Toast.makeText(ctx, if (ok) R.string.clear_done else R.string.clear_failed, Toast.LENGTH_SHORT).show()
    }

    val engines = SearchEngine.entries
    val themes = ThemeMode.entries
    SettingsScaffold(stringResource(R.string.settings_title), onClose) {
        SettingsCard(stringResource(R.string.settings_appearance)) {
            SettingsAction(stringResource(R.string.settings_appearance_entry), onClick = onAppearance)
            SettingsDivider()
            Text(stringResource(R.string.settings_theme), style = MaterialTheme.typography.labelLarge)
            GlassSegmented(
                options = themes.map {
                    stringResource(
                        when (it) {
                            ThemeMode.SYSTEM -> R.string.theme_system
                            ThemeMode.LIGHT -> R.string.theme_light
                            ThemeMode.DARK -> R.string.theme_dark
                        },
                    )
                },
                selected = themes.indexOf(s.theme),
                onSelect = { i -> settings.update { it.copy(theme = themes[i]) } },
                modifier = Modifier.fillMaxWidth(),
            )
            SettingsSwitch(stringResource(R.string.settings_toolbar_bottom), null, s.toolbarBottom) { v -> settings.update { it.copy(toolbarBottom = v) } }
        }

        SettingsCard(stringResource(R.string.settings_home), note = stringResource(R.string.settings_home_note)) {
            SettingsAction(stringResource(R.string.shortcut_add)) { addShortcut = true }
            SettingsDivider()
            SettingsSwitch(stringResource(R.string.settings_news), stringResource(R.string.settings_news_desc), news.enabled) { v ->
                news.setEnabled(v)
                if (v) news.refresh(5 * 60_000L)
            }
        }

        SettingsCard(stringResource(R.string.settings_search)) {
            SettingsDropdown(
                options = engines.map { if (it == SearchEngine.CUSTOM) stringResource(R.string.settings_search_custom_label) else it.label },
                selected = engines.indexOf(s.searchEngine),
                onSelect = { i -> settings.update { it.copy(searchEngine = engines[i]) } },
            )
            if (s.searchEngine == SearchEngine.CUSTOM) {
                OutlinedTextField(
                    value = custom,
                    onValueChange = {
                        custom = it
                        settings.update { d -> d.copy(customTemplate = it) }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text(stringResource(R.string.settings_custom_template)) },
                    isError = custom.isNotEmpty() && !customValid,
                    supportingText = {
                        if (!customValid) Text(stringResource(R.string.settings_custom_invalid))
                    },
                )
                if (!customValid) {
                    Text(stringResource(R.string.settings_custom_inactive), style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        SettingsCard(stringResource(R.string.dl_title)) {
            Text(stringResource(R.string.dl_connections), style = MaterialTheme.typography.labelLarge)
            val allowed = DownloadSettings.ALLOWED.toList()
            GlassSegmented(
                options = allowed.map { if (it == 0) stringResource(R.string.dl_conn_auto) else it.toString() },
                selected = allowed.indexOf(conn).coerceAtLeast(0),
                onSelect = { i ->
                    downloads.settings.connections = allowed[i]
                    conn = allowed[i]
                },
                modifier = Modifier.fillMaxWidth(),
            )
        }

        AiSettingsCard()

        SettingsCard(stringResource(R.string.settings_data), note = stringResource(R.string.clear_note)) {
            SettingsAction(stringResource(R.string.clear_history)) { pending = Pending.History }
            SettingsDivider()
            SettingsAction(stringResource(R.string.clear_site_data)) { pending = Pending.SiteData }
            SettingsDivider()
            SettingsAction(stringResource(R.string.clear_cache)) { pending = Pending.Cache }
        }

        SettingsCard(stringResource(R.string.settings_about)) {
            Text(stringResource(R.string.settings_version, version), style = MaterialTheme.typography.bodyMedium)
            SettingsDivider()
            SettingsAction(stringResource(R.string.settings_reset), danger = true) { pending = Pending.Reset }
        }
    }

    if (addShortcut) {
        ShortcutDialog(
            initial = null,
            onDismiss = { addShortcut = false },
            onSave = { title, url ->
                scope.launch {
                    db.shortcutDao().insert(ShortcutEntity(title = title, url = url, position = db.shortcutDao().nextPosition()))
                    Toast.makeText(ctx, R.string.shortcut_added, Toast.LENGTH_SHORT).show()
                }
                addShortcut = false
            },
            onDelete = { addShortcut = false },
        )
    }

    pending?.let { p ->
        val text = when (p) {
            Pending.SiteData -> R.string.confirm_clear_site_data
            Pending.Cache -> R.string.confirm_clear_cache
            Pending.History -> R.string.confirm_clear_history
            Pending.Reset -> R.string.confirm_reset
        }
        AlertDialog(
            onDismissRequest = { pending = null },
            text = { Text(stringResource(text)) },
            confirmButton = {
                TextButton(onClick = {
                    pending = null
                    when (p) {
                        Pending.History -> scope.launch {
                            db.historyDao().deleteAll()
                            done(true)
                        }
                        Pending.SiteData -> clearGecko(ctx, StorageController.ClearFlags.COOKIES or StorageController.ClearFlags.DOM_STORAGES, ::done)
                        Pending.Cache -> clearGecko(ctx, StorageController.ClearFlags.NETWORK_CACHE or StorageController.ClearFlags.IMAGE_CACHE, ::done)
                        Pending.Reset -> {
                            settings.reset()
                            custom = ""
                        }
                    }
                }) { Text(stringResource(R.string.confirm)) }
            },
            dismissButton = { TextButton(onClick = { pending = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

private fun clearGecko(ctx: android.content.Context, flags: Long, done: (Boolean) -> Unit) {
    try {
        GeckoRuntimeProvider.get(ctx).storageController.clearData(flags).then<Void>(
            { done(true); null },
            { done(false); null },
        )
    } catch (e: Exception) {
        done(false)
    }
}

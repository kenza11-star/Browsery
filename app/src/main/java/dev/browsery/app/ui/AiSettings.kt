package dev.browsery.app.ui

import android.widget.Toast
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import dev.browsery.app.BrowseryApp
import dev.browsery.app.R
import dev.browsery.app.ai.AiProtocol
import dev.browsery.app.extensions.ExtensionCatalog

/** Kartu pengaturan asisten AI: aktif/nonaktif (dengan persetujuan), URL, model, dan API key terenkripsi. */
@Composable
fun AiSettingsCard() {
    val ctx = LocalContext.current
    val app = ctx.applicationContext as BrowseryApp
    val ai = app.ai
    var url by remember { mutableStateOf(ai.baseUrl) }
    var model by remember { mutableStateOf(ai.model) }
    var key by remember { mutableStateOf("") }
    var consent by remember { mutableStateOf(false) }
    val presets = AiProtocol.PRESETS
    val urlBad = url.isNotBlank() && AiProtocol.endpoint(url) == null

    SettingsCard(stringResource(R.string.ai_title), note = stringResource(R.string.ai_note)) {
        SettingsSwitch(stringResource(R.string.ai_enable), stringResource(R.string.ai_enable_desc), ai.enabled) { v ->
            if (v) consent = true else ai.enable(false)
        }
        SettingsDropdown(
            options = presets.map { it.name },
            selected = presets.indexOfFirst { it.url.isNotEmpty() && it.url == url.trim().trimEnd('/') }.let { if (it < 0) presets.lastIndex else it },
            onSelect = { i ->
                val p = presets[i]
                if (p.url.isNotEmpty()) {
                    url = p.url
                    model = p.model
                }
            },
        )
        OutlinedTextField(
            value = url,
            onValueChange = { url = it },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            label = { Text(stringResource(R.string.ai_url)) },
            isError = urlBad,
            supportingText = { Text(stringResource(if (urlBad) R.string.ai_url_bad else R.string.ai_url_hint)) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
        )
        OutlinedTextField(
            value = model,
            onValueChange = { model = it },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            label = { Text(stringResource(R.string.ai_model)) },
            supportingText = { Text(stringResource(R.string.ai_model_hint)) },
        )
        OutlinedTextField(
            value = key,
            onValueChange = { key = it },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            label = { Text(stringResource(R.string.ai_key)) },
            placeholder = { if (ai.hasKey) Text(stringResource(R.string.ai_key_saved)) },
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        )
        SettingsAction(stringResource(R.string.ai_save)) {
            if (urlBad) {
                Toast.makeText(ctx, R.string.ai_url_bad, Toast.LENGTH_SHORT).show()
            } else {
                ai.saveEndpoint(url, model)
                var ok = true
                if (key.isNotBlank()) {
                    ok = ai.saveKey(key.trim())
                    if (ok) key = ""
                }
                Toast.makeText(ctx, if (ok) R.string.ai_saved else R.string.ai_key_fail, Toast.LENGTH_SHORT).show()
            }
        }
        if (ai.hasKey) {
            SettingsDivider()
            SettingsAction(stringResource(R.string.ai_key_delete), danger = true) { ai.clearKey() }
        }
    }

    if (consent) {
        AlertDialog(
            onDismissRequest = { consent = false },
            shape = Glass.Card,
            title = { Text(stringResource(R.string.ai_consent_title)) },
            text = { Text(stringResource(R.string.ai_consent_text)) },
            confirmButton = {
                TextButton(onClick = {
                    consent = false
                    ai.enable(true)
                    app.extensions.install(ExtensionCatalog.AGENT, persist = false)
                }) { Text(stringResource(R.string.ai_consent_ok)) }
            },
            dismissButton = { TextButton(onClick = { consent = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

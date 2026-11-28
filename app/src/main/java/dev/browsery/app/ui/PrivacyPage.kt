package dev.browsery.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.browsery.app.R
import dev.browsery.app.settings.AppSettings
import dev.browsery.app.settings.CookiePolicy
import dev.browsery.app.settings.TrackingLevel

@Composable
fun PrivacyPage(settings: AppSettings, onClose: () -> Unit) {
    val s by settings.state.collectAsState()
    val levels = TrackingLevel.entries
    val cookies = CookiePolicy.entries

    SettingsScaffold(stringResource(R.string.privacy_title), onClose) {
        SettingsCard(stringResource(R.string.privacy_tracking), note = stringResource(R.string.privacy_tracking_desc)) {
            GlassSegmented(
                options = levels.map {
                    stringResource(
                        when (it) {
                            TrackingLevel.OFF -> R.string.tracking_off
                            TrackingLevel.STANDARD -> R.string.tracking_standard
                            TrackingLevel.STRICT -> R.string.tracking_strict
                        },
                    )
                },
                selected = levels.indexOf(s.trackingLevel),
                onSelect = { i -> settings.update { it.copy(trackingLevel = levels[i]) } },
                modifier = Modifier.fillMaxWidth(),
            )
        }

        SettingsCard(stringResource(R.string.privacy_cookies), note = stringResource(R.string.privacy_cookies_desc)) {
            SettingsRadioList(
                options = cookies.map {
                    stringResource(
                        when (it) {
                            CookiePolicy.ALL -> R.string.cookie_all
                            CookiePolicy.NON_TRACKERS -> R.string.cookie_non_trackers
                            CookiePolicy.ISOLATE -> R.string.cookie_isolate
                            CookiePolicy.FIRST_PARTY -> R.string.cookie_first_party
                        },
                    )
                },
                selected = cookies.indexOf(s.cookiePolicy),
                onSelect = { i -> settings.update { it.copy(cookiePolicy = cookies[i]) } },
            )
        }

        SettingsCard(null) {
            SettingsSwitch(stringResource(R.string.privacy_https_only), stringResource(R.string.privacy_https_only_desc), s.httpsOnly) { v ->
                settings.update { it.copy(httpsOnly = v) }
            }
            SettingsDivider()
            SettingsSwitch(stringResource(R.string.privacy_gpc), stringResource(R.string.privacy_gpc_desc), s.globalPrivacyControl) { v ->
                settings.update { it.copy(globalPrivacyControl = v) }
            }
        }

        SettingsCard(stringResource(R.string.privacy_exceptions)) {
            if (s.siteExceptions.isEmpty()) {
                Text(stringResource(R.string.privacy_exceptions_empty), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            s.siteExceptions.sorted().forEach { host ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(host, modifier = Modifier.weight(1f).padding(end = 8.dp))
                    TextButton(onClick = { settings.update { it.withException(host, false) } }) {
                        Text(stringResource(R.string.privacy_remove))
                    }
                }
            }
        }

        SettingsCard(stringResource(R.string.privacy_limits_title), note = stringResource(R.string.privacy_limits))
    }
}

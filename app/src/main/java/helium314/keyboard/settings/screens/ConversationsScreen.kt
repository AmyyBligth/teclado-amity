// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.screens

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import helium314.keyboard.latin.R
import helium314.keyboard.latin.resposta.BlockedApps
import helium314.keyboard.latin.resposta.Conversation
import helium314.keyboard.latin.resposta.ConversationMemory
import helium314.keyboard.latin.resposta.ScreenReader
import helium314.keyboard.latin.resposta.Speaker
import helium314.keyboard.settings.SearchSettingsScreen
import helium314.keyboard.settings.dialogs.ConfirmationDialog
import helium314.keyboard.settings.preferences.Preference
import helium314.keyboard.settings.preferences.SwitchPreference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Turns the screen reader on and off, and shows and deletes what was kept from conversations. */
@Composable
fun ConversationsScreen(onClickBack: () -> Unit) {
    val ctx = LocalContext.current
    var isOn by remember { mutableStateOf(ScreenReader.isOn) }
    var conversations by remember { mutableStateOf(ConversationMemory.all(ctx).reversed()) }
    var showApps by remember { mutableStateOf(false) }
    var showShortcut by remember { mutableStateOf(false) }
    var askConsent by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    var opened by remember { mutableStateOf<Conversation?>(null) }
    fun reload() { conversations = ConversationMemory.all(ctx).reversed() }

    LaunchedEffect(Unit) {
        while (true) { // it is switched outside of the app
            isOn = ScreenReader.isOn
            delay(700)
        }
    }
    if (showApps) return BlockedAppsScreen { showApps = false }

    SearchSettingsScreen(onClickBack = onClickBack, title = stringResource(R.string.screen_title), settings = emptyList()) {
        LazyColumn(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))) {
            item {
                Card(
                    Modifier.fillMaxWidth().padding(12.dp),
                    colors = CardDefaults.cardColors(MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.onErrorContainer)
                ) {
                    Text(stringResource(R.string.screen_explain), Modifier.padding(14.dp))
                }
                if (isOn) Preference(
                    name = stringResource(R.string.screen_turn_off),
                    description = stringResource(R.string.screen_turn_off_summary),
                    onClick = { ScreenReader.turnOff(); isOn = false }
                ) else {
                    Preference(
                        name = stringResource(R.string.screen_turn_on),
                        description = stringResource(R.string.screen_turn_on_summary),
                        onClick = { askConsent = true }
                    )
                    Preference(
                        name = stringResource(R.string.screen_restricted),
                        description = stringResource(R.string.screen_restricted_summary),
                        onClick = { ctx.open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${ctx.packageName}".toUri())) }
                    )
                }
                Preference(
                    name = stringResource(R.string.screen_shortcut),
                    description = stringResource(R.string.screen_shortcut_summary),
                    onClick = { showShortcut = true }
                )
                Preference(
                    name = stringResource(R.string.screen_blocked_apps),
                    description = stringResource(R.string.screen_blocked_apps_summary),
                    onClick = { showApps = true }
                )
                SwitchPreference(
                    name = stringResource(R.string.screen_keep),
                    key = ConversationMemory.PREF_KEEP,
                    default = ConversationMemory.DEFAULT_KEEP,
                    description = stringResource(R.string.screen_keep_summary)
                )
                SwitchPreference(
                    name = stringResource(R.string.screen_send),
                    key = ConversationMemory.PREF_SEND,
                    default = ConversationMemory.DEFAULT_SEND,
                    description = stringResource(R.string.screen_send_summary)
                )
                if (conversations.isNotEmpty())
                    Preference(name = stringResource(R.string.screen_clear), onClick = { confirmClear = true })
                Text(
                    stringResource(R.string.screen_saved, conversations.size),
                    Modifier.padding(16.dp),
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            items(conversations) { conversation ->
                Column(Modifier.fillMaxWidth().clickable { opened = conversation }.padding(horizontal = 16.dp, vertical = 10.dp)) {
                    Text(conversation.contact)
                    Text(
                        remember(conversation.app) { BlockedApps.label(ctx, conversation.app) },
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }
    }
    if (askConsent)
        ConfirmationDialog(
            onDismissRequest = { askConsent = false },
            onConfirmed = { ScreenReader.openSettings(ctx) },
            title = { Text(stringResource(R.string.screen_turn_on)) },
            content = { Text(stringResource(R.string.screen_consent)) }
        )
    if (showShortcut)
        ConfirmationDialog(
            onDismissRequest = { showShortcut = false },
            onConfirmed = { ScreenReader.openSettings(ctx) },
            confirmButtonText = stringResource(R.string.screen_shortcut_open),
            title = { Text(stringResource(R.string.screen_shortcut)) },
            content = { Text(stringResource(R.string.screen_shortcut_steps)) }
        )
    if (confirmClear)
        ConfirmationDialog(
            onDismissRequest = { confirmClear = false },
            onConfirmed = { ConversationMemory.clear(ctx); reload() },
            title = { Text(stringResource(R.string.screen_clear_confirm)) }
        )
    opened?.let { conversation ->
        val me = stringResource(R.string.screen_me)
        ConfirmationDialog(
            onDismissRequest = { opened = null },
            onConfirmed = { ConversationMemory.remove(ctx, conversation); reload() },
            confirmButtonText = stringResource(R.string.screen_delete),
            title = { Text(conversation.contact) },
            content = {
                Text(
                    conversation.lines.joinToString("\n\n") { if (it.who == Speaker.ME) "$me: ${it.text}" else it.text },
                    Modifier.verticalScroll(rememberScrollState())
                )
            }
        )
    }
}

@Composable
private fun BlockedAppsScreen(onClickBack: () -> Unit) {
    val ctx = LocalContext.current
    BackHandler(onBack = onClickBack)
    val apps by produceState(emptyList<BlockedApps.App>()) { value = withContext(Dispatchers.IO) { BlockedApps.installed(ctx) } }
    SearchSettingsScreen(onClickBack = onClickBack, title = stringResource(R.string.screen_blocked_apps), settings = emptyList()) {
        LazyColumn(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))) {
            item { Text(stringResource(R.string.screen_blocked_apps_help), Modifier.padding(16.dp)) }
            items(apps, key = { it.packageName }) { app ->
                var blocked by remember { mutableStateOf(BlockedApps.isBlocked(ctx, app.packageName)) }
                fun change(value: Boolean) {
                    blocked = value
                    BlockedApps.setBlocked(ctx, app.packageName, value)
                }
                Row(
                    Modifier.fillMaxWidth().clickable { change(!blocked) }.padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(app.label, Modifier.weight(1f))
                    Switch(checked = blocked, onCheckedChange = ::change)
                }
            }
        }
    }
}

private fun Context.open(intent: Intent) {
    runCatching { startActivity(intent) }
}

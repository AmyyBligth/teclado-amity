// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import helium314.keyboard.latin.R
import helium314.keyboard.latin.resposta.ReplyMode
import helium314.keyboard.latin.resposta.SentMessage
import helium314.keyboard.latin.resposta.WritingMemory
import helium314.keyboard.settings.SearchSettingsScreen
import helium314.keyboard.settings.dialogs.ConfirmationDialog
import helium314.keyboard.settings.preferences.Preference
import helium314.keyboard.settings.preferences.SwitchPreference

/** Shows everything the keyboard kept from the user's messages, and lets them delete it. */
@Composable
fun WritingScreen(onClickBack: () -> Unit) {
    val ctx = LocalContext.current
    var messages by remember { mutableStateOf(WritingMemory.all(ctx).reversed()) }
    var toRemove by remember { mutableStateOf<SentMessage?>(null) }
    var confirmClear by remember { mutableStateOf(false) }
    fun reload() { messages = WritingMemory.all(ctx).reversed() }

    SearchSettingsScreen(onClickBack = onClickBack, title = stringResource(R.string.writing_title), settings = emptyList()) {
        LazyColumn(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))) {
            item {
                SwitchPreference(
                    name = stringResource(R.string.writing_learn),
                    key = WritingMemory.PREF_LEARN,
                    default = WritingMemory.DEFAULT_LEARN,
                    description = stringResource(R.string.writing_learn_summary),
                )
                if (messages.isNotEmpty())
                    Preference(name = stringResource(R.string.writing_clear), onClick = { confirmClear = true })
                Text(
                    if (messages.isEmpty()) stringResource(R.string.writing_empty) else stringResource(R.string.writing_count, messages.size),
                    Modifier.padding(16.dp),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            items(messages) { message ->
                Column(Modifier.fillMaxWidth().clickable { toRemove = message }.padding(horizontal = 16.dp, vertical = 10.dp)) {
                    Text(message.text)
                    message.suggested?.let { Text(stringResource(R.string.writing_corrected, it), style = MaterialTheme.typography.bodySmall) }
                    val mode = ReplyMode.entries.firstOrNull { it.name == message.mode }
                    if (mode != null) Text(stringResource(mode.label), style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
    if (confirmClear)
        ConfirmationDialog(
            onDismissRequest = { confirmClear = false },
            onConfirmed = { WritingMemory.clear(ctx); reload() },
            title = { Text(stringResource(R.string.writing_clear_confirm)) },
        )
    toRemove?.let { message ->
        ConfirmationDialog(
            onDismissRequest = { toRemove = null },
            onConfirmed = { WritingMemory.remove(ctx, message); reload() },
            title = { Text(stringResource(R.string.writing_remove_one)) },
            content = { Text(message.text) },
        )
    }
}

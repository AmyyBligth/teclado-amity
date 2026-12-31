// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import helium314.keyboard.latin.R
import helium314.keyboard.latin.resposta.AiException
import helium314.keyboard.latin.resposta.AiWriter
import helium314.keyboard.latin.resposta.ReplyMode
import helium314.keyboard.settings.SearchSettingsScreen
import helium314.keyboard.settings.dialogs.TextInputDialog
import helium314.keyboard.settings.preferences.Preference
import kotlinx.coroutines.launch

private data class TestMessage(val text: String, val mode: ReplyMode)

/** Shows what the AI makes of some messages, exactly as "Responder" would. */
@Composable
fun ReplyTestScreen(onClickBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    BackHandler(onBack = onClickBack)
    val samples = stringArrayResource(R.array.ai_test_messages)
        .mapIndexed { i, text -> TestMessage(text, if (i < 5) ReplyMode.PROXIMOS else ReplyMode.CLIENTES) }
    var own by remember { mutableStateOf(emptyList<TestMessage>()) }
    var writeOwn by remember { mutableStateOf(false) }
    var working by remember { mutableStateOf<TestMessage?>(null) }
    val results = remember { mutableStateMapOf<TestMessage, String>() }

    fun test(message: TestMessage) {
        if (working != null) return
        working = message
        scope.launch {
            results[message] = try {
                val replies = AiWriter.reply(ctx, message.text, message.mode, emptyList())
                replies.list.joinToString("\n\n") { reply -> reply.tone?.let { ctx.getString(it.label) + ": " }.orEmpty() + reply.text } +
                    "\n\n" + ctx.getString(R.string.ai_test_model, ctx.getString(replies.model.label))
            } catch (e: AiException) {
                ctx.getString(e.problem.message)
            }
            working = null
        }
    }

    SearchSettingsScreen(onClickBack = onClickBack, title = stringResource(R.string.ai_test), settings = emptyList()) {
        LazyColumn(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))) {
            item {
                Text(stringResource(R.string.ai_test_help), Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium)
                Preference(name = stringResource(R.string.ai_test_own), onClick = { writeOwn = true })
            }
            items(own + samples) { message ->
                Card(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 5.dp).clickable { test(message) }) {
                    Column(Modifier.padding(14.dp)) {
                        Text(stringResource(message.mode.label), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        Text(message.text)
                        val result = if (working == message) stringResource(R.string.resposta_working) else results[message]
                        if (result != null) SelectionContainer {
                            Text(result, Modifier.padding(top = 10.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
    if (writeOwn)
        TextInputDialog(
            onDismissRequest = { writeOwn = false },
            onConfirmed = { text ->
                // both ways of talking, the user taps the one to see
                val added = ReplyMode.entries.map { TestMessage(text.trim(), it) }
                own = added + (own - added.toSet())
            },
            title = { Text(stringResource(R.string.ai_test_own)) },
            singleLine = false
        )
}

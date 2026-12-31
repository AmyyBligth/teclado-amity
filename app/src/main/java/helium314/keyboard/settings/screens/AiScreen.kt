// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.screens

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.core.net.toUri
import helium314.keyboard.compat.ClipboardManagerCompat
import helium314.keyboard.latin.R
import helium314.keyboard.latin.database.ClipboardDao
import helium314.keyboard.latin.resposta.AiModel
import helium314.keyboard.latin.resposta.AiProblem
import helium314.keyboard.latin.resposta.AiSettings
import helium314.keyboard.latin.resposta.ApiKeyStore
import helium314.keyboard.latin.resposta.ReplyMode
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.settings.SearchSettingsScreen
import helium314.keyboard.settings.dialogs.InfoDialog
import helium314.keyboard.settings.dialogs.ListPickerDialog
import helium314.keyboard.settings.dialogs.TextInputDialog
import helium314.keyboard.settings.preferences.Preference
import helium314.keyboard.settings.preferences.PreferenceCategory
import helium314.keyboard.settings.preferences.SwitchPreference
import kotlinx.coroutines.delay

@Composable
fun AiScreen(onClickBack: () -> Unit) {
    val ctx = LocalContext.current
    var hasKey by remember { mutableStateOf(ApiKeyStore.hasKey(ctx)) }
    var model by remember { mutableStateOf(AiSettings.chosenModel(ctx)) }
    var used by remember { mutableIntStateOf(AiSettings.usedToday(ctx)) }
    var editKey by remember { mutableStateOf(false) }
    var pickModel by remember { mutableStateOf(false) }
    var editExamples by remember { mutableStateOf<ReplyMode?>(null) }
    var editPersona by remember { mutableStateOf(false) }
    var editAbout by remember { mutableStateOf(false) }
    var showTest by remember { mutableStateOf(false) }
    var info by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        while (true) { // the key may be saved in another window of the settings
            delay(1000)
            hasKey = ApiKeyStore.hasKey(ctx)
        }
    }

    if (showTest) return ReplyTestScreen {
        showTest = false
        used = AiSettings.usedToday(ctx)
    }

    SearchSettingsScreen(onClickBack = onClickBack, title = stringResource(R.string.ai_title), settings = emptyList()) {
        Column(Modifier.verticalScroll(rememberScrollState()).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))) {
            Card(
                Modifier.fillMaxWidth().padding(12.dp),
                colors = CardDefaults.cardColors(MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.onErrorContainer)
            ) {
                Text(stringResource(R.string.ai_warning), Modifier.padding(14.dp))
            }
            Text(
                stringResource(R.string.ai_what_is_sent),
                Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                style = MaterialTheme.typography.bodyMedium
            )
            Preference(
                name = stringResource(R.string.ai_key),
                description = stringResource(if (hasKey) R.string.ai_key_saved else R.string.ai_key_none),
                onClick = { editKey = true }
            )
            Preference(
                name = stringResource(R.string.ai_get_key),
                description = stringResource(R.string.ai_get_key_summary),
                onClick = {
                    try {
                        ctx.startActivity(Intent(Intent.ACTION_VIEW, "https://aistudio.google.com/apikey".toUri()))
                    } catch (_: Exception) {
                        info = "aistudio.google.com/apikey"
                    }
                }
            )
            Preference(name = stringResource(R.string.ai_model), description = stringResource(model?.label ?: R.string.ai_model_automatic_summary), onClick = { pickModel = true })
            Preference(
                name = stringResource(R.string.ai_test),
                description = stringResource(R.string.ai_test_summary),
                onClick = { if (hasKey) showTest = true else info = ctx.getString(AiProblem.NO_KEY.message) }
            )
            Text(
                stringResource(R.string.ai_used, used),
                Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                style = MaterialTheme.typography.bodySmall
            )
            PreferenceCategory(stringResource(R.string.ai_examples))
            Preference(
                name = stringResource(R.string.ai_persona),
                description = remember(editPersona) { AiSettings.persona(ctx).lineSequence().firstOrNull { it.isNotBlank() } }
                    ?: stringResource(R.string.ai_persona_summary),
                onClick = { editPersona = true }
            )
            Preference(
                name = stringResource(R.string.ai_about),
                description = remember(editAbout) { AiSettings.about(ctx).lineSequence().firstOrNull { it.isNotBlank() } }
                    ?: stringResource(R.string.ai_about_summary),
                onClick = { editAbout = true }
            )
            ReplyMode.entries.forEach { mode ->
                Preference(
                    name = stringResource(R.string.ai_examples_mode, stringResource(mode.label)),
                    // read again after the dialog closes
                    description = remember(editExamples) { AiSettings.examples(ctx, mode).lineSequence().firstOrNull { it.isNotBlank() } },
                    onClick = { editExamples = mode }
                )
            }
            SwitchPreference(
                name = stringResource(R.string.ai_send_learned),
                key = AiSettings.PREF_SEND_LEARNED,
                default = AiSettings.DEFAULT_SEND_LEARNED,
                description = stringResource(R.string.ai_send_learned_summary)
            )
        }
    }
    if (editKey)
        TextInputDialog(
            onDismissRequest = { editKey = false },
            onConfirmed = { text ->
                val key = text.trim()
                if (ApiKeyStore.save(ctx, key)) forgetCopiedKey(ctx, key)
                else Toast.makeText(ctx, R.string.ai_key_failed, Toast.LENGTH_LONG).show()
                hasKey = ApiKeyStore.hasKey(ctx)
            },
            title = { Text(stringResource(R.string.ai_key)) },
            description = { Text(stringResource(R.string.ai_key_help)) },
            keyboardType = KeyboardType.Password, // so that no keyboard learns it
            neutralButtonText = if (hasKey) stringResource(R.string.ai_key_delete) else null,
            onNeutral = { ApiKeyStore.delete(ctx); hasKey = false },
            checkTextValid = { text -> text.trim().let { it.length >= 20 && it.none { c -> c.isWhitespace() || c.code !in 33..126 } } }
        )
    if (pickModel)
        ListPickerDialog(
            onDismissRequest = { pickModel = false },
            items = listOf(AUTOMATIC) + AiModel.entries.map { it.id },
            onItemSelected = { id ->
                ctx.prefs().edit { putString(AiSettings.PREF_MODEL, id) }
                model = AiSettings.chosenModel(ctx)
            },
            selectedItem = model?.id ?: AUTOMATIC,
            title = { Text(stringResource(R.string.ai_model)) },
            getItemName = { id -> stringResource(AiModel.entries.firstOrNull { it.id == id }?.label ?: R.string.ai_model_automatic) }
        )
    if (editPersona)
        TextInputDialog(
            onDismissRequest = { editPersona = false },
            onConfirmed = { ctx.prefs().edit { putString(AiSettings.PREF_PERSONA, it.trim()) } },
            title = { Text(stringResource(R.string.ai_persona)) },
            description = { Text(stringResource(R.string.ai_persona_help)) },
            initialText = AiSettings.persona(ctx),
            singleLine = false,
            checkTextValid = { it.length <= 6000 }
        )
    if (editAbout)
        TextInputDialog(
            onDismissRequest = { editAbout = false },
            onConfirmed = { ctx.prefs().edit { putString(AiSettings.PREF_ABOUT, it.trim()) } },
            title = { Text(stringResource(R.string.ai_about)) },
            description = { Text(stringResource(R.string.ai_about_help)) },
            initialText = AiSettings.about(ctx),
            singleLine = false,
            checkTextValid = { it.length <= 6000 }
        )
    editExamples?.let { mode ->
        TextInputDialog(
            onDismissRequest = { editExamples = null },
            onConfirmed = { ctx.prefs().edit { putString(AiSettings.examplesKey(mode), it.trim()) } },
            title = { Text(stringResource(R.string.ai_examples_mode, stringResource(mode.label))) },
            description = { Text(stringResource(R.string.ai_examples_help)) },
            initialText = AiSettings.examples(ctx, mode),
            singleLine = false,
            checkTextValid = { it.length <= 6000 }
        )
    }
    info?.let { InfoDialog(it) { info = null } }
}

private const val AUTOMATIC = "automatic"

/** a pasted key would otherwise stay in the clipboard and its history */
private fun forgetCopiedKey(context: Context, key: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    if (clipboard.primaryClip?.getItemAt(0)?.text?.trim()?.toString() == key) ClipboardManagerCompat.clearPrimaryClip(clipboard)
    val history = ClipboardDao.getInstance(context) ?: return
    (history.count() - 1 downTo 0).forEach { if (history.getAt(it).text?.trim() == key) history.deleteClipAt(it) }
}

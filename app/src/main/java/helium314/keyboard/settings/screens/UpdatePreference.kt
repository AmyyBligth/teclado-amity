// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.screens

import android.content.Intent
import android.provider.Settings
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.net.toUri
import helium314.keyboard.latin.BuildConfig
import helium314.keyboard.latin.R
import helium314.keyboard.latin.resposta.NewVersion
import helium314.keyboard.latin.resposta.Updater
import helium314.keyboard.settings.dialogs.ConfirmationDialog
import helium314.keyboard.settings.preferences.Preference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
fun UpdatePreference() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var found by remember { mutableStateOf<NewVersion?>(null) }
    var askPermission by remember { mutableStateOf(false) }

    fun run(failure: Int, block: suspend () -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                status = ctx.getString(failure)
            } finally {
                busy = false
            }
        }
    }

    fun check() = run(R.string.update_check_failed) {
        status = ctx.getString(R.string.update_checking)
        found = Updater.check()
        status = if (found == null) ctx.getString(R.string.update_none, BuildConfig.VERSION_NAME) else null
    }

    fun update(version: NewVersion) {
        if (!Updater.mayInstall(ctx)) {
            askPermission = true
            return
        }
        run(R.string.update_download_failed) {
            status = ctx.getString(R.string.update_downloading, 0)
            val file = Updater.download(ctx, version) { status = ctx.getString(R.string.update_downloading, it) }
            status = ctx.getString(R.string.update_confirm)
            Updater.install(ctx, file)
        }
    }

    Preference(
        name = stringResource(R.string.update_title),
        description = status ?: stringResource(R.string.update_summary, BuildConfig.VERSION_NAME),
        onClick = ::check,
        icon = R.drawable.ic_update
    )
    found?.let { version ->
        ConfirmationDialog(
            onDismissRequest = { found = null },
            onConfirmed = { update(version) },
            title = { Text(stringResource(R.string.update_found, version.name)) },
            content = { Text(version.notes) },
            confirmButtonText = stringResource(R.string.update_now)
        )
    }
    if (askPermission)
        ConfirmationDialog(
            onDismissRequest = { askPermission = false },
            onConfirmed = {
                runCatching {
                    ctx.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, "package:${ctx.packageName}".toUri()))
                }
            },
            content = { Text(stringResource(R.string.update_permission)) }
        )
}

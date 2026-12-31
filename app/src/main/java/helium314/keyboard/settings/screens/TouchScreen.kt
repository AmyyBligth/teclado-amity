// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import helium314.keyboard.latin.R
import helium314.keyboard.latin.resposta.TouchLearner
import helium314.keyboard.latin.resposta.TouchModel
import helium314.keyboard.settings.SearchSettingsScreen
import helium314.keyboard.settings.dialogs.ConfirmationDialog
import helium314.keyboard.settings.preferences.Preference
import helium314.keyboard.settings.preferences.SwitchPreference
import kotlin.math.abs

/** Teaches the keyboard where the user's finger lands. */
@Composable
fun TouchScreen(onClickBack: () -> Unit) {
    val ctx = LocalContext.current
    var training by remember { mutableStateOf(false) }
    var done by remember { mutableStateOf(false) }
    var confirmForget by remember { mutableStateOf(false) }
    var learned by remember { mutableStateOf(TouchLearner.load(ctx)) }

    if (training) return TouchExercise { finished ->
        training = false
        done = finished
        learned = TouchLearner.load(ctx)
    }

    SearchSettingsScreen(onClickBack = onClickBack, title = stringResource(R.string.touch_title), settings = emptyList()) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
            Text(
                (if (done) stringResource(R.string.touch_done) + "\n\n" else "") + tendency(learned),
                Modifier.padding(16.dp),
            )
            Preference(
                name = stringResource(R.string.touch_start),
                description = stringResource(R.string.touch_start_summary),
                onClick = { training = true },
            )
            SwitchPreference(
                name = stringResource(R.string.touch_learn),
                key = TouchLearner.PREF_LEARN,
                default = TouchLearner.DEFAULT_LEARN,
                description = stringResource(R.string.touch_learn_summary),
            ) { TouchLearner.load(ctx) }
            SwitchPreference(
                name = stringResource(R.string.touch_expect),
                key = TouchLearner.PREF_EXPECT,
                default = TouchLearner.DEFAULT_EXPECT,
                description = stringResource(R.string.touch_expect_summary),
            ) { TouchLearner.load(ctx) }
            if (learned.taps > 0)
                Preference(name = stringResource(R.string.touch_forget), onClick = { confirmForget = true })
        }
    }
    if (confirmForget)
        ConfirmationDialog(
            onDismissRequest = { confirmForget = false },
            onConfirmed = { TouchLearner.forget(ctx); done = false; learned = TouchLearner.load(ctx) },
            title = { Text(stringResource(R.string.touch_forget_confirm)) },
        )
}

@Composable
private fun tendency(model: TouchModel): String {
    if (model.taps < 30) return stringResource(R.string.touch_none)
    val (x, y) = model.general
    val side = if (abs(x) < 0.06f) null else stringResource(if (x < 0) R.string.touch_left else R.string.touch_right)
    val height = if (abs(y) < 0.06f) null else stringResource(if (y < 0) R.string.touch_up else R.string.touch_down)
    val both = if (side != null && height != null) stringResource(R.string.touch_and, side, height) else side ?: height
    return if (both == null) stringResource(R.string.touch_centered) else stringResource(R.string.touch_tendency, both)
}

@Composable
private fun TouchExercise(onEnd: (finished: Boolean) -> Unit) {
    val ctx = LocalContext.current
    val softKeyboard = LocalSoftwareKeyboardController.current
    val sentences = stringArrayResource(R.array.touch_sentences)
    val focus = remember { FocusRequester() }
    var number by remember { mutableIntStateOf(0) }
    val sentence = sentences[number]
    val position = TouchLearner.exercisePosition.coerceAtMost(sentence.length)
    BackHandler { onEnd(false) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_STOP) onEnd(false) }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            TouchLearner.stopExercise(ctx)
        }
    }
    LaunchedEffect(number) {
        TouchLearner.startExercise(sentence)
        focus.requestFocus()
        softKeyboard?.show()
    }
    LaunchedEffect(TouchLearner.exercisePosition) {
        if (TouchLearner.exercise == sentence && TouchLearner.exercisePosition >= sentence.length) {
            if (number < sentences.lastIndex) number++ else onEnd(true)
        }
    }
    SearchSettingsScreen(onClickBack = { onEnd(false) }, title = stringResource(R.string.touch_title), settings = emptyList()) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Text(stringResource(R.string.touch_step, number + 1, sentences.size), style = MaterialTheme.typography.labelLarge)
            LinearProgressIndicator(
                progress = { (number + position / sentence.length.toFloat()) / sentences.size },
                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
            )
            Text(
                buildAnnotatedString {
                    withStyle(SpanStyle(color = MaterialTheme.colorScheme.outline)) { append(sentence.take(position)) }
                    if (position < sentence.length) withStyle(SpanStyle(
                        color = MaterialTheme.colorScheme.onPrimary, background = MaterialTheme.colorScheme.primary
                    )) { append(sentence[position].let { if (it == ' ') '␣' else it }) }
                    append(sentence.drop(position + 1))
                },
                style = MaterialTheme.typography.headlineSmall,
            )
            Text(stringResource(R.string.touch_help), Modifier.padding(top = 16.dp), style = MaterialTheme.typography.bodyMedium)
            // only keeps the keyboard open, the taps go to TouchLearner
            BasicTextField(
                value = "", onValueChange = { },
                modifier = Modifier.height(1.dp).focusRequester(focus),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false),
            )
        }
    }
}

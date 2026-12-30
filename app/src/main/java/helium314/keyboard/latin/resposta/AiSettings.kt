// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.resposta

import android.content.Context
import androidx.core.content.edit
import helium314.keyboard.latin.R
import helium314.keyboard.latin.utils.prefs
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** [thinking] is the lowest level each model accepts: a chat reply should come fast */
enum class AiModel(val id: String, val label: Int, val thinking: String) {
    FLASH_LITE_35("gemini-3.5-flash-lite", R.string.ai_model_35_lite, "minimal"),
    FLASH_LITE_31("gemini-3.1-flash-lite", R.string.ai_model_31_lite, "minimal"),
    FLASH_36("gemini-3.6-flash", R.string.ai_model_36, "minimal"),
    FLASH_38("gemini-3.8-flash", R.string.ai_model_38, "low"),
    HELIUM("gemini-helium", R.string.ai_model_helium, "minimal"),
}

object AiSettings {
    const val PREF_MODEL = "resposta_ai_model"
    const val PREF_SEND_LEARNED = "resposta_send_learned"
    const val DEFAULT_SEND_LEARNED = false
    private const val PREF_COUNT_DAY = "resposta_count_day"
    private const val PREF_COUNT = "resposta_count"

    fun model(context: Context) =
        AiModel.entries.firstOrNull { it.id == context.prefs().getString(PREF_MODEL, null) } ?: AiModel.FLASH_LITE_35

    fun examplesKey(mode: ReplyMode) = "resposta_examples_" + mode.name.lowercase(Locale.US)

    fun defaultExamples(context: Context, mode: ReplyMode) = context.getString(
        if (mode == ReplyMode.PROXIMOS) R.string.ai_examples_close_default else R.string.ai_examples_clients_default
    )

    fun examples(context: Context, mode: ReplyMode): String =
        context.prefs().getString(examplesKey(mode), null) ?: defaultExamples(context, mode)

    /** the texts a build comes with become the user's own, a later version may come without them */
    fun keepExamples(context: Context) {
        ReplyMode.entries.forEach { mode ->
            val text = defaultExamples(context, mode)
            if (text.isNotBlank() && !context.prefs().contains(examplesKey(mode)))
                context.prefs().edit { putString(examplesKey(mode), text) }
        }
    }

    /** only what the user allowed to leave the phone */
    fun learnedToSend(context: Context, mode: ReplyMode): List<String> {
        if (!context.prefs().getBoolean(PREF_SEND_LEARNED, DEFAULT_SEND_LEARNED)) return emptyList()
        return WritingMemory.all(context).filter { it.mode == mode.name }.takeLast(MAX_LEARNED).map { it.text }
    }

    // Google resets the daily limit at midnight in California
    private fun googleDay() = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        .apply { timeZone = TimeZone.getTimeZone("America/Los_Angeles") }.format(Date())

    fun usedToday(context: Context): Int {
        val prefs = context.prefs()
        return if (prefs.getString(PREF_COUNT_DAY, null) == googleDay()) prefs.getInt(PREF_COUNT, 0) else 0
    }

    fun countRequest(context: Context) {
        val count = usedToday(context) + 1
        context.prefs().edit { putString(PREF_COUNT_DAY, googleDay()); putInt(PREF_COUNT, count) }
    }

    private const val MAX_LEARNED = 15
}

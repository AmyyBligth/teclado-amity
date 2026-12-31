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

/** [thinking] is the lowest level each model accepts, for what has to be fast */
enum class AiModel(val id: String, val label: Int, val thinking: String) {
    FLASH_LITE_35("gemini-3.5-flash-lite", R.string.ai_model_35_lite, "minimal"),
    FLASH_LITE_31("gemini-3.1-flash-lite", R.string.ai_model_31_lite, "minimal"),
    FLASH_36("gemini-3.6-flash", R.string.ai_model_36, "minimal"),
    FLASH_38("gemini-3.8-flash", R.string.ai_model_38, "low"),
    HELIUM("gemini-helium", R.string.ai_model_helium, "minimal"),
}

object AiSettings {
    const val PREF_MODEL = "resposta_ai_model_2" // the older key was chosen when nothing was automatic
    const val PREF_PERSONA = "resposta_persona"
    const val PREF_ABOUT = "resposta_about"
    const val PREF_SEND_LEARNED = "resposta_send_learned"
    const val DEFAULT_SEND_LEARNED = false
    private const val PREF_COUNT_DAY = "resposta_count_day"
    private const val PREF_COUNT = "resposta_count"
    private const val PREF_SKIP_DAY = "resposta_skip_day"
    private const val PREF_SKIP = "resposta_skip"
    // each model has its own free limit
    private val BEST_FIRST = listOf(AiModel.FLASH_38, AiModel.FLASH_36, AiModel.FLASH_LITE_35)
    private val SIMPLE = listOf(AiModel.FLASH_LITE_35, AiModel.FLASH_LITE_31)

    /** the model the user wants, null to use the best one that still answers */
    fun chosenModel(context: Context) = AiModel.entries.firstOrNull { it.id == context.prefs().getString(PREF_MODEL, null) }

    fun modelsForReply(context: Context) = models(context, BEST_FIRST)

    /** translating is easy, it must not use up the few requests of the better models */
    fun modelsForTranslation(context: Context) = models(context, SIMPLE)

    private fun models(context: Context, automatic: List<AiModel>): List<AiModel> {
        chosenModel(context)?.let { return listOf(it) }
        val skipped = skippedToday(context)
        return automatic.filterNot { it.id in skipped }.ifEmpty { listOf(automatic.last()) }
    }

    private fun skippedToday(context: Context): Set<String> {
        val prefs = context.prefs()
        return if (prefs.getString(PREF_SKIP_DAY, null) == googleDay()) prefs.getStringSet(PREF_SKIP, null).orEmpty() else emptySet()
    }

    fun skipToday(context: Context, model: AiModel) {
        val skipped = skippedToday(context) + model.id
        context.prefs().edit { putString(PREF_SKIP_DAY, googleDay()); putStringSet(PREF_SKIP, skipped) }
    }

    /** who the user is and how they talk, written by them, only on this phone and in what is sent for a reply */
    fun persona(context: Context) = context.prefs().getString(PREF_PERSONA, null).orEmpty()

    /** facts and opinions of the user that a reply may use, written by them */
    fun about(context: Context) = context.prefs().getString(PREF_ABOUT, null).orEmpty()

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
        if (!maySendLearned(context)) return emptyList()
        return WritingMemory.all(context).filter { it.mode == mode.name && it.suggested == null }.takeLast(MAX_LEARNED).map { it.text }
    }

    /** replies the user changed before sending, only if they may leave the phone */
    fun correctionsToSend(context: Context, mode: ReplyMode): List<Correction> {
        if (!maySendLearned(context)) return emptyList()
        return WritingMemory.all(context).filter { it.mode == mode.name }
            .mapNotNull { message -> message.suggested?.let { Correction(it, message.text) } }.takeLast(MAX_CORRECTIONS)
    }

    private fun maySendLearned(context: Context) = context.prefs().getBoolean(PREF_SEND_LEARNED, DEFAULT_SEND_LEARNED)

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
    private const val MAX_CORRECTIONS = 12
}

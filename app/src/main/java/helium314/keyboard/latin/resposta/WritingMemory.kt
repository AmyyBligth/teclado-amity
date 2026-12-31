// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.resposta

import android.content.Context
import android.util.AtomicFile
import helium314.keyboard.latin.utils.Log
import helium314.keyboard.latin.utils.prefs
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
data class SentMessage(val text: String, val mode: String, val time: Long, val suggested: String? = null)

/** [suggested] by the AI, [sent] is what the user made of it */
data class Correction(val suggested: String, val sent: String)

/** Messages the user sent, kept only inside the app's private storage, so replies can follow their writing. */
object WritingMemory {
    const val PREF_LEARN = "resposta_learn_writing"
    const val DEFAULT_LEARN = true
    const val MAX_MESSAGES = 500
    private const val MAX_LENGTH = 500

    // only chat apps: text typed into browsers, banks, notes etc. is never stored
    val CHAT_APPS = setOf(
        "com.whatsapp", "com.whatsapp.w4b", "com.instagram.android", "com.instagram.barcelona",
        "org.telegram.messenger", "org.telegram.messenger.web", "com.facebook.orca", "com.discord",
        "com.google.android.apps.messaging", "com.samsung.android.messaging", "org.thoughtcrime.securesms",
    )

    private val privatePatterns = listOf(
        Regex("(?:\\d[\\s.\\-/]?){5,}"), // codes, documents, cards, phone numbers
        Regex("\\S+@\\S+\\.\\S+"),
        Regex("https?://", RegexOption.IGNORE_CASE),
        Regex("\\b(senhas?|password|pix|cpf|cart[ãa]o|c[óo]digo|pin|cvv)\\b", RegexOption.IGNORE_CASE),
    )

    private val json = Json { ignoreUnknownKeys = true }
    private var cache: List<SentMessage>? = null

    private fun file(context: Context) = AtomicFile(File(context.filesDir, "minha_escrita.json"))

    fun isEnabled(context: Context) = context.prefs().getBoolean(PREF_LEARN, DEFAULT_LEARN)

    fun isStorable(text: String): Boolean {
        val trimmed = text.trim()
        return trimmed.length in 2..MAX_LENGTH && trimmed.any { it.isLetter() } && privatePatterns.none { it.containsMatchIn(trimmed) }
    }

    /** filling in a gap says nothing about how the user writes */
    fun isCorrection(suggested: String, sent: String): Boolean {
        val withGapsFilled = suggested.split(ReplyController.GAP).joinToString("[\\s\\S]*") { Regex.escape(it) }
        return !Regex(withGapsFilled).matches(sent)
    }

    @Synchronized
    fun all(context: Context): List<SentMessage> {
        cache?.let { return it }
        val file = file(context)
        val loaded = if (!file.baseFile.exists()) emptyList()
        else try {
            json.decodeFromString<List<SentMessage>>(file.readFully().decodeToString())
        } catch (e: Exception) {
            Log.w("WritingMemory", "could not read stored messages", e)
            emptyList()
        }
        cache = loaded
        return loaded
    }

    /** @param suggested the reply of the AI that the user changed into [text] */
    @Synchronized
    fun add(context: Context, text: String, mode: ReplyMode, suggested: String? = null) {
        if (!isEnabled(context) || !isStorable(text)) return
        val message = SentMessage(text.trim(), mode.name, System.currentTimeMillis(),
            suggested?.trim()?.takeIf { isCorrection(it, text.trim()) && isStorable(it) })
        // a repeated "ok" should not push out more useful messages
        save(context, all(context).filterNot { it.text == message.text && it.mode == message.mode } + message)
    }

    @Synchronized
    fun remove(context: Context, message: SentMessage) = save(context, all(context) - message)

    @Synchronized
    fun clear(context: Context) = save(context, emptyList())

    private fun save(context: Context, messages: List<SentMessage>) {
        val kept = messages.takeLast(MAX_MESSAGES)
        cache = kept
        val file = file(context)
        try {
            val out = file.startWrite()
            try {
                out.write(json.encodeToString(kept).encodeToByteArray())
                file.finishWrite(out)
            } catch (e: Exception) {
                file.failWrite(out)
                throw e
            }
        } catch (e: Exception) {
            Log.w("WritingMemory", "could not store messages", e)
        }
    }
}

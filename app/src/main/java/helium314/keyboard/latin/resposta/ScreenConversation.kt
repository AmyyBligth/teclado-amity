// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.resposta

import kotlinx.serialization.Serializable

enum class Speaker { ME, OTHER, UNKNOWN }

@Serializable
data class ChatLine(val who: Speaker, val text: String)

/** [contact] is the title of the chat, null if none was found */
class ScreenConversation(val contact: String?, val lines: List<ChatLine>)

/** A text on the screen. [inList] tells whether it is inside the main scrolling list. */
class ScreenText(
    val text: String, val id: String, val left: Int, val top: Int, val right: Int, val bottom: Int, val inList: Boolean
)

/** Guesses from positions which texts are messages, who wrote them and who the chat is with. */
object ScreenParser {
    private const val MAX_LINES = 40
    private const val MAX_LINE_LENGTH = 1000
    private val TITLE_ID = Regex("(contact_name|conversation_title|header_title|thread_title|toolbar_title|action_bar_title|chat_title|^title)$")
    private val NOISE_ID = Regex("(date|time|timestamp|status|reaction|divider|quoted|unread|duration|forwarded)")
    private val NOISE_TEXT = Regex(
        "(\\W*\\d{1,2}[:h]\\d{2}(\\s?[ap]\\.?m\\.?)?\\W*|hoje|ontem|today|yesterday|lida|lido|vista|visto|enviada|enviado|entregue" +
            "|editada|editado|encaminhada|online|\\d{1,3}|(segunda|terça|quarta|quinta|sexta)-feira|sábado|domingo" +
            "|\\d{1,2} de \\p{L}+( de \\d{4})?|\\d{1,2}/\\d{1,2}(/\\d{2,4})?)",
        RegexOption.IGNORE_CASE
    )

    /** @param left,top,right,bottom the bounds of the app's window */
    fun parse(texts: List<ScreenText>, left: Int, top: Int, right: Int, bottom: Int): ScreenConversation {
        val width = (right - left).coerceAtLeast(1)
        val hasList = texts.any { it.inList }
        val header = texts.filter {
            !it.inList && it.bottom <= top + (bottom - top) * 0.22 && it.text.trim().length in 1..60 && !NOISE_TEXT.matches(it.text.trim())
        }
        val title = header.firstOrNull { TITLE_ID.containsMatchIn(it.id) } ?: header.minWithOrNull(compareBy({ it.top }, { it.left }))

        val lines = mutableListOf<ChatLine>()
        var sender: String? = null
        texts.filter { if (hasList) it.inList else title == null || it.top >= title.bottom }
            .sortedWith(compareBy({ it.top }, { it.left }))
            .forEach {
                val text = it.text.trim().take(MAX_LINE_LENGTH)
                if (text.isEmpty() || NOISE_TEXT.matches(text)) return@forEach
                if ("name_in_group" in it.id) {
                    sender = text
                    return@forEach
                }
                if (NOISE_ID.containsMatchIn(it.id)) return@forEach
                val who = speaker((it.left - left).toFloat() / width, (right - it.right).toFloat() / width)
                val name = sender?.takeIf { who != Speaker.ME }
                sender = null
                lines += ChatLine(who, if (name == null) text else "$name: $text")
            }
        return ScreenConversation(title?.text?.trim(), lines.takeLast(MAX_LINES))
    }

    /** chat apps put the user's own messages on the right */
    private fun speaker(gapLeft: Float, gapRight: Float) = when {
        gapRight < 0.25f && gapLeft - gapRight > 0.06f -> Speaker.ME
        gapLeft < 0.22f && gapRight > 0.03f -> Speaker.OTHER
        else -> Speaker.UNKNOWN
    }
}

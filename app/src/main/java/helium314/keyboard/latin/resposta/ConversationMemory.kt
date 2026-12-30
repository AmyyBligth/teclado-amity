// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.resposta

import android.content.Context
import helium314.keyboard.latin.utils.Log
import helium314.keyboard.latin.utils.prefs
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class Conversation(val app: String, val contact: String, val lines: List<ChatLine>, val time: Long)

/** What was said with whom, kept encrypted and only on this phone, so replies know what a chat is about. */
object ConversationMemory {
    const val PREF_KEEP = "resposta_keep_conversations"
    const val PREF_SEND = "resposta_send_conversations"
    const val DEFAULT_KEEP = true
    const val DEFAULT_SEND = true
    const val MAX_CONVERSATIONS = 100
    const val MAX_LINES = 60
    private const val MAX_SENT = 15

    private val file = EncryptedFile("conversas", "resposta_conversas")
    private val json = Json { ignoreUnknownKeys = true }
    private var cache: List<Conversation>? = null

    fun isEnabled(context: Context) = context.prefs().getBoolean(PREF_KEEP, DEFAULT_KEEP)

    /** the newest is the last one */
    @Synchronized
    fun all(context: Context): List<Conversation> {
        cache?.let { return it }
        val loaded = file.read(context)?.let {
            try {
                json.decodeFromString<List<Conversation>>(it)
            } catch (e: Exception) {
                Log.w("ConversationMemory", "could not read conversations: ${e.javaClass.simpleName}")
                null
            }
        } ?: emptyList()
        cache = loaded
        return loaded
    }

    @Synchronized
    fun add(context: Context, app: String, contact: String, lines: List<ChatLine>) {
        val storable = lines.filter { WritingMemory.isStorable(it.text) }
        if (!isEnabled(context) || contact.isBlank() || storable.isEmpty()) return
        val (same, others) = all(context).partition { it.app == app && it.contact == contact }
        val merged = merge(same.firstOrNull()?.lines.orEmpty(), storable).takeLast(MAX_LINES)
        save(context, (others + Conversation(app, contact, merged, System.currentTimeMillis())).takeLast(MAX_CONVERSATIONS))
    }

    /** what is known from before the part that is on the screen, if the user lets it leave the phone */
    fun earlierToSend(context: Context, app: String, contact: String?, onScreen: List<ChatLine>): List<ChatLine> {
        if (!context.prefs().getBoolean(PREF_SEND, DEFAULT_SEND)) return emptyList()
        val stored = all(context).firstOrNull { it.app == app && it.contact == contact } ?: return emptyList()
        val visible = onScreen.mapTo(HashSet()) { it.text }
        return stored.lines.filterNot { it.text in visible }.takeLast(MAX_SENT)
    }

    @Synchronized
    fun remove(context: Context, conversation: Conversation) =
        save(context, all(context).filterNot { it.app == conversation.app && it.contact == conversation.contact })

    @Synchronized
    fun clear(context: Context) {
        cache = emptyList()
        file.delete(context)
    }

    /** the screen shows a part of the chat that usually overlaps with what was seen before */
    fun merge(old: List<ChatLine>, new: List<ChatLine>): List<ChatLine> {
        val overlap = (minOf(old.size, new.size) downTo 1).firstOrNull { old.takeLast(it) == new.take(it) }
        if (overlap != null) return old + new.drop(overlap)
        val known = old.toHashSet()
        return old + new.filterNot { it in known }
    }

    private fun save(context: Context, conversations: List<Conversation>) {
        cache = conversations
        file.save(context, json.encodeToString(conversations))
    }
}

// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.resposta

import android.app.Application
import androidx.core.content.edit
import helium314.keyboard.latin.utils.prefs
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class ConversaTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private fun other(text: String) = ChatLine(Speaker.OTHER, text)
    private fun me(text: String) = ChatLine(Speaker.ME, text)

    // a 1000 x 2000 window
    private fun text(text: String, left: Int, top: Int, right: Int, id: String = "", inList: Boolean = true) =
        ScreenText(text, id, left, top, right, top + 50, inList)

    private fun parse(vararg texts: ScreenText) = ScreenParser.parse(texts.toList(), 0, 0, 1000, 2000)

    @Test fun whatsappScreen() {
        val screen = parse(
            text("online", 150, 130, 300, "conversation_contact_status", false),
            text("Bia", 150, 80, 250, "conversation_contact_name", false),
            text("Hoje", 450, 300, 550, "conversation_row_date_divider"),
            text("Tu vem hoje?", 40, 400, 350, "message_text"),
            text("19:02", 360, 420, 420, "date"),
            text("Não sei ainda", 600, 500, 850, "message_text"),
            text("uma mensagem comprida que ocupa a linha toda", 220, 600, 960, "message_text"),
            text("outra comprida, mas de quem me escreveu", 40, 700, 780, "message_text"),
        )
        assertEquals("Bia", screen.contact)
        assertEquals(
            listOf(
                other("Tu vem hoje?"), me("Não sei ainda"), me("uma mensagem comprida que ocupa a linha toda"),
                other("outra comprida, mas de quem me escreveu")
            ), screen.lines
        )
    }

    @Test fun groupAndPlainScreens() {
        val group = parse(text("Família", 150, 80, 300, "title", false), text("Léo", 120, 400, 180, "name_in_group_tv"), text("quem leva o bolo?", 120, 460, 480))
        assertEquals(listOf(other("Léo: quem leva o bolo?")), group.lines)
        val plain = parse(text("Suporte", 20, 60, 200, inList = false), text("Seu pedido saiu", 20, 900, 400, inList = false))
        assertEquals("Suporte", plain.contact)
        assertEquals(listOf(other("Seu pedido saiu")), plain.lines)
        assertNull(parse().contact)
        // messages of a short chat start right below the title
        val short = parse(text("Suporte", 20, 60, 200, inList = false), text("Oi", 20, 200, 80, inList = false), text("Olá", 900, 280, 980, inList = false))
        assertEquals(listOf(other("Oi"), me("Olá")), short.lines)
    }

    @Test fun overlappingScreensAreJoined() {
        val old = listOf(other("a"), me("b"), other("c"))
        assertEquals(old + me("d"), ConversationMemory.merge(old, listOf(me("b"), other("c"), me("d"))))
        assertEquals(old, ConversationMemory.merge(old, old))
        assertEquals(old + other("z"), ConversationMemory.merge(old, listOf(other("a"), other("z"))))
    }

    @Test fun keptConversationIsUsedOnlyForThatPerson() {
        ConversationMemory.clear(context)
        ConversationMemory.add(context, "com.whatsapp", "Bia", listOf(other("o bolo é de cenoura"), other("minha senha é gato"), me("Certo")))
        ConversationMemory.add(context, "com.whatsapp", "Rui", listOf(other("e o login?"), me("arrumo amanhã")))
        assertEquals(listOf(other("o bolo é de cenoura")), ConversationMemory.earlierToSend(context, "com.whatsapp", "Bia", listOf(me("Certo"))))
        assertEquals(emptyList(), ConversationMemory.earlierToSend(context, "org.telegram.messenger", "Bia", emptyList()))
        context.prefs().edit { putBoolean(ConversationMemory.PREF_SEND, false) }
        assertEquals(emptyList(), ConversationMemory.earlierToSend(context, "com.whatsapp", "Bia", emptyList()))
        context.prefs().edit { putBoolean(ConversationMemory.PREF_KEEP, false) }
        ConversationMemory.add(context, "com.whatsapp", "Nova", listOf(me("oi tudo bem")))
        assertEquals(listOf("Bia", "Rui"), ConversationMemory.all(context).map { it.contact })
        ConversationMemory.remove(context, ConversationMemory.all(context).first())
        assertEquals(listOf("Rui"), ConversationMemory.all(context).map { it.contact })
    }

    @Test fun banksAreBlocked() {
        listOf("com.nu.production" to "Nubank", "com.itau" to "Itaú", "br.com.x" to "Banco do Brasil", "a.b" to "Mercado Pago").forEach { (id, label) ->
            assertTrue(BlockedApps.looksLikeBank(id, label), label)
        }
        listOf("com.whatsapp" to "WhatsApp", "com.instagram.android" to "Instagram", "com.google.android.gm" to "Gmail", "com.shopee.br" to "Shopee").forEach { (id, label) ->
            assertFalse(BlockedApps.looksLikeBank(id, label), label)
        }
        BlockedApps.setBlocked(context, "com.whatsapp", true)
        assertTrue(BlockedApps.isBlocked(context, "com.whatsapp"))
        BlockedApps.setBlocked(context, "com.whatsapp", false)
        assertFalse(BlockedApps.isBlocked(context, "com.whatsapp"))
    }

    @Test fun messageForTheAi() {
        val message = AiWriter.conversationMessage("Bia", listOf(other("antiga")), listOf(other("x".repeat(3900)), other("Tu vem?"), me("y".repeat(200))), null, emptyList())
        assertTrue("Bia" in message && "Outra pessoa: Tu vem?" in message && "<antes>\nOutra pessoa: antiga" in message)
        assertFalse("xxx" in message) // too long, only the newest fit
        assertTrue("oi" in AiWriter.conversationMessage(null, emptyList(), listOf(other("oi")), "oi", listOf("não")))
    }
}

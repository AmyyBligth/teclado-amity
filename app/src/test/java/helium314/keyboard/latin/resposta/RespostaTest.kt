// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.resposta

import android.app.Application
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class) // the keyboard itself is not needed
class RespostaTest {
    private val sent = mutableListOf<String>()
    private val detector = SentMessageDetector { sent += it }

    @Test fun sendingEmptiesTheField() {
        listOf("O", "Oi", "Oi tudo bem", "").forEach(detector::onText)
        assertEquals(listOf("Oi tudo bem"), sent)
    }

    @Test fun deletingIsNotSending() {
        listOf("Oi", "O").forEach(detector::onText)
        detector.onUserRemovesText()
        detector.onText("")
        assertEquals(emptyList(), sent)
    }

    @Test fun correctingATypoThenSendingCounts() {
        detector.onText("Oii")
        detector.onUserRemovesText()
        detector.onText("Oi")
        detector.onUserTypes()
        detector.onText("Oi!")
        detector.onText("")
        assertEquals(listOf("Oi!"), sent)
    }

    @Test fun openingAnotherChatIsNotSending() {
        detector.onText("rascunho")
        detector.onNewField()
        detector.onText("")
        assertEquals(emptyList(), sent)
    }

    @Test fun privateThingsAreNotKept() {
        listOf("Hoje eu não consigo ir", "Por 80 eu faço o bolo", "Certo", "chego 19:30").forEach {
            assertTrue(WritingMemory.isStorable(it), it)
        }
        listOf("meu cpf 123.456.789-09", "o código é 482913", "minha senha é gato", "me liga 11 98765-4321",
            "manda pra a@b.com", "https://x.com/a", "ok ".repeat(300), " ", "k").forEach {
            assertFalse(WritingMemory.isStorable(it), it)
        }
    }

    @Test fun stickerTypeFollowsTheApp() {
        assertEquals("image/webp.wasticker", StickerStore.mimeFor("webp", arrayOf("image/gif", "image/webp.wasticker")))
        assertEquals("image/webp", StickerStore.mimeFor("webp", arrayOf("image/*")))
        assertEquals("image/gif", StickerStore.mimeFor("gif", arrayOf("image/*")))
        assertNull(StickerStore.mimeFor("gif", arrayOf("image/png")))
        assertNull(StickerStore.mimeFor("webp", emptyArray()))
    }
}

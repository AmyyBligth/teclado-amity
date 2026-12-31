// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.resposta

import android.app.Application
import com.sun.net.httpserver.HttpServer
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.ToolbarKey
import helium314.keyboard.latin.utils.getEnabledToolbarKeys
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.latin.utils.upgradeToolbarPrefs
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.net.InetSocketAddress
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class AiTest {
    private var path = ""
    private var key: String? = null
    private var sent = ""

    private fun ask(status: Int, answer: String): String {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            path = exchange.requestURI.toString()
            key = exchange.requestHeaders.getFirst("x-goog-api-key")
            sent = exchange.requestBody.readBytes().decodeToString()
            val bytes = answer.encodeToByteArray()
            exchange.sendResponseHeaders(status, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        try {
            return runBlocking { withTimeout(10_000) {
                GeminiClient.ask("http://127.0.0.1:${server.address.port}", "minha-chave", AiModel.FLASH_LITE_35, "regras \"x\"", "oi\nção")
            } }
        } finally {
            server.stop(0)
        }
    }

    private fun problem(status: Int, answer: String) = assertFailsWith<AiException> { ask(status, answer) }.problem

    @Test fun requestAndAnswer() {
        val answer = ask(200, """{"candidates":[{"content":{"parts":[{"text":"pensando","thought":true},{"text":"Certo, "},{"text":"até já"}],"role":"model"},"finishReason":"STOP"}]}""")
        assertEquals("Certo, até já", answer)
        assertEquals("/v1beta/models/gemini-3.5-flash-lite:generateContent", path)
        assertEquals("minha-chave", key)
        assertFalse("minha-chave" in sent)
        val body = Json.parseToJsonElement(sent).jsonObject
        fun text(e: kotlinx.serialization.json.JsonElement?) = e!!.jsonObject["parts"]!!.jsonArray[0].jsonObject["text"]!!.jsonPrimitive.content
        assertEquals("regras \"x\"", text(body["systemInstruction"]))
        assertEquals("oi\nção", text(body["contents"]!!.jsonArray[0]))
    }

    @Test fun problemsAreTold() {
        assertEquals(AiProblem.BAD_KEY, problem(400, """{"error":{"code":400,"message":"API key not valid.","details":[{"reason":"API_KEY_INVALID"}]}}"""))
        assertEquals(AiProblem.OTHER, problem(400, """{"error":{"code":400}}"""))
        assertEquals(AiProblem.LIMIT, problem(429, "{}"))
        assertEquals(AiProblem.MODEL, problem(404, "{}"))
        assertEquals(AiProblem.BUSY, problem(503, ""))
        assertEquals(AiProblem.OTHER, problem(200, "<html>"))
        assertEquals(AiProblem.BLOCKED, problem(200, """{"promptFeedback":{"blockReason":"SAFETY"}}"""))
        assertEquals(AiProblem.BLOCKED, problem(200, """{"candidates":[{"finishReason":"SAFETY"}]}"""))
        // half an answer is no answer
        assertEquals(AiProblem.OTHER, problem(200, """{"candidates":[{"content":{"parts":[{"text":"Por 80 eu"}]},"finishReason":"MAX_TOKENS"}]}"""))
        assertEquals(AiProblem.OFFLINE, assertFailsWith<AiException> {
            runBlocking { GeminiClient.ask("http://127.0.0.1:1", "k", AiModel.FLASH_LITE_35, "a", "b") }
        }.problem)
    }

    @Test fun privateDataStaysOnThePhone() {
        val data = PrivateData()
        val text = "senha: gato123, cpf 123.456.789-09, me liga 11 98765-4321, código 482913, a@b.com.br"
        val hidden = data.hide(text)
        listOf("gato123", "123.456", "98765", "482913", "a@b").forEach { assertFalse(it in hidden, hidden) }
        assertEquals(text, data.restore(hidden))
        listOf("Por 80 eu faço, dia 30/12/2026 às 19:30", "R$ 1.500,00 ou 15000", "esqueci a senha do site").forEach {
            assertEquals(it, PrivateData().hide(it))
        }
        assertEquals("[dado 7]", data.restore("[dado 7]"))
    }

    @Test fun replyIsCleaned() {
        assertEquals("Certo, até já", AiWriter.cleanReply(" \"Certo — até já\"\n"))
        assertEquals("Fica [valor], segunda-feira", AiWriter.cleanReply("Fica [valor], segunda-feira"))
        assertEquals("Ele disse \"não\"", AiWriter.cleanReply("Ele disse \"não\""))
    }

    @Test fun learnedMessagesNeedPermission() {
        val context = RuntimeEnvironment.getApplication()
        WritingMemory.add(context, "tô indo agora", ReplyMode.PROXIMOS)
        assertEquals(emptyList(), AiSettings.learnedToSend(context, ReplyMode.PROXIMOS))
        val prompt = AiWriter.replyInstructions(ReplyMode.PROXIMOS, "", "", "", AiSettings.learnedToSend(context, ReplyMode.PROXIMOS))
        assertFalse("tô indo agora" in prompt)
        assertTrue("\"tu\"" in prompt)
    }

    @Test fun threeRepliesAreRead() {
        val replies = AiWriter.parseReplies("""{"respostas":[{"tom":"se_joga","texto":"Bora — agora"},{"tom":"seca","texto":"Certo"},{"tom":"outro","texto":"Oi"},{"tom":"seca","texto":" "}]}""")
        assertEquals(listOf(Reply(Tone.DRY, "Certo"), Reply(Tone.ALL_IN, "Bora, agora"), Reply(null, "Oi")), replies)
        assertEquals("Vou", AiWriter.parseReplies("```json\n{\"respostas\":[{\"tom\":\"sim\",\"texto\":\"Vou\"}]}\n```").single().text)
        listOf("Certo, eu vou", "{}", """{"respostas":[]}""", """{"respostas":["a"]}""").forEach {
            assertEquals(AiProblem.OTHER, assertFailsWith<AiException> { AiWriter.parseReplies(it) }.problem)
        }
    }

    @Test fun personaIsSentOnlyIfWritten() {
        assertFalse("<personagem>" in AiWriter.replyInstructions(ReplyMode.PROXIMOS, " ", "", "", emptyList()))
        assertTrue("<personagem>\nfala pouco\n</personagem>" in AiWriter.replyInstructions(ReplyMode.CLIENTES, "fala pouco", "", "", emptyList()))
    }

    @Test fun answerFormatIsAskedFor() {
        val schema = Json.parseToJsonElement("""{"type":"object"}""")
        val config = Json.parseToJsonElement(GeminiClient.body(AiModel.FLASH_38, "a", "b", schema)).jsonObject["generationConfig"]!!.jsonObject
        assertEquals("application/json", config["responseMimeType"]!!.jsonPrimitive.content)
        assertEquals(schema, config["responseJsonSchema"])
        assertFalse("responseMimeType" in GeminiClient.body(AiModel.FLASH_38, "a", "b"))
    }

    @Test fun onlyTheDailyLimitLastsUntilTomorrow() {
        fun error(status: Int, body: String) = assertFailsWith<AiException> { ask(status, body) }
        assertTrue(error(429, """{"error":{"details":[{"quotaId":"GenerateRequestsPerDayPerProjectPerModel-FreeTier"}]}}""").isForToday)
        assertFalse(error(429, """{"error":{"details":[{"quotaId":"GenerateRequestsPerMinutePerProjectPerModel-FreeTier"}]}}""").isForToday)
        assertTrue(error(404, "{}").isForToday)
        assertFalse(error(503, "").isForToday)
    }

    @Test fun usedUpModelsAreSkipped() {
        val context = RuntimeEnvironment.getApplication()
        val all = AiSettings.modelsForReply(context)
        assertEquals(AiModel.FLASH_38, all.first())
        assertFalse(AiModel.FLASH_38 in AiSettings.modelsForTranslation(context))
        AiSettings.skipToday(context, AiModel.FLASH_38)
        assertEquals(all.drop(1), AiSettings.modelsForReply(context))
        all.forEach { AiSettings.skipToday(context, it) }
        assertEquals(listOf(AiModel.FLASH_LITE_35), AiSettings.modelsForReply(context))
        context.prefs().edit().putString(AiSettings.PREF_MODEL, AiModel.FLASH_36.id).commit()
        assertEquals(listOf(AiModel.FLASH_36), AiSettings.modelsForReply(context))
    }

    @Test fun readingButtonIsAddedToAnOldToolbar() {
        val prefs = RuntimeEnvironment.getApplication().prefs()
        prefs.edit().putString(Settings.PREF_TOOLBAR_KEYS, "CLIPBOARD:true|SETTINGS:true|TRANSLATE:true").commit()
        upgradeToolbarPrefs(prefs)
        assertEquals(listOf(ToolbarKey.CLIPBOARD, ToolbarKey.READ_SCREEN, ToolbarKey.SETTINGS, ToolbarKey.TRANSLATE), getEnabledToolbarKeys(prefs))
    }

    @Test fun factsAreSentOnlyIfWritten() {
        val close = AiWriter.replyInstructions(ReplyMode.PROXIMOS, "", "gosta de chuva", "Chegou: oi | Ela: Certo", emptyList())
        assertTrue("<sobre_ela>\ngosta de chuva\n</sobre_ela>" in close && "Chegou: oi | Ela: Certo" in close)
        assertFalse("</sobre_ela>" in AiWriter.replyInstructions(ReplyMode.PROXIMOS, "", " ", "", emptyList()))
        assertTrue("nada de vida pessoal" in AiWriter.replyInstructions(ReplyMode.CLIENTES, "", "gosta de chuva", "", emptyList()))
        assertEquals("Certo", AiWriter.cleanReply("Ela: Certo"))
    }

    @Test fun correctionsNeedPermission() {
        val context = RuntimeEnvironment.getApplication()
        WritingMemory.clear(context)
        WritingMemory.add(context, "Vou sim", ReplyMode.PROXIMOS, "Certo, eu vou com certeza")
        WritingMemory.add(context, "Fica 80", ReplyMode.PROXIMOS, "Fica [valor]")
        WritingMemory.add(context, "tô indo", ReplyMode.PROXIMOS)
        assertEquals(emptyList(), AiSettings.correctionsToSend(context, ReplyMode.PROXIMOS))
        context.prefs().edit().putBoolean(AiSettings.PREF_SEND_LEARNED, true).commit()
        val corrections = AiSettings.correctionsToSend(context, ReplyMode.PROXIMOS)
        assertEquals(listOf(Correction("Certo, eu vou com certeza", "Vou sim")), corrections)
        assertEquals(emptyList(), AiSettings.correctionsToSend(context, ReplyMode.CLIENTES))
        assertEquals(listOf("Fica 80", "tô indo"), AiSettings.learnedToSend(context, ReplyMode.PROXIMOS))
        assertTrue("Você: Certo, eu vou com certeza | Ela enviou: Vou sim" in
            AiWriter.replyInstructions(ReplyMode.PROXIMOS, "", "", "", emptyList(), corrections))
        WritingMemory.clear(context)
    }

    @Test fun onlyFillingGapsIsNoCorrection() {
        assertFalse(WritingMemory.isCorrection("Certo, fica [valor] (sem frete)", "Certo, fica 80 (sem frete)"))
        assertFalse(WritingMemory.isCorrection("[hora] eu vou", "Às 8 eu vou"))
        assertTrue(WritingMemory.isCorrection("Certo, fica [valor]", "Fica 80"))
    }

    @Test fun oldStoredMessagesAreStillRead() {
        assertEquals(SentMessage("oi", "PROXIMOS", 1), Json.decodeFromString<SentMessage>("""{"text":"oi","mode":"PROXIMOS","time":1}"""))
    }

    @Test fun unknownThinkingLevelIsAskedAgainWithLess() {
        val levels = mutableListOf<String>()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            val level = Regex("\"thinkingLevel\":\"(\\w+)\"").find(exchange.requestBody.readBytes().decodeToString())!!.groupValues[1]
            levels += level
            val answer = if (level == "medium") """{"error":{"code":400,"message":"Thinking level MEDIUM is not supported"}}"""
                else """{"candidates":[{"content":{"parts":[{"text":"oi"}]},"finishReason":"STOP"}]}"""
            exchange.sendResponseHeaders(if (level == "medium") 400 else 200, answer.length.toLong())
            exchange.responseBody.use { it.write(answer.encodeToByteArray()) }
        }
        server.start()
        try {
            assertEquals("oi", runBlocking { withTimeout(10_000) {
                GeminiClient.ask("http://127.0.0.1:${server.address.port}", "k", AiModel.FLASH_38, "a", "b", thinking = "medium")
            } })
            assertEquals(listOf("medium", "low"), levels)
        } finally {
            server.stop(0)
        }
    }
}

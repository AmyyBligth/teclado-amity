// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.resposta

import android.content.Context
import helium314.keyboard.latin.BuildConfig
import helium314.keyboard.latin.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

enum class AiProblem(val message: Int) {
    NO_KEY(R.string.ai_problem_no_key),
    BAD_KEY(R.string.ai_problem_bad_key),
    LIMIT(R.string.ai_problem_limit),
    BUSY(R.string.ai_problem_busy),
    MODEL(R.string.ai_problem_model),
    BLOCKED(R.string.ai_problem_blocked),
    OFFLINE(R.string.ai_problem_offline),
    THINKING(R.string.resposta_failed), // the model does not know the thinking level
    OTHER(R.string.resposta_failed),
}

/** [isForToday] tells that asking the same model again is useless until tomorrow */
class AiException(val problem: AiProblem, val isForToday: Boolean = false) : Exception(problem.name)

/**
 * One request, one answer. Uses generateContent and not the newer Interactions API,
 * because the latter stores every conversation on the server unless told otherwise.
 */
object GeminiClient {
    private const val CONNECT_TIMEOUT = 10_000
    private const val READ_TIMEOUT = 60_000
    private const val READ_TIMEOUT_WITH_FALLBACK = 35_000

    /**
     * Asks the [models] in order, going to the next one only if one can't answer now.
     * @param thinking how much to think, null for as little as possible
     */
    suspend fun ask(
        context: Context, models: List<AiModel>, instructions: String, message: String, schema: JsonElement? = null,
        thinking: String? = null, baseUrl: String = BuildConfig.GEMINI_URL
    ): Answer {
        val key = ApiKeyStore.read(context) ?: throw AiException(AiProblem.NO_KEY)
        models.forEachIndexed { i, model ->
            val isLast = i == models.lastIndex
            AiSettings.countRequest(context)
            try {
                val timeout = if (isLast) READ_TIMEOUT else READ_TIMEOUT_WITH_FALLBACK
                return Answer(ask(baseUrl, key, model, instructions, message, schema, timeout, thinking ?: model.thinking), model)
            } catch (e: AiException) {
                if (e.isForToday) AiSettings.skipToday(context, model)
                if (isLast || e.problem !in NEXT_MAY_WORK) throw e
            }
        }
        throw AiException(AiProblem.OTHER)
    }

    private val NEXT_MAY_WORK = setOf(AiProblem.LIMIT, AiProblem.BUSY, AiProblem.MODEL)

    class Answer(val text: String, val model: AiModel)

    suspend fun ask(
        baseUrl: String, key: String, model: AiModel, instructions: String, message: String,
        schema: JsonElement? = null, readTimeout: Int = READ_TIMEOUT, thinking: String = model.thinking
    ): String = try {
        send(baseUrl, key, model, body(model, instructions, message, schema, thinking), readTimeout)
    } catch (e: AiException) {
        if (e.problem != AiProblem.THINKING || thinking == model.thinking) throw e
        send(baseUrl, key, model, body(model, instructions, message, schema), readTimeout)
    }

    private suspend fun send(baseUrl: String, key: String, model: AiModel, body: String, readTimeout: Int): String =
        suspendCancellableCoroutine { continuation ->
            val connection = URL("$baseUrl/v1beta/models/${model.id}:generateContent").openConnection() as HttpURLConnection
            continuation.invokeOnCancellation { Dispatchers.IO.asExecutor().execute { connection.disconnect() } }
            Dispatchers.IO.asExecutor().execute {
                try {
                    val answer = request(connection, key, body, readTimeout)
                    if (continuation.isActive) continuation.resume(answer)
                } catch (e: Exception) {
                    val problem = when (e) {
                        is AiException -> e
                        is SocketTimeoutException -> AiException(AiProblem.BUSY)
                        is IOException -> AiException(AiProblem.OFFLINE)
                        else -> AiException(AiProblem.OTHER)
                    }
                    if (continuation.isActive) continuation.resumeWithException(problem)
                } finally {
                    connection.disconnect()
                }
            }
        }

    private fun request(connection: HttpURLConnection, key: String, body: String, readTimeout: Int): String {
        connection.requestMethod = "POST"
        connection.connectTimeout = CONNECT_TIMEOUT
        connection.readTimeout = readTimeout
        connection.instanceFollowRedirects = false // the key goes to Google and nowhere else
        connection.doOutput = true
        connection.setRequestProperty("Content-Type", "application/json")
        connection.setRequestProperty("x-goog-api-key", key)
        try {
            connection.connect()
        } catch (_: SocketTimeoutException) { // Google was not even reached, another model would not help
            throw AiException(AiProblem.OFFLINE)
        }
        connection.outputStream.use { it.write(body.encodeToByteArray()) }
        val status = connection.responseCode
        if (status != HttpURLConnection.HTTP_OK) {
            val error = connection.errorStream?.use { it.readBytes().decodeToString() }.orEmpty()
            val problem = problemFor(status, error)
            throw AiException(problem, problem == AiProblem.MODEL || problem == AiProblem.LIMIT && "PerDay" in error)
        }
        return parseAnswer(connection.inputStream.use { it.readBytes().decodeToString() })
    }

    fun problemFor(status: Int, body: String) = when {
        status == 401 || status == 403 || "API_KEY_INVALID" in body -> AiProblem.BAD_KEY
        status == 429 -> AiProblem.LIMIT
        status == 404 -> AiProblem.MODEL
        status >= 500 -> AiProblem.BUSY
        status == 400 && body.contains("thinking", ignoreCase = true) -> AiProblem.THINKING
        else -> AiProblem.OTHER
    }

    fun body(model: AiModel, instructions: String, message: String, schema: JsonElement? = null, thinking: String = model.thinking) = buildJsonObject {
        putJsonObject("systemInstruction") { putJsonArray("parts") { addJsonObject { put("text", instructions) } } }
        putJsonArray("contents") {
            addJsonObject {
                put("role", "user")
                putJsonArray("parts") { addJsonObject { put("text", message) } }
            }
        }
        putJsonObject("generationConfig") {
            putJsonObject("thinkingConfig") { put("thinkingLevel", thinking) }
            if (schema != null) {
                put("responseMimeType", "application/json")
                put("responseJsonSchema", schema)
            }
        }
    }.toString()

    fun parseAnswer(response: String): String {
        val root = Json.parseToJsonElement(response).jsonObject
        val candidate = (root["candidates"] as? JsonArray)?.firstOrNull()?.jsonObject ?: throw AiException(AiProblem.BLOCKED)
        val parts = (candidate["content"] as? JsonObject)?.get("parts")?.jsonArray.orEmpty()
        val text = parts.map { it.jsonObject }
            .filterNot { it["thought"]?.jsonPrimitive?.contentOrNull == "true" }
            .joinToString("") { it["text"]?.jsonPrimitive?.contentOrNull.orEmpty() }.trim()
        val finish = candidate["finishReason"]?.jsonPrimitive?.contentOrNull
        // half an answer must not end up in the text field
        if (finish != null && finish != "STOP") throw AiException(if (finish == "MAX_TOKENS") AiProblem.OTHER else AiProblem.BLOCKED)
        if (text.isEmpty()) throw AiException(AiProblem.OTHER)
        return text
    }
}

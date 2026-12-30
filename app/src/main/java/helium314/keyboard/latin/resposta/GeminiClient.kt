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
    OTHER(R.string.resposta_failed),
}

class AiException(val problem: AiProblem) : Exception(problem.name)

/**
 * One request, one answer. Uses generateContent and not the newer Interactions API,
 * because the latter stores every conversation on the server unless told otherwise.
 */
object GeminiClient {
    private const val CONNECT_TIMEOUT = 10_000
    private const val READ_TIMEOUT = 40_000

    suspend fun ask(context: Context, instructions: String, message: String): String {
        val key = ApiKeyStore.read(context) ?: throw AiException(AiProblem.NO_KEY)
        AiSettings.countRequest(context)
        return ask(BuildConfig.GEMINI_URL, key, AiSettings.model(context), instructions, message)
    }

    suspend fun ask(baseUrl: String, key: String, model: AiModel, instructions: String, message: String): String =
        suspendCancellableCoroutine { continuation ->
            val connection = URL("$baseUrl/v1beta/models/${model.id}:generateContent").openConnection() as HttpURLConnection
            continuation.invokeOnCancellation { Dispatchers.IO.asExecutor().execute { connection.disconnect() } }
            Dispatchers.IO.asExecutor().execute {
                try {
                    val answer = request(connection, key, body(model, instructions, message))
                    if (continuation.isActive) continuation.resume(answer)
                } catch (e: Exception) {
                    val problem = when (e) {
                        is AiException -> e
                        is IOException -> AiException(AiProblem.OFFLINE)
                        else -> AiException(AiProblem.OTHER)
                    }
                    if (continuation.isActive) continuation.resumeWithException(problem)
                } finally {
                    connection.disconnect()
                }
            }
        }

    private fun request(connection: HttpURLConnection, key: String, body: String): String {
        connection.requestMethod = "POST"
        connection.connectTimeout = CONNECT_TIMEOUT
        connection.readTimeout = READ_TIMEOUT
        connection.instanceFollowRedirects = false // the key goes to Google and nowhere else
        connection.doOutput = true
        connection.setRequestProperty("Content-Type", "application/json")
        connection.setRequestProperty("x-goog-api-key", key)
        connection.outputStream.use { it.write(body.encodeToByteArray()) }
        val status = connection.responseCode
        if (status != HttpURLConnection.HTTP_OK) {
            val error = connection.errorStream?.use { it.readBytes().decodeToString() }.orEmpty()
            throw AiException(problemFor(status, error))
        }
        return parseAnswer(connection.inputStream.use { it.readBytes().decodeToString() })
    }

    fun problemFor(status: Int, body: String) = when {
        status == 401 || status == 403 || "API_KEY_INVALID" in body -> AiProblem.BAD_KEY
        status == 429 -> AiProblem.LIMIT
        status == 404 -> AiProblem.MODEL
        status >= 500 -> AiProblem.BUSY
        else -> AiProblem.OTHER
    }

    fun body(model: AiModel, instructions: String, message: String) = buildJsonObject {
        putJsonObject("systemInstruction") { putJsonArray("parts") { addJsonObject { put("text", instructions) } } }
        putJsonArray("contents") {
            addJsonObject {
                put("role", "user")
                putJsonArray("parts") { addJsonObject { put("text", message) } }
            }
        }
        putJsonObject("generationConfig") { putJsonObject("thinkingConfig") { put("thinkingLevel", model.thinking) } }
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

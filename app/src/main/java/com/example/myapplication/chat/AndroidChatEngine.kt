package com.example.myapplication.chat

import com.example.myapplication.BuildConfig
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

fun createAndroidChatEngine(): ChatEngine {
    val apiUrl = BuildConfig.AI_API_URL.trim()
    val apiKey = BuildConfig.AI_API_KEY.trim()
    val model = BuildConfig.AI_API_MODEL.trim()
    return if (apiUrl.isBlank() || apiKey.isBlank() || model.isBlank()) {
        MockChatEngine
    } else {
        OpenAiCompatibleChatEngine(
            apiUrl = apiUrl,
            apiKey = apiKey,
            model = model,
        )
    }
}

private class OpenAiCompatibleChatEngine(
    private val apiUrl: String,
    private val apiKey: String,
    private val model: String,
) : ChatEngine {
    override suspend fun generateReply(context: List<ChatMessage>): Result<String> {
        return withContext(Dispatchers.IO) {
            runCatching {
                val connection = (URL(apiUrl).openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 20_000
                    readTimeout = 30_000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json")
                    setRequestProperty("Authorization", "Bearer $apiKey")
                }

                val requestBody = buildRequestBody(context)
                connection.outputStream.use { output ->
                    output.write(requestBody.toByteArray(Charsets.UTF_8))
                }

                val statusCode = connection.responseCode
                val responseText = if (statusCode in 200..299) {
                    connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                } else {
                    connection.errorStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                }
                connection.disconnect()

                when (statusCode) {
                    in 200..299 -> parseReply(responseText)
                    HttpURLConnection.HTTP_UNAUTHORIZED,
                    HttpURLConnection.HTTP_FORBIDDEN -> error("API 鉴权失败，请检查 local.properties 中的 ai.api.key")
                    else -> error("远端 API 请求失败：HTTP $statusCode ${responseText.take(120)}")
                }
            }.recoverCatching { throwable ->
                if (throwable is SocketTimeoutException) {
                    error("远端 API 请求超时，请稍后重试")
                } else {
                    throw throwable
                }
            }
        }
    }

    private fun buildRequestBody(context: List<ChatMessage>): String {
        val messages = JSONArray()
        context.forEach { message ->
            val role = when (message.role) {
                ChatRole.USER -> "user"
                ChatRole.ASSISTANT -> "assistant"
            }
            messages.put(
                JSONObject()
                    .put("role", role)
                    .put("content", message.content),
            )
        }
        return JSONObject()
            .put("model", model)
            .put("messages", messages)
            .toString()
    }

    private fun parseReply(responseText: String): String {
        val content = JSONObject(responseText)
            .getJSONArray("choices")
            .getJSONObject(0)
            .getJSONObject("message")
            .optString("content")
            .trim()
        if (content.isBlank()) {
            error("远端 API 返回空回复")
        }
        return content
    }
}

package com.example.myapplication.chat

import com.example.myapplication.BuildConfig
import java.net.SocketTimeoutException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
private val HTTP_CLIENT = OkHttpClient()
private const val HTTP_UNAUTHORIZED = 401
private const val HTTP_FORBIDDEN = 403

private fun executeTextRequest(
    request: Request,
    connectTimeoutMillis: Long,
    readTimeoutMillis: Long,
): HttpTextResponse {
    return HTTP_CLIENT.newBuilder()
        .connectTimeout(connectTimeoutMillis, TimeUnit.MILLISECONDS)
        .readTimeout(readTimeoutMillis, TimeUnit.MILLISECONDS)
        .build()
        .newCall(request)
        .execute()
        .use { response ->
            HttpTextResponse(
                statusCode = response.code,
                body = response.body.string(),
            )
        }
}

private fun executeStreamingRequest(
    request: Request,
    connectTimeoutMillis: Long,
    readTimeoutMillis: Long,
    readLines: (Sequence<String>) -> Unit,
) {
    HTTP_CLIENT.newBuilder()
        .connectTimeout(connectTimeoutMillis, TimeUnit.MILLISECONDS)
        .readTimeout(readTimeoutMillis, TimeUnit.MILLISECONDS)
        .build()
        .newCall(request)
        .execute()
        .use { response ->
            if (!response.isSuccessful) {
                error("远端流式 API 请求失败：HTTP ${response.code} ${response.body.string().take(120)}")
            }
            response.body.charStream().buffered().useLines(readLines)
        }
}

private data class HttpTextResponse(
    val statusCode: Int,
    val body: String,
)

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
            enableStreaming = BuildConfig.AI_API_STREAMING,
        )
    }
}

fun createAndroidImageGenerationEngine(): ImageGenerationEngine {
    val apiUrl = BuildConfig.AI_IMAGE_API_URL.trim()
    val apiKey = BuildConfig.AI_IMAGE_API_KEY.trim().ifBlank { BuildConfig.AI_API_KEY.trim() }
    val model = BuildConfig.AI_IMAGE_API_MODEL.trim()
    return if (apiUrl.isBlank() || apiKey.isBlank() || model.isBlank()) {
        DisabledImageGenerationEngine
    } else {
        OpenAiCompatibleImageGenerationEngine(
            apiUrl = apiUrl,
            apiKey = apiKey,
            model = model,
        )
    }
}

fun createAndroidWebSearchEngine(): WebSearchEngine {
    val apiUrl = BuildConfig.WEB_SEARCH_API_URL.trim()
    val apiKey = BuildConfig.WEB_SEARCH_API_KEY.trim()
    return if (apiUrl.isBlank()) {
        DisabledWebSearchEngine
    } else {
        ConfigurableWebSearchEngine(
            apiUrl = apiUrl,
            apiKey = apiKey,
        )
    }
}

private class OpenAiCompatibleChatEngine(
    private val apiUrl: String,
    private val apiKey: String,
    private val model: String,
    private val enableStreaming: Boolean,
) : StreamingChatEngine {
    private val isResponsesApi = apiUrl.contains("/responses", ignoreCase = true)

    override suspend fun generateReply(context: List<ChatMessage>): Result<String> {
        return withContext(Dispatchers.IO) {
            runCatching {
                val requestBody = buildRequestBody(context, stream = false)
                val request = Request.Builder()
                    .url(apiUrl)
                    .post(requestBody.toRequestBody(JSON_MEDIA_TYPE))
                    .header("Authorization", "Bearer $apiKey")
                    .build()
                val response = executeTextRequest(
                    request = request,
                    connectTimeoutMillis = 20_000,
                    readTimeoutMillis = 30_000,
                )

                when (response.statusCode) {
                    in 200..299 -> parseReply(response.body)
                    HTTP_UNAUTHORIZED,
                    HTTP_FORBIDDEN -> error("API 鉴权失败，请检查 local.properties 中的 ai.api.key")
                    else -> error("远端 API 请求失败：HTTP ${response.statusCode} ${response.body.take(120)}")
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

    override suspend fun generateStreamingReply(
        context: List<ChatMessage>,
        onDelta: (String) -> Unit,
    ): Result<String> {
        if (!enableStreaming) {
            return generateReply(context)
        }
        return withContext(Dispatchers.IO) {
            runCatching {
                val requestBody = buildRequestBody(context, stream = true)
                val request = Request.Builder()
                    .url(apiUrl)
                    .post(requestBody.toRequestBody(JSON_MEDIA_TYPE))
                    .header("Authorization", "Bearer $apiKey")
                    .header("Accept", "text/event-stream")
                    .build()
                val content = StringBuilder()
                executeStreamingRequest(
                    request = request,
                    connectTimeoutMillis = 20_000,
                    readTimeoutMillis = 30_000,
                ) { lines ->
                    lines.forEach { line ->
                        val data = line.removePrefix("data:").trim()
                        if (!line.startsWith("data:") || data.isBlank() || data == "[DONE]") {
                            return@forEach
                        }
                        val delta = parseStreamingDelta(data)
                        if (delta.isNotBlank()) {
                            content.append(delta)
                            onDelta(delta)
                        }
                    }
                }

                val reply = content.toString().trim()
                if (reply.isBlank()) {
                    error("远端流式 API 返回空回复")
                }
                reply
            }.recoverCatching { throwable ->
                if (throwable is SocketTimeoutException) {
                    error("远端流式 API 请求超时，请稍后重试")
                } else {
                    throw throwable
                }
            }
        }
    }

    private fun buildRequestBody(context: List<ChatMessage>, stream: Boolean): String {
        val messages = JSONArray()
        messages.put(
            JSONObject()
                .put("role", "system")
                .put("content", MAIN_REPLY_FORMAT_INSTRUCTION),
        )
        context.forEach { message ->
            val role = when (message.role) {
                ChatRole.USER -> "user"
                ChatRole.ASSISTANT -> "assistant"
            }
            messages.put(
                JSONObject()
                    .put("role", role)
                    .put("content", message.toRequestContent(isResponsesApi)),
            )
        }
        if (isResponsesApi) {
            return JSONObject()
                .put("model", model)
                .put("input", messages)
                .put("stream", stream)
                .toString()
        }
        return JSONObject()
            .put("model", model)
            .put("messages", messages)
            .put("stream", stream)
            .toString()
    }

    private fun ChatMessage.toRequestContent(useResponsesApi: Boolean): Any {
        val imageUrl = imageDataUrl?.takeIf { it.isNotBlank() } ?: return content
        val items = JSONArray()
        if (content.isNotBlank()) {
            items.put(
                JSONObject()
                    .put("type", if (useResponsesApi) "input_text" else "text")
                    .put("text", content),
            )
        }
        items.put(
            JSONObject()
                .put("type", if (useResponsesApi) "input_image" else "image_url")
                .put(
                    "image_url",
                    if (useResponsesApi) imageUrl else JSONObject().put("url", imageUrl),
                ),
        )
        return items
    }

    private fun parseReply(responseText: String): String {
        if (isResponsesApi) {
            return parseResponsesReply(responseText)
        }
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

    private fun parseStreamingDelta(responseText: String): String {
        if (isResponsesApi) {
            val event = JSONObject(responseText)
            if (event.optString("type") != "response.output_text.delta") {
                return ""
            }
            return event.optString("delta").orEmpty()
        }
        val choice = JSONObject(responseText)
            .getJSONArray("choices")
            .getJSONObject(0)
        return choice.optJSONObject("delta")
            ?.optString("content")
            ?.orEmpty()
            .orEmpty()
    }

    private fun parseResponsesReply(responseText: String): String {
        val root = JSONObject(responseText)
        root.optString("output_text").trim().takeIf { it.isNotBlank() }?.let { return it }

        val output = root.optJSONArray("output") ?: JSONArray()
        val content = StringBuilder()
        for (outputIndex in 0 until output.length()) {
            val outputItem = output.optJSONObject(outputIndex) ?: continue
            val contentItems = outputItem.optJSONArray("content") ?: continue
            for (contentIndex in 0 until contentItems.length()) {
                val contentItem = contentItems.optJSONObject(contentIndex) ?: continue
                val text = contentItem.optString("text").trim()
                if (text.isNotBlank()) {
                    if (content.isNotEmpty()) {
                        content.append('\n')
                    }
                    content.append(text)
                }
            }
        }
        val reply = content.toString().trim()
        if (reply.isBlank()) {
            error("Responses API returned empty reply")
        }
        return reply
    }

    private companion object {
        val MAIN_REPLY_FORMAT_INSTRUCTION = """
            你是聊天助手。请正常回答用户问题，并在回答正文末尾追加追问建议。
            输出格式必须是：
            <回答正文>

            追问建议：
            <追问问题1>
            <追问问题2>

            要求：追问建议必须是用户接下来可以直接发给助手的问题，使用用户对助手说话的口吻，例如“帮我查明天会不会下雨？”；不要写成助手问用户的话，不要使用“你需要”“要不要我帮你”“需要帮你”等表达；必须严格输出 2 行，每行 1 个中文问句，每行必须以“？”结尾，追问建议区域总共只能出现 2 个问号；不要把两个问句写在同一行；不要编号、不要解释、不要引号；每个问题不超过 30 个中文字符；追问要具体、自然、能延续当前话题。
        """.trimIndent()
    }
}

private class OpenAiCompatibleImageGenerationEngine(
    private val apiUrl: String,
    private val apiKey: String,
    private val model: String,
) : ImageGenerationEngine {
    override suspend fun generateImage(prompt: String): Result<String> {
        return withContext(Dispatchers.IO) {
            runCatching {
                val requestBody = JSONObject()
                    .put("model", model)
                    .put("prompt", prompt)
                    .put("sequential_image_generation", "disabled")
                    .put("response_format", "url")
                    .put("size", "2K")
                    .put("stream", false)
                    .put("watermark", true)
                    .toString()
                val request = Request.Builder()
                    .url(apiUrl)
                    .post(requestBody.toRequestBody(JSON_MEDIA_TYPE))
                    .header("Authorization", "Bearer $apiKey")
                    .build()
                val response = executeTextRequest(
                    request = request,
                    connectTimeoutMillis = 20_000,
                    readTimeoutMillis = 60_000,
                )

                if (response.statusCode !in 200..299) {
                    error("生图 API 请求失败：HTTP ${response.statusCode} ${response.body.take(120)}")
                }
                parseImageUrl(response.body)
            }.recoverCatching { throwable ->
                if (throwable is SocketTimeoutException) {
                    error("生图 API 请求超时，请稍后重试")
                } else {
                    throw throwable
                }
            }
        }
    }

    private fun parseImageUrl(responseText: String): String {
        val data = JSONObject(responseText)
            .getJSONArray("data")
            .getJSONObject(0)
        val url = data.optString("url").trim()
        if (url.isNotBlank()) {
            return url
        }
        val base64 = data.optString("b64_json").trim()
        if (base64.isNotBlank()) {
            return "data:image/png;base64,$base64"
        }
        error("生图 API 未返回图片地址")
    }
}

private class ConfigurableWebSearchEngine(
    private val apiUrl: String,
    private val apiKey: String,
) : WebSearchEngine {
    override suspend fun search(query: String): Result<List<WebSearchResult>> {
        return withContext(Dispatchers.IO) {
            runCatching {
                val request = if (apiUrl.isVolcengineWebSearchApi()) {
                    val requestBody = JSONObject()
                        .put("Query", query)
                        .put("SearchType", "web")
                        .put("Count", 5)
                        .put(
                            "Filter",
                            JSONObject()
                                .put("NeedContent", true)
                                .put("NeedUrl", false)
                                .put("Sites", "")
                                .put("BlockHosts", "")
                                .put("AuthInfoLevel", 0),
                        )
                        .put("NeedSummary", true)
                        .put("TimeRange", "")
                        .put(
                            "QueryControl",
                            JSONObject()
                                .put("QueryRewrite", false),
                        )
                        .toString()
                    Request.Builder()
                        .url(apiUrl)
                        .post(requestBody.toRequestBody(JSON_MEDIA_TYPE))
                        .header("Authorization", "Bearer $apiKey")
                        .build()
                } else {
                    val encodedQuery = URLEncoder.encode(query, Charsets.UTF_8.name())
                    val url = if (apiUrl.contains("{query}")) {
                        apiUrl.replace("{query}", encodedQuery)
                    } else {
                        val separator = if (apiUrl.contains("?")) "&" else "?"
                        "$apiUrl${separator}q=$encodedQuery"
                    }
                    Request.Builder()
                        .url(url)
                        .apply {
                            if (apiKey.isNotBlank()) {
                                header("Authorization", "Bearer $apiKey")
                            }
                        }
                        .build()
                }
                val response = executeTextRequest(
                    request = request,
                    connectTimeoutMillis = 15_000,
                    readTimeoutMillis = 20_000,
                )

                if (response.statusCode !in 200..299) {
                    error("联网搜索失败：HTTP ${response.statusCode} ${response.body.take(120)}")
                }
                parseSearchResults(response.body)
            }.recoverCatching { throwable ->
                if (throwable is SocketTimeoutException) {
                    error("联网搜索超时，请稍后重试")
                } else {
                    throw throwable
                }
            }
        }
    }

    private fun parseSearchResults(responseText: String): List<WebSearchResult> {
        val root = JSONObject(responseText)
        val roots = listOfNotNull(root, root.optJSONObject("Response"), root.optJSONObject("data"))
        val candidates = listOf("results", "organic_results", "items", "data", "WebResults", "SearchResults", "Results")
        val array = roots.firstNotNullOfOrNull { json ->
            candidates.firstNotNullOfOrNull { key -> json.optJSONArray(key) }
        }
            ?: JSONArray().apply {
                root.optJSONObject("data")?.optJSONArray("results")?.let { nested ->
                    for (index in 0 until nested.length()) {
                        put(nested.get(index))
                    }
                }
            }
        val results = mutableListOf<WebSearchResult>()
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            val title = item.firstString("title", "Title", "name", "Name", "headline", "Headline")
            val snippet = item.firstString(
                "snippet",
                "Snippet",
                "description",
                "Description",
                "summary",
                "Summary",
                "content",
                "Content",
            )
            val url = item.firstString("url", "Url", "URL", "link", "Link", "href", "Href")
            if (title.isNotBlank() || snippet.isNotBlank() || url.isNotBlank()) {
                results += WebSearchResult(
                    title = title.ifBlank { "搜索结果 ${index + 1}" },
                    snippet = snippet,
                    url = url,
                )
            }
        }
        if (results.isEmpty()) {
            root.collectSearchResults(results)
        }
        if (results.isEmpty()) {
            error("联网搜索未返回可用结果")
        }
        return results
    }

    private fun JSONObject.collectSearchResults(results: MutableList<WebSearchResult>) {
        val title = firstString("title", "Title", "name", "Name", "headline", "Headline")
        val snippet = firstString(
            "snippet",
            "Snippet",
            "description",
            "Description",
            "summary",
            "Summary",
            "content",
            "Content",
        )
        val url = firstString("url", "Url", "URL", "link", "Link", "href", "Href")
        if (title.isNotBlank() || snippet.isNotBlank() || url.isNotBlank()) {
            results += WebSearchResult(
                title = title.ifBlank { "搜索结果 ${results.size + 1}" },
                snippet = snippet,
                url = url,
            )
        }

        val keys = keys()
        while (keys.hasNext()) {
            when (val value = opt(keys.next())) {
                is JSONObject -> value.collectSearchResults(results)
                is JSONArray -> value.collectSearchResults(results)
            }
        }
    }

    private fun JSONArray.collectSearchResults(results: MutableList<WebSearchResult>) {
        for (index in 0 until length()) {
            when (val value = opt(index)) {
                is JSONObject -> value.collectSearchResults(results)
                is JSONArray -> value.collectSearchResults(results)
            }
        }
    }

    private fun JSONObject.firstString(vararg keys: String): String {
        return keys.firstNotNullOfOrNull { key ->
            optString(key).trim().takeIf { it.isNotBlank() }
        }.orEmpty()
    }

    private fun String.isVolcengineWebSearchApi(): Boolean {
        return contains("open.feedcoopapi.com/search_api/web_search", ignoreCase = true)
    }
}

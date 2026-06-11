package com.example.myapplication.chat

data class ChatMessage(
    val id: String,
    val role: ChatRole,
    val content: String,
    val imageUri: String? = null,
    val imageDataUrl: String? = null,
    val status: MessageStatus = MessageStatus.SUCCESS,
    val reaction: Reaction = Reaction.NONE,
    val createdAtMillis: Long,
)

data class PendingImage(
    val uri: String,
    val dataUrl: String,
)

enum class ChatRole {
    USER,
    ASSISTANT,
}

enum class MessageStatus {
    SENDING,
    SUCCESS,
    FAILED,
}

enum class Reaction {
    NONE,
    LIKED,
    DISLIKED,
}

fun ChatMessage.withReaction(selected: Reaction): ChatMessage {
    val nextReaction = if (reaction == selected) Reaction.NONE else selected
    return copy(reaction = nextReaction)
}

enum class HandPreference {
    LEFT,
    RIGHT,
    UNKNOWN,
}

interface ChatEngine {
    suspend fun generateReply(context: List<ChatMessage>): Result<String>
}

interface StreamingChatEngine : ChatEngine {
    suspend fun generateStreamingReply(
        context: List<ChatMessage>,
        onDelta: (String) -> Unit,
    ): Result<String>
}

interface ImageGenerationEngine {
    suspend fun generateImage(prompt: String): Result<String>
}

object DisabledImageGenerationEngine : ImageGenerationEngine {
    override suspend fun generateImage(prompt: String): Result<String> {
        return Result.failure(IllegalStateException("生图功能未配置，请先在 local.properties 配置 ai.image.api.*"))
    }
}

data class WebSearchResult(
    val title: String,
    val snippet: String,
    val url: String,
)

interface WebSearchEngine {
    suspend fun search(query: String): Result<List<WebSearchResult>>
}

object DisabledWebSearchEngine : WebSearchEngine {
    override suspend fun search(query: String): Result<List<WebSearchResult>> {
        return Result.failure(IllegalStateException("联网搜索未配置，请先在 local.properties 配置 web.search.api.*"))
    }
}

interface MessageStore {
    suspend fun loadMessages(): List<ChatMessage>

    suspend fun saveMessage(message: ChatMessage)

    suspend fun updateReaction(messageId: String, reaction: Reaction)
}

class InMemoryMessageStore(
    initialMessages: List<ChatMessage> = emptyList(),
) : MessageStore {
    private val messages = initialMessages.sortedBy { it.createdAtMillis }.toMutableList()

    override suspend fun loadMessages(): List<ChatMessage> {
        return messages.sortedBy { it.createdAtMillis }
    }

    override suspend fun saveMessage(message: ChatMessage) {
        val index = messages.indexOfFirst { it.id == message.id }
        if (index >= 0) {
            messages[index] = message
        } else {
            messages += message
        }
        messages.sortBy { it.createdAtMillis }
    }

    override suspend fun updateReaction(messageId: String, reaction: Reaction) {
        val index = messages.indexOfFirst { it.id == messageId }
        if (index >= 0) {
            messages[index] = messages[index].copy(reaction = reaction)
        }
    }
}

interface ChatRepository {
    suspend fun loadHistory(): List<ChatMessage>

    suspend fun sendMessage(text: String): Result<List<ChatMessage>>

    suspend fun updateReaction(messageId: String, reaction: Reaction)
}

interface HandPreferenceDetector {
    suspend fun detect(): HandPreference

    fun recordTouch(sample: HandTouchSample): HandPreference = HandPreference.UNKNOWN
}

object UnknownHandPreferenceDetector : HandPreferenceDetector {
    override suspend fun detect(): HandPreference = HandPreference.UNKNOWN
}

data class HandTouchSample(
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
)

class HandPreferenceHeuristic(
    private val leftScore: Int = 0,
    private val rightScore: Int = 0,
) {
    fun recordTouch(x: Float, width: Float): HandPreferenceHeuristic {
        if (width <= 0f) {
            return this
        }
        val position = x / width
        return when {
            position <= LEFT_TOUCH_EDGE -> copyWith(leftScore = leftScore + 1)
            position >= RIGHT_TOUCH_EDGE -> copyWith(rightScore = rightScore + 1)
            else -> this
        }
    }

    fun detect(): HandPreference {
        return when {
            leftScore - rightScore >= SCORE_THRESHOLD -> HandPreference.LEFT
            rightScore - leftScore >= SCORE_THRESHOLD -> HandPreference.RIGHT
            else -> HandPreference.UNKNOWN
        }
    }

    private fun copyWith(
        leftScore: Int = this.leftScore,
        rightScore: Int = this.rightScore,
    ): HandPreferenceHeuristic {
        return HandPreferenceHeuristic(
            leftScore = leftScore.coerceAtMost(MAX_SCORE),
            rightScore = rightScore.coerceAtMost(MAX_SCORE),
        )
    }

    private companion object {
        const val LEFT_TOUCH_EDGE = 0.45f
        const val RIGHT_TOUCH_EDGE = 0.55f
        const val SCORE_THRESHOLD = 2
        const val MAX_SCORE = 8
    }
}

data class HandPreferenceStabilizer(
    private val candidate: HandPreference = HandPreference.UNKNOWN,
    private val candidateCount: Int = 0,
    private val requiredStableCount: Int = DEFAULT_REQUIRED_STABLE_COUNT,
) {
    fun record(result: HandPreference, current: HandPreference): HandPreferenceStabilization {
        if (result == HandPreference.UNKNOWN || result == current) {
            return HandPreferenceStabilization(
                stabilizer = reset(),
                preference = current,
            )
        }

        val nextCount = if (result == candidate) candidateCount + 1 else 1
        if (nextCount >= requiredStableCount) {
            return HandPreferenceStabilization(
                stabilizer = reset(),
                preference = result,
            )
        }

        return HandPreferenceStabilization(
            stabilizer = copy(candidate = result, candidateCount = nextCount),
            preference = current,
        )
    }

    private fun reset(): HandPreferenceStabilizer {
        return copy(candidate = HandPreference.UNKNOWN, candidateCount = 0)
    }

    private companion object {
        const val DEFAULT_REQUIRED_STABLE_COUNT = 3
    }
}

data class HandPreferenceStabilization(
    val stabilizer: HandPreferenceStabilizer,
    val preference: HandPreference,
)

data class ChatUiState(
    val inputText: String = "",
    val pendingImage: PendingImage? = null,
    val messages: List<ChatMessage> = emptyList(),
    val followUpSuggestions: Map<String, List<String>> = emptyMap(),
    val errorMessage: String? = null,
) {
    val isSending: Boolean
        get() = messages.any { it.status == MessageStatus.SENDING }

    val canSend: Boolean
        get() = (inputText.isNotBlank() || pendingImage != null) && !isSending
}

class ChatSession(
    initialState: ChatUiState = ChatUiState(),
    private val chatEngine: ChatEngine = MockChatEngine,
    private val followUpEngine: ChatEngine? = null,
    private val imageGenerationEngine: ImageGenerationEngine = DisabledImageGenerationEngine,
    private val webSearchEngine: WebSearchEngine = DisabledWebSearchEngine,
    private val messageStore: MessageStore? = null,
    private val maxContextMessages: Int = 10,
    private val onStateChanged: (ChatUiState) -> Unit = {},
) {
    var state: ChatUiState = initialState
        private set

    fun updateInput(text: String) {
        state = state.copy(inputText = text, errorMessage = null)
        onStateChanged(state)
    }

    fun updatePendingImage(image: PendingImage?) {
        state = state.copy(pendingImage = image, errorMessage = null)
        onStateChanged(state)
    }

    suspend fun loadHistory() {
        val history = messageStore?.loadMessages().orEmpty()
        state = state.copy(messages = history, errorMessage = null)
        onStateChanged(state)
    }

    suspend fun send(
        enableWebSearch: Boolean = false,
        enableImageGeneration: Boolean = false,
    ): Boolean {
        if (enableImageGeneration) {
            return generateImage()
        }
        val text = state.inputText.trim()
        val image = state.pendingImage
        if ((text.isEmpty() && image == null) || state.isSending) {
            return false
        }

        val messageText = text.ifBlank { IMAGE_ONLY_MESSAGE_TEXT }
        val webSearchQuery = if (image == null) {
            if (enableWebSearch) text else text.toWebSearchQuery()
        } else {
            null
        }
        val userMessage = newMessage(
            role = ChatRole.USER,
            content = messageText,
            imageUri = image?.uri,
            imageDataUrl = image?.dataUrl,
        )
        val assistantMessage = newMessage(
            role = ChatRole.ASSISTANT,
            content = if (webSearchQuery == null) THINKING_TEXT else SEARCH_THINKING_TEXT,
            status = MessageStatus.SENDING,
            nextIndex = state.messages.size + 2,
        )
        state = state.copy(
            inputText = "",
            pendingImage = null,
            messages = state.messages + userMessage + assistantMessage,
            followUpSuggestions = state.followUpSuggestions - assistantMessage.id,
            errorMessage = null,
        )
        messageStore?.saveMessage(userMessage)
        onStateChanged(state)

        val requestContext = if (webSearchQuery == null) {
            (state.messages.filterNot { it.id == assistantMessage.id }).takeLast(maxContextMessages)
        } else {
            val searchResult = webSearchEngine.search(webSearchQuery)
            if (searchResult.isFailure) {
                val failedAssistantMessage = assistantMessage.withReplyResult(
                    Result.failure(searchResult.exceptionOrNull() ?: IllegalStateException(SEARCH_ERROR_TEXT)),
                )
                state = state.copy(
                    messages = state.messages.replaceMessage(failedAssistantMessage),
                    errorMessage = SEARCH_ERROR_TEXT,
                )
                messageStore?.saveMessage(failedAssistantMessage)
                onStateChanged(state)
                return true
            }
            val searchSummary = searchResult.getOrThrow().toSearchContext(webSearchQuery)
            (state.messages.filterNot { it.id == assistantMessage.id } + searchSummary).takeLast(maxContextMessages)
        }

        val replyResult = generateAssistantReply(
            assistantMessage = assistantMessage,
            requestContext = requestContext,
        )
        val assistantReply = replyResult.getOrNull()?.toAssistantReplyPayload()
        val finishedAssistantMessage = assistantMessage.withReplyResult(replyResult)
        val followUpSuggestions = if (replyResult.isSuccess) {
            followUpSuggestionsFor(
                remoteSuggestions = assistantReply?.followUpQuestions.orEmpty(),
                userQuestion = text,
            )
        } else {
            emptyList()
        }
        state = state.copy(
            messages = state.messages.replaceMessage(finishedAssistantMessage),
            followUpSuggestions = if (followUpSuggestions.isEmpty()) {
                state.followUpSuggestions - finishedAssistantMessage.id
            } else {
                state.followUpSuggestions + (finishedAssistantMessage.id to followUpSuggestions)
            },
            errorMessage = if (replyResult.isSuccess) null else REPLY_ERROR_TEXT,
        )
        messageStore?.saveMessage(finishedAssistantMessage)
        onStateChanged(state)
        return true
    }

    suspend fun generateImage(): Boolean {
        val prompt = state.inputText.trim()
        if (prompt.isEmpty() || state.isSending) {
            return false
        }

        val userMessage = newMessage(ChatRole.USER, "生成图片：$prompt")
        val assistantMessage = newMessage(
            role = ChatRole.ASSISTANT,
            content = IMAGE_THINKING_TEXT,
            status = MessageStatus.SENDING,
            nextIndex = state.messages.size + 2,
        )
        state = state.copy(
            inputText = "",
            messages = state.messages + userMessage + assistantMessage,
            followUpSuggestions = state.followUpSuggestions - assistantMessage.id,
            errorMessage = null,
        )
        messageStore?.saveMessage(userMessage)
        onStateChanged(state)

        val imageResult = imageGenerationEngine.generateImage(prompt)
            .map { imageUrl -> "图片已生成：\n$imageUrl" }
        val finishedAssistantMessage = assistantMessage.withReplyResult(imageResult)
        state = state.copy(
            messages = state.messages.replaceMessage(finishedAssistantMessage),
            followUpSuggestions = state.followUpSuggestions - finishedAssistantMessage.id,
            errorMessage = if (imageResult.isSuccess) null else IMAGE_ERROR_TEXT,
        )
        messageStore?.saveMessage(finishedAssistantMessage)
        onStateChanged(state)
        return true
    }

    suspend fun toggleReaction(messageId: String, selected: Reaction): Boolean {
        val message = state.messages.firstOrNull { it.id == messageId } ?: return false
        val updatedMessage = message.withReaction(selected)
        state = state.copy(messages = state.messages.replaceMessage(updatedMessage))
        messageStore?.updateReaction(messageId, updatedMessage.reaction)
        onStateChanged(state)
        return true
    }

    suspend fun regenerate(messageId: String): Boolean {
        if (state.isSending) {
            return false
        }
        val messageIndex = state.messages.indexOfFirst { it.id == messageId }
        if (messageIndex < 0 || state.messages[messageIndex].role != ChatRole.ASSISTANT) {
            return false
        }
        val imagePrompt = state.messages
            .take(messageIndex)
            .lastOrNull { it.role == ChatRole.USER }
            ?.content
            ?.toImagePrompt()

        val pendingMessage = state.messages[messageIndex].copy(
            content = if (imagePrompt == null) THINKING_TEXT else IMAGE_THINKING_TEXT,
            status = MessageStatus.SENDING,
            reaction = Reaction.NONE,
        )
        state = state.copy(
            messages = state.messages.replaceMessage(pendingMessage),
            followUpSuggestions = state.followUpSuggestions - pendingMessage.id,
            errorMessage = null,
        )
        onStateChanged(state)

        val replyResult = if (imagePrompt == null) {
            val requestContext = state.messages
                .take(messageIndex)
                .takeLast(maxContextMessages)
            generateAssistantReply(
                assistantMessage = pendingMessage,
                requestContext = requestContext,
            )
        } else {
            imageGenerationEngine.generateImage(imagePrompt)
                .map { imageUrl -> "图片已生成：\n$imageUrl" }
        }
        val previousUserText = state.messages
            .take(messageIndex)
            .lastOrNull { it.role == ChatRole.USER }
            ?.content
            .orEmpty()
        val assistantReply = if (imagePrompt == null) replyResult.getOrNull()?.toAssistantReplyPayload() else null
        val finishedMessage = pendingMessage.withReplyResult(replyResult)
        val followUpSuggestions = if (imagePrompt == null && replyResult.isSuccess) {
            followUpSuggestionsFor(
                remoteSuggestions = assistantReply?.followUpQuestions.orEmpty(),
                userQuestion = previousUserText,
            )
        } else {
            emptyList()
        }
        state = state.copy(
            messages = state.messages.replaceMessage(finishedMessage),
            followUpSuggestions = if (followUpSuggestions.isEmpty()) {
                state.followUpSuggestions - finishedMessage.id
            } else {
                state.followUpSuggestions + (finishedMessage.id to followUpSuggestions)
            },
            errorMessage = if (replyResult.isSuccess) null else if (imagePrompt == null) REPLY_ERROR_TEXT else IMAGE_ERROR_TEXT,
        )
        messageStore?.saveMessage(finishedMessage)
        onStateChanged(state)
        return true
    }

    suspend fun refreshLatestFollowUpSuggestions(): Boolean {
        val assistantIndex = state.messages.indexOfLast { message ->
            message.role == ChatRole.ASSISTANT &&
                message.status == MessageStatus.SUCCESS &&
                !message.content.isImageReply()
        }
        if (assistantIndex < 0) {
            return false
        }
        val assistantAnswer = state.messages[assistantIndex]
        val userQuestion = state.messages
            .take(assistantIndex)
            .lastOrNull { it.role == ChatRole.USER }
            ?.content
            .orEmpty()
        if (state.followUpSuggestions[assistantAnswer.id].orEmpty().isNotEmpty()) {
            return true
        }
        val fallback = localFollowUpSuggestions(userQuestion)
        if (fallback.isEmpty()) {
            return false
        }
        state = state.copy(
            followUpSuggestions = state.followUpSuggestions + (assistantAnswer.id to fallback),
        )
        onStateChanged(state)
        return false
    }

    private suspend fun generateAssistantReply(
        assistantMessage: ChatMessage,
        requestContext: List<ChatMessage>,
    ): Result<String> {
        val streamingEngine = chatEngine as? StreamingChatEngine
        if (streamingEngine == null) {
            return chatEngine.generateReply(requestContext)
        }
        val content = StringBuilder()
        return streamingEngine.generateStreamingReply(requestContext) { delta ->
            if (delta.isBlank()) {
                return@generateStreamingReply
            }
            content.append(delta)
            state = state.copy(
                messages = state.messages.replaceMessage(
                    assistantMessage.copy(
                        content = content.toString().toAssistantReplyPayload().answer,
                        status = MessageStatus.SENDING,
                    ),
                ),
            )
            onStateChanged(state)
        }
    }

    private fun newMessage(
        role: ChatRole,
        content: String,
        imageUri: String? = null,
        imageDataUrl: String? = null,
        status: MessageStatus = MessageStatus.SUCCESS,
        nextIndex: Int = state.messages.size + 1,
    ): ChatMessage {
        val idPrefix = if (role == ChatRole.USER) "user" else "assistant"
        return ChatMessage(
            id = "$idPrefix-$nextIndex",
            role = role,
            content = content,
            imageUri = imageUri,
            imageDataUrl = imageDataUrl,
            status = status,
            createdAtMillis = nextIndex.toLong(),
        )
    }

    private fun ChatMessage.withReplyResult(result: Result<String>): ChatMessage {
        return if (result.isSuccess) {
            copy(
                content = result.getOrThrow().toAssistantReplyPayload().answer,
                status = MessageStatus.SUCCESS,
            )
        } else {
            copy(
                content = result.exceptionOrNull()?.message ?: MOCK_ERROR_TEXT,
                status = MessageStatus.FAILED,
            )
        }
    }

    private companion object {
        const val THINKING_TEXT = "正在思考..."
        const val IMAGE_THINKING_TEXT = "正在生成图片..."
        const val SEARCH_THINKING_TEXT = "正在联网搜索..."
        const val IMAGE_ONLY_MESSAGE_TEXT = "请描述这张图片"
        const val REPLY_ERROR_TEXT = "AI 回复失败，请稍后重试"
        const val IMAGE_ERROR_TEXT = "图片生成失败，请稍后重试"
        const val SEARCH_ERROR_TEXT = "联网搜索失败，请稍后重试"
        const val MOCK_ERROR_TEXT = "Mock 回复失败"
    }
}

object MockChatEngine : ChatEngine {
    override suspend fun generateReply(context: List<ChatMessage>): Result<String> {
        val text = context.lastOrNull { it.role == ChatRole.USER }?.content.orEmpty()
        if (text.contains("失败")) {
            return Result.failure(IllegalStateException("Mock 回复失败"))
        }
        return Result.success("Mock 回复：我已收到「$text」，后续会接入远端大模型。")
    }
}

private fun List<ChatMessage>.replaceMessage(updatedMessage: ChatMessage): List<ChatMessage> {
    return map { message ->
        if (message.id == updatedMessage.id) {
            updatedMessage
        } else {
            message
        }
    }
}

private fun String.toWebSearchQuery(): String? {
    val prefixes = listOf("联网：", "联网:", "搜索：", "搜索:")
    val prefix = prefixes.firstOrNull { startsWith(it) } ?: return null
    return removePrefix(prefix).trim().ifBlank { null }
}

private fun String.toImagePrompt(): String? {
    val prefix = "生成图片："
    return takeIf { startsWith(prefix) }
        ?.removePrefix(prefix)
        ?.trim()
        ?.ifBlank { null }
}

private fun String.isImageReply(): Boolean {
    return startsWith("图片已生成：")
}

private data class AssistantReplyPayload(
    val answer: String,
    val followUpQuestions: List<String>,
)

private fun String.toAssistantReplyPayload(): AssistantReplyPayload {
    val reply = trim()
    val header = FOLLOW_UP_HEADERS
        .map { it to reply.lastIndexOf(it) }
        .filter { (_, index) -> index >= 0 }
        .maxByOrNull { (_, index) -> index }
        ?: return AssistantReplyPayload(answer = reply, followUpQuestions = emptyList())
    val answer = reply.substring(0, header.second).trim()
    val followUpQuestions = reply
        .substring(header.second + header.first.length)
        .toFollowUpQuestions()
    return AssistantReplyPayload(
        answer = answer.ifBlank { reply },
        followUpQuestions = followUpQuestions,
    )
}

private fun String.toFollowUpQuestions(): List<String> {
    val normalized = normalizedFollowUpBreaks()
    val candidates = normalized.lines()
        .flatMap { line -> line.questionMarkSegments().ifEmpty { listOf(line) } }
    return candidates
        .map { line ->
            line.trim()
                .removePrefix("-")
                .removePrefix("*")
                .replace(Regex("^\\d+[.、)]\\s*"), "")
                .trim()
                .trim('"', '“', '”')
        }
        .mapNotNull { it.toUserFollowUpSuggestion() }
        .filter { it.isNotBlank() }
        .map { question ->
            if (question.endsWith("？") || question.endsWith("?")) question else "$question？"
        }
        .distinct()
        .take(2)
}

private fun String.questionMarkSegments(): List<String> {
    return Regex("[^？?]+[？?]")
        .findAll(this)
        .map { it.value.trim() }
        .filter { it.isNotBlank() }
        .toList()
}

private fun String.normalizedFollowUpBreaks(): String {
    return replace(
        Regex("([呢吗？?])\\s*(?=(要不要|需不需要|还想|可以|是否|你需要|你想|你是|帮我|再帮我|我想|我需要|今天|明天|后天|未来|附近|还有|能不能|怎么|如何|哪些))"),
        "$1\n",
    )
}

private fun String.toUserFollowUpSuggestion(): String? {
    val question = trim().trimEnd('？', '?').trim()
    if (question.isBlank()) {
        return null
    }
    return when {
        question.startsWith("需要帮你") -> question.removePrefix("需要帮你").toHelpMeActionQuestion()
        question.startsWith("要不要我帮你") -> question.removePrefix("要不要我帮你").toHelpMeActionQuestion()
        question.startsWith("要不要帮你") -> question.removePrefix("要不要帮你").toHelpMeActionQuestion()
        question.startsWith("要不要我") -> question.removePrefix("要不要我").toHelpMeActionQuestion()
        question.startsWith("可以帮你") -> question.removePrefix("可以帮你").toHelpMeActionQuestion()
        question.startsWith("你需要") -> question.removePrefix("你需要").removeSuffix("吗").toHelpMeQuestion()
        question.startsWith("你想") -> question.removePrefix("你想").removeSuffix("吗").toHelpMeQuestion()
        question.startsWith("你是") -> null
        question.startsWith("你") -> null
        else -> question
    }
}

private fun String.toHelpMeActionQuestion(): String? {
    val action = trim().removeSuffix("吗").trim()
    if (action.isBlank()) {
        return null
    }
    return if (action.startsWith("帮我")) action else "帮我$action"
}

private fun String.toHelpMeQuestion(): String? {
    val topic = trim().removeSuffix("吗").trim()
    if (topic.isBlank()) {
        return null
    }
    return when {
        topic.startsWith("帮我") -> topic
        topic.startsWith("查") || topic.startsWith("查询") || topic.startsWith("了解") || topic.startsWith("看看") -> "帮我$topic"
        else -> "帮我查$topic"
    }
}

private fun followUpSuggestionsFor(
    remoteSuggestions: List<String>,
    userQuestion: String,
): List<String> {
    val locationHint = userQuestion.weatherLocationHint()
    val normalizedRemoteSuggestions = remoteSuggestions
        .flatMap { it.splitCompactedFollowUp(locationHint) }
    return (normalizedRemoteSuggestions + localFollowUpSuggestions(userQuestion))
        .distinct()
        .take(2)
}

private fun String.splitCompactedFollowUp(locationHint: String?): List<String> {
    if (locationHint.isNullOrBlank() || count { it == '？' || it == '?' } != 1) {
        return listOf(this)
    }
    val splitText = replace(
        Regex("(情况|信息|预报|建议|安排|清单|路线)(?=${Regex.escape(locationHint)})"),
        "$1\n",
    )
    return splitText.lines()
        .map { it.trim() }
        .filter { it.isNotBlank() }
        .map { question ->
            if (question.endsWith("？") || question.endsWith("?")) question else "$question？"
        }
}

private fun localFollowUpSuggestions(userQuestion: String): List<String> {
    val suggestions = listOfNotNull(
        userQuestion.toWeatherClothingFollowUp(),
        userQuestion.toGenericFollowUp(),
    )
    return suggestions.distinct().take(2)
}

private fun String.toWeatherClothingFollowUp(): String? {
    if (!contains("天气")) {
        return null
    }
    val day = when {
        contains("明天") -> "明天"
        contains("后天") -> "后天"
        else -> "今天"
    }
    val location = weatherLocationHint()
        ?: return "${day}适合穿什么衣服？"
    return "$location$day 适合穿什么衣服？".replace("$day ", day)
}

private fun String.weatherLocationHint(): String? {
    return replace("联网：", "")
        .replace("联网:", "")
        .replace("搜索：", "")
        .replace("搜索:", "")
        .replace("天气怎么样", "")
        .replace("天气如何", "")
        .replace("天气", "")
        .replace("今天", "")
        .replace("明天", "")
        .replace("后天", "")
        .trim()
        .trim('，', ',', '。', '.', '？', '?')
        .trim()
        .removePrefix("的")
        .removeSuffix("的")
        .trim()
        .takeIf { it.length in 2..12 }
}

private fun String.toGenericFollowUp(): String? {
    if (isBlank()) {
        return null
    }
    return "再帮我展开讲讲重点和下一步"
}

private val FOLLOW_UP_HEADERS = listOf("追问建议：", "追问建议:")

private fun List<WebSearchResult>.toSearchContext(query: String): ChatMessage {
    val resultsText = take(5).mapIndexed { index, result ->
        "${index + 1}. ${result.title}\n${result.snippet}\n${result.url}"
    }.joinToString(separator = "\n\n")
    val content = """
        联网搜索关键词：$query
        以下是联网搜索结果摘要。请优先基于这些结果回答用户，并在回答末尾列出来源链接：
        $resultsText
    """.trimIndent()
    return ChatMessage(
        id = "web-search-context",
        role = ChatRole.USER,
        content = content,
        createdAtMillis = Long.MAX_VALUE,
    )
}

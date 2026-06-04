package com.example.myapplication.chat

data class ChatMessage(
    val id: String,
    val role: ChatRole,
    val content: String,
    val status: MessageStatus = MessageStatus.SUCCESS,
    val reaction: Reaction = Reaction.NONE,
    val createdAtMillis: Long,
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

interface MessageStore {
    suspend fun loadMessages(): List<ChatMessage>

    suspend fun saveMessage(message: ChatMessage)

    suspend fun updateReaction(messageId: String, reaction: Reaction)
}

interface ChatRepository {
    suspend fun loadHistory(): List<ChatMessage>

    suspend fun sendMessage(text: String): Result<List<ChatMessage>>

    suspend fun updateReaction(messageId: String, reaction: Reaction)
}

interface HandPreferenceDetector {
    suspend fun detect(): HandPreference
}

data class ChatUiState(
    val inputText: String = "",
    val messages: List<ChatMessage> = emptyList(),
    val errorMessage: String? = null,
) {
    val isSending: Boolean
        get() = messages.any { it.status == MessageStatus.SENDING }

    val canSend: Boolean
        get() = inputText.isNotBlank() && !isSending
}

class ChatSession(
    initialState: ChatUiState = ChatUiState(),
    private val chatEngine: ChatEngine = MockChatEngine,
    private val maxContextMessages: Int = 10,
    private val onStateChanged: (ChatUiState) -> Unit = {},
) {
    var state: ChatUiState = initialState
        private set

    fun updateInput(text: String) {
        state = state.copy(inputText = text, errorMessage = null)
        onStateChanged(state)
    }

    suspend fun send(): Boolean {
        val text = state.inputText.trim()
        if (text.isEmpty() || state.isSending) {
            return false
        }

        val userMessage = newMessage(ChatRole.USER, text)
        val assistantMessage = newMessage(
            role = ChatRole.ASSISTANT,
            content = "正在思考...",
            status = MessageStatus.SENDING,
            nextIndex = state.messages.size + 2,
        )
        val requestContext = (state.messages + userMessage).takeLast(maxContextMessages)
        state = state.copy(
            inputText = "",
            messages = state.messages + userMessage + assistantMessage,
            errorMessage = null,
        )
        onStateChanged(state)

        val replyResult = chatEngine.generateReply(requestContext)
        state = if (replyResult.isSuccess) {
            state.copy(
                messages = state.messages.replaceMessage(
                    id = assistantMessage.id,
                    content = replyResult.getOrThrow(),
                    status = MessageStatus.SUCCESS,
                ),
                errorMessage = null,
            )
        } else {
            state.copy(
                messages = state.messages.replaceMessage(
                    id = assistantMessage.id,
                    content = replyResult.exceptionOrNull()?.message ?: "Mock 回复失败",
                    status = MessageStatus.FAILED,
                ),
                errorMessage = "AI 回复失败，请稍后重试",
            )
        }
        onStateChanged(state)
        return true
    }

    private fun newMessage(
        role: ChatRole,
        content: String,
        status: MessageStatus = MessageStatus.SUCCESS,
        nextIndex: Int = state.messages.size + 1,
    ): ChatMessage {
        val idPrefix = if (role == ChatRole.USER) "user" else "assistant"
        return ChatMessage(
            id = "$idPrefix-$nextIndex",
            role = role,
            content = content,
            status = status,
            createdAtMillis = nextIndex.toLong(),
        )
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

private fun List<ChatMessage>.replaceMessage(
    id: String,
    content: String,
    status: MessageStatus,
): List<ChatMessage> {
    return map { message ->
        if (message.id == id) {
            message.copy(content = content, status = status)
        } else {
            message
        }
    }
}

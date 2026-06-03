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
    val canSend: Boolean
        get() = inputText.isNotBlank()
}

class ChatSession(
    initialState: ChatUiState = ChatUiState(),
    private val replyGenerator: (String) -> Result<String> = ::mockReplyFor,
) {
    var state: ChatUiState = initialState
        private set

    fun updateInput(text: String) {
        state = state.copy(inputText = text, errorMessage = null)
    }

    fun send(): Boolean {
        val text = state.inputText.trim()
        if (text.isEmpty()) {
            return false
        }

        val userMessage = newMessage(ChatRole.USER, text)
        val replyResult = replyGenerator(text)
        val nextMessages = state.messages + userMessage
        state = if (replyResult.isSuccess) {
            state.copy(
                inputText = "",
                messages = nextMessages + newMessage(
                    role = ChatRole.ASSISTANT,
                    content = replyResult.getOrThrow(),
                ),
                errorMessage = null,
            )
        } else {
            state.copy(
                inputText = "",
                messages = nextMessages + newMessage(
                    role = ChatRole.ASSISTANT,
                    content = replyResult.exceptionOrNull()?.message ?: "Mock 回复失败",
                    status = MessageStatus.FAILED,
                ),
                errorMessage = "AI 回复失败，请稍后重试",
            )
        }
        return true
    }

    private fun newMessage(
        role: ChatRole,
        content: String,
        status: MessageStatus = MessageStatus.SUCCESS,
    ): ChatMessage {
        val idPrefix = if (role == ChatRole.USER) "user" else "assistant"
        val nextIndex = state.messages.size + 1
        return ChatMessage(
            id = "$idPrefix-$nextIndex",
            role = role,
            content = content,
            status = status,
            createdAtMillis = nextIndex.toLong(),
        )
    }
}

fun mockReplyFor(text: String): Result<String> {
    if (text.contains("失败")) {
        return Result.failure(IllegalStateException("Mock 回复失败"))
    }
    return Result.success("Mock 回复：我已收到「$text」，后续会接入远端大模型。")
}

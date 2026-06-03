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

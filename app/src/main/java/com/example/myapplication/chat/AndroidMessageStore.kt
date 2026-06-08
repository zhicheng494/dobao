package com.example.myapplication.chat

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

class AndroidMessageStore(context: Context) : MessageStore {
    private val preferences = context.applicationContext.getSharedPreferences(
        "chat_messages",
        Context.MODE_PRIVATE,
    )

    override suspend fun loadMessages(): List<ChatMessage> {
        val rawMessages = preferences.getString(KEY_MESSAGES, "[]").orEmpty()
        return runCatching {
            val array = JSONArray(rawMessages)
            buildList {
                for (index in 0 until array.length()) {
                    add(array.getJSONObject(index).toChatMessage())
                }
            }.sortedBy { it.createdAtMillis }
        }.getOrDefault(emptyList())
    }

    override suspend fun saveMessage(message: ChatMessage) {
        val messages = loadMessages().toMutableList()
        val index = messages.indexOfFirst { it.id == message.id }
        if (index >= 0) {
            messages[index] = message
        } else {
            messages += message
        }
        saveMessages(messages.sortedBy { it.createdAtMillis })
    }

    override suspend fun updateReaction(messageId: String, reaction: Reaction) {
        val messages = loadMessages().map { message ->
            if (message.id == messageId) {
                message.copy(reaction = reaction)
            } else {
                message
            }
        }
        saveMessages(messages)
    }

    private fun saveMessages(messages: List<ChatMessage>) {
        val array = JSONArray()
        messages.forEach { message ->
            array.put(message.toJson())
        }
        preferences.edit()
            .putString(KEY_MESSAGES, array.toString())
            .apply()
    }

    private fun ChatMessage.toJson(): JSONObject {
        return JSONObject()
            .put("id", id)
            .put("role", role.name)
            .put("content", content)
            .put("status", status.name)
            .put("reaction", reaction.name)
            .put("createdAtMillis", createdAtMillis)
    }

    private fun JSONObject.toChatMessage(): ChatMessage {
        return ChatMessage(
            id = getString("id"),
            role = ChatRole.valueOf(getString("role")),
            content = getString("content"),
            status = MessageStatus.valueOf(optString("status", MessageStatus.SUCCESS.name)),
            reaction = Reaction.valueOf(optString("reaction", Reaction.NONE.name)),
            createdAtMillis = getLong("createdAtMillis"),
        )
    }

    private companion object {
        const val KEY_MESSAGES = "messages"
    }
}

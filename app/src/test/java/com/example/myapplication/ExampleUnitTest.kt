package com.example.myapplication

import com.example.myapplication.chat.ChatMessage
import com.example.myapplication.chat.ChatRole
import com.example.myapplication.chat.Reaction
import com.example.myapplication.chat.withReaction
import org.junit.Test

import org.junit.Assert.*

class ExampleUnitTest {
    @Test
    fun newMessageDefaultsToNoReaction() {
        val message = ChatMessage(
            id = "m1",
            role = ChatRole.ASSISTANT,
            content = "你好，我是 AI 智能助手。",
            createdAtMillis = 1L,
        )

        assertEquals(Reaction.NONE, message.reaction)
    }

    @Test
    fun selectingSameReactionClearsIt() {
        val message = assistantMessage(reaction = Reaction.LIKED)

        val updated = message.withReaction(Reaction.LIKED)

        assertEquals(Reaction.NONE, updated.reaction)
    }

    @Test
    fun selectingOppositeReactionReplacesPreviousReaction() {
        val message = assistantMessage(reaction = Reaction.LIKED)

        val updated = message.withReaction(Reaction.DISLIKED)

        assertEquals(Reaction.DISLIKED, updated.reaction)
    }

    @Test
    fun updatingReactionKeepsMessageContent() {
        val message = assistantMessage()

        val updated = message.withReaction(Reaction.LIKED)

        assertEquals(message.id, updated.id)
        assertEquals(message.role, updated.role)
        assertEquals(message.content, updated.content)
        assertEquals(message.status, updated.status)
        assertEquals(message.createdAtMillis, updated.createdAtMillis)
    }

    private fun assistantMessage(reaction: Reaction = Reaction.NONE): ChatMessage {
        return ChatMessage(
            id = "a1",
            role = ChatRole.ASSISTANT,
            content = "这是一个测试回复。",
            reaction = reaction,
            createdAtMillis = 1L,
        )
    }
}

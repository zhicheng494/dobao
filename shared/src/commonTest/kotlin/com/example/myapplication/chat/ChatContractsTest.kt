package com.example.myapplication.chat

import kotlin.test.Test
import kotlin.test.assertEquals

class ChatContractsTest {
    @Test
    fun newMessageDefaultsToNoReaction() {
        val message = ChatMessage(
            id = "m1",
            role = ChatRole.ASSISTANT,
            content = "hello",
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
            content = "test reply",
            reaction = reaction,
            createdAtMillis = 1L,
        )
    }
}

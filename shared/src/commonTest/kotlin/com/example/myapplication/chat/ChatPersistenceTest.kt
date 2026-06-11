package com.example.myapplication.chat

import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ChatPersistenceTest {
    @Test
    fun loadHistoryRestoresMessagesFromStore() = runBlocking {
        val store = InMemoryMessageStore()
        val history = listOf(
            testMessage(id = "user-1", role = ChatRole.USER, content = "hello", createdAtMillis = 1L),
            testMessage(id = "assistant-2", role = ChatRole.ASSISTANT, content = "hi", createdAtMillis = 2L),
        )
        history.forEach { store.saveMessage(it) }
        val session = ChatSession(messageStore = store)

        session.loadHistory()

        assertEquals(history, session.state.messages)
    }

    @Test
    fun sendPersistsUserAndAssistantMessages() = runBlocking {
        val store = InMemoryMessageStore()
        val session = ChatSession(messageStore = store)

        session.updateInput("hello")
        session.send()

        val saved = store.loadMessages()
        assertEquals(2, saved.size)
        assertEquals(ChatRole.USER, saved[0].role)
        assertEquals(ChatRole.ASSISTANT, saved[1].role)
        assertEquals(MessageStatus.SUCCESS, saved[1].status)
    }

    @Test
    fun failedReplyIsPersistedWithoutDroppingUserMessage() = runBlocking {
        val store = InMemoryMessageStore()
        val session = ChatSession(
            messageStore = store,
            chatEngine = object : ChatEngine {
                override suspend fun generateReply(context: List<ChatMessage>): Result<String> {
                    return Result.failure(IllegalStateException("boom"))
                }
            },
        )

        session.updateInput("hello")
        session.send()

        val saved = store.loadMessages()
        assertEquals(2, saved.size)
        assertEquals(ChatRole.USER, saved[0].role)
        assertEquals(MessageStatus.FAILED, saved[1].status)
    }

    @Test
    fun toggleReactionUpdatesStateAndStoreMutually() = runBlocking {
        val store = InMemoryMessageStore()
        val assistant = testMessage(
            id = "assistant-1",
            role = ChatRole.ASSISTANT,
            content = "hi",
            reaction = Reaction.LIKED,
        )
        store.saveMessage(assistant)
        val session = ChatSession(messageStore = store)
        session.loadHistory()

        assertTrue(session.toggleReaction("assistant-1", Reaction.DISLIKED))

        assertEquals(Reaction.DISLIKED, session.state.messages.single().reaction)
        assertEquals(Reaction.DISLIKED, store.loadMessages().single().reaction)

        assertTrue(session.toggleReaction("assistant-1", Reaction.DISLIKED))
        assertEquals(Reaction.NONE, store.loadMessages().single().reaction)
    }

    @Test
    fun regenerateReplacesAssistantMessageInPlace() = runBlocking {
        val store = InMemoryMessageStore()
        val history = listOf(
            testMessage(id = "user-1", role = ChatRole.USER, content = "first", createdAtMillis = 1L),
            testMessage(id = "assistant-2", role = ChatRole.ASSISTANT, content = "old", createdAtMillis = 2L),
        )
        history.forEach { store.saveMessage(it) }
        val session = ChatSession(
            messageStore = store,
            chatEngine = object : ChatEngine {
                override suspend fun generateReply(context: List<ChatMessage>): Result<String> {
                    assertEquals(listOf("first"), context.map { it.content })
                    return Result.success("new")
                }
            },
        )
        session.loadHistory()

        assertTrue(session.regenerate("assistant-2"))

        val saved = store.loadMessages()
        assertEquals(listOf("user-1", "assistant-2"), saved.map { it.id })
        assertEquals("new", saved[1].content)
        assertEquals(MessageStatus.SUCCESS, saved[1].status)
    }

    @Test
    fun regenerateEmitsSendingStateBeforeFinalReply() = runBlocking {
        val store = InMemoryMessageStore()
        val history = listOf(
            testMessage(id = "user-1", role = ChatRole.USER, content = "first", createdAtMillis = 1L),
            testMessage(id = "assistant-2", role = ChatRole.ASSISTANT, content = "old", createdAtMillis = 2L),
        )
        history.forEach { store.saveMessage(it) }
        val states = mutableListOf<ChatUiState>()
        val session = ChatSession(
            messageStore = store,
            chatEngine = object : ChatEngine {
                override suspend fun generateReply(context: List<ChatMessage>): Result<String> {
                    return Result.success("new")
                }
            },
            onStateChanged = { states += it },
        )
        session.loadHistory()

        assertTrue(session.regenerate("assistant-2"))

        assertTrue(
            states.any { state ->
                state.messages.any { message ->
                    message.id == "assistant-2" && message.status == MessageStatus.SENDING
                }
            },
        )
        assertEquals("new", session.state.messages.last().content)
    }

    @Test
    fun regenerateIgnoresUserMessage() = runBlocking {
        val store = InMemoryMessageStore()
        val user = testMessage(id = "user-1", role = ChatRole.USER, content = "first")
        store.saveMessage(user)
        val session = ChatSession(messageStore = store)
        session.loadHistory()

        assertFalse(session.regenerate("user-1"))
    }

    private fun testMessage(
        id: String,
        role: ChatRole,
        content: String,
        status: MessageStatus = MessageStatus.SUCCESS,
        reaction: Reaction = Reaction.NONE,
        createdAtMillis: Long = 1L,
    ): ChatMessage {
        return ChatMessage(
            id = id,
            role = role,
            content = content,
            status = status,
            reaction = reaction,
            createdAtMillis = createdAtMillis,
        )
    }
}

package com.example.myapplication.chat

import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ChatSessionTest {
    @Test
    fun blankInputCannotSend() = runBlocking {
        val session = ChatSession()

        session.updateInput("   ")

        assertFalse(session.state.canSend)
        assertFalse(session.send())
        assertEquals(emptyList(), session.state.messages)
    }

    @Test
    fun sendAddsUserMessageAndMockAssistantReply() = runBlocking {
        val session = ChatSession()

        session.updateInput("hello")
        val sent = session.send()

        assertTrue(sent)
        assertEquals("", session.state.inputText)
        assertEquals(2, session.state.messages.size)
        assertEquals(ChatRole.USER, session.state.messages[0].role)
        assertEquals("hello", session.state.messages[0].content)
        assertEquals(ChatRole.ASSISTANT, session.state.messages[1].role)
        assertEquals(MessageStatus.SUCCESS, session.state.messages[1].status)
        assertTrue(session.state.messages[1].content.contains("Mock 回复"))
        assertNull(session.state.errorMessage)
    }

    @Test
    fun mockFailureKeepsUserMessageAndShowsFailedAssistantMessage() = runBlocking {
        val session = ChatSession()

        session.updateInput("模拟失败")
        val sent = session.send()

        assertTrue(sent)
        assertEquals(2, session.state.messages.size)
        assertEquals(ChatRole.USER, session.state.messages[0].role)
        assertEquals(ChatRole.ASSISTANT, session.state.messages[1].role)
        assertEquals(MessageStatus.FAILED, session.state.messages[1].status)
        assertEquals("AI 回复失败，请稍后重试", session.state.errorMessage)
    }

    @Test
    fun sendPassesRecentContextToChatEngine() = runBlocking {
        var capturedContext = emptyList<ChatMessage>()
        val session = ChatSession(
            chatEngine = object : ChatEngine {
                override suspend fun generateReply(context: List<ChatMessage>): Result<String> {
                    capturedContext = context
                    return Result.success("remote reply")
                }
            },
            maxContextMessages = 3,
        )

        session.updateInput("first")
        session.send()
        session.updateInput("second")
        session.send()

        assertEquals(3, capturedContext.size)
        assertEquals("remote reply", session.state.messages.last().content)
        assertEquals("second", capturedContext.last().content)
    }

    @Test
    fun sendImmediatelyClearsInputAndDisablesAnotherSendWhileWaiting() = runBlocking {
        val states = mutableListOf<ChatUiState>()
        val session = ChatSession(
            chatEngine = object : ChatEngine {
                override suspend fun generateReply(context: List<ChatMessage>): Result<String> {
                    assertEquals("", states.last().inputText)
                    assertFalse(states.last().canSend)
                    return Result.success("remote reply")
                }
            },
            onStateChanged = { states += it },
        )

        session.updateInput("hello")
        assertTrue(session.send())

        val sendingState = states.first { it.messages.any { message -> message.status == MessageStatus.SENDING } }
        assertEquals("", sendingState.inputText)
        assertFalse(sendingState.canSend)
    }
}

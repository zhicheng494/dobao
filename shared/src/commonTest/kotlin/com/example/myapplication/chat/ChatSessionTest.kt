package com.example.myapplication.chat

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ChatSessionTest {
    @Test
    fun blankInputCannotSend() {
        val session = ChatSession()

        session.updateInput("   ")

        assertFalse(session.state.canSend)
        assertFalse(session.send())
        assertEquals(emptyList(), session.state.messages)
    }

    @Test
    fun sendAddsUserMessageAndMockAssistantReply() {
        val session = ChatSession()

        session.updateInput("介绍一下这个项目")
        val sent = session.send()

        assertTrue(sent)
        assertEquals("", session.state.inputText)
        assertEquals(2, session.state.messages.size)
        assertEquals(ChatRole.USER, session.state.messages[0].role)
        assertEquals("介绍一下这个项目", session.state.messages[0].content)
        assertEquals(ChatRole.ASSISTANT, session.state.messages[1].role)
        assertEquals(MessageStatus.SUCCESS, session.state.messages[1].status)
        assertTrue(session.state.messages[1].content.contains("Mock 回复"))
        assertNull(session.state.errorMessage)
    }

    @Test
    fun mockFailureKeepsUserMessageAndShowsFailedAssistantMessage() {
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
}

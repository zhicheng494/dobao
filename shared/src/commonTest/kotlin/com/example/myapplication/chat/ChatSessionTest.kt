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
    fun sendSupportsImageWithText() = runBlocking {
        var capturedContext = emptyList<ChatMessage>()
        val session = ChatSession(
            chatEngine = object : ChatEngine {
                override suspend fun generateReply(context: List<ChatMessage>): Result<String> {
                    capturedContext = context
                    return Result.success("image reply")
                }
            },
        )

        session.updateInput("这是什么")
        session.updatePendingImage(PendingImage(uri = "content://image/1", dataUrl = "data:image/png;base64,abc"))
        val sent = session.send()

        assertTrue(sent)
        assertNull(session.state.pendingImage)
        assertEquals("这是什么", session.state.messages[0].content)
        assertEquals("content://image/1", session.state.messages[0].imageUri)
        assertEquals("data:image/png;base64,abc", capturedContext.last().imageDataUrl)
    }

    @Test
    fun sendSupportsImageOnly() = runBlocking {
        var capturedContext = emptyList<ChatMessage>()
        val session = ChatSession(
            chatEngine = object : ChatEngine {
                override suspend fun generateReply(context: List<ChatMessage>): Result<String> {
                    capturedContext = context
                    return Result.success("image only reply")
                }
            },
        )

        session.updatePendingImage(PendingImage(uri = "content://image/2", dataUrl = "data:image/jpeg;base64,def"))
        val sent = session.send()

        assertTrue(sent)
        assertEquals("", session.state.inputText)
        assertNull(session.state.pendingImage)
        assertEquals("请描述这张图片", capturedContext.last().content)
        assertEquals("data:image/jpeg;base64,def", capturedContext.last().imageDataUrl)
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

    @Test
    fun sendParsesFollowUpQuestionsFromMainReply() = runBlocking {
        val session = ChatSession(
            chatEngine = object : ChatEngine {
                override suspend fun generateReply(context: List<ChatMessage>): Result<String> {
                    return Result.success(
                        """
                            今天适合带伞，傍晚可能有雷阵雨。

                            追问建议：
                            未来三天还会下雨吗？
                            今天适合穿什么衣服？
                        """.trimIndent(),
                    )
                }
            },
        )

        session.updateInput("广州今天天气怎么样")
        assertTrue(session.send())

        val assistant = session.state.messages.last()
        assertEquals("今天适合带伞，傍晚可能有雷阵雨。", assistant.content)
        assertEquals(
            listOf("未来三天还会下雨吗？", "今天适合穿什么衣服？"),
            session.state.followUpSuggestions[assistant.id],
        )
        assertTrue(session.refreshLatestFollowUpSuggestions())
    }

    @Test
    fun sendSplitsAndNormalizesAssistantStyleFollowUpQuestions() = runBlocking {
        val session = ChatSession(
            chatEngine = object : ChatEngine {
                override suspend fun generateReply(context: List<ChatMessage>): Result<String> {
                    return Result.success(
                        """
                            明天福州多云转小雨。

                            追问建议：
                            你是打算近期去福州游玩吗你需要逐小时的降雨预报信息吗？
                        """.trimIndent(),
                    )
                }
            },
        )

        session.updateInput("明天福州天气怎么样")
        assertTrue(session.send())

        val assistant = session.state.messages.last()
        assertEquals(
            listOf("帮我查逐小时的降雨预报信息？", "福州明天适合穿什么衣服？"),
            session.state.followUpSuggestions[assistant.id],
        )
    }

    @Test
    fun sendSplitsCompactedFollowUpQuestionsAroundLocation() = runBlocking {
        val session = ChatSession(
            chatEngine = object : ChatEngine {
                override suspend fun generateReply(context: List<ChatMessage>): Result<String> {
                    return Result.success(
                        """
                            后天福州可能有雨。

                            追问建议：
                            帮我查询福州未来一周的天气情况福州阴雨天适合去的室内景点有哪些？
                        """.trimIndent(),
                    )
                }
            },
        )

        session.updateInput("后天的福州天气怎么样")
        assertTrue(session.send())

        val assistant = session.state.messages.last()
        assertEquals(
            listOf("帮我查询福州未来一周的天气情况？", "福州阴雨天适合去的室内景点有哪些？"),
            session.state.followUpSuggestions[assistant.id],
        )
    }

    @Test
    fun sendSplitsFollowUpQuestionsByQuestionMarks() = runBlocking {
        val session = ChatSession(
            chatEngine = object : ChatEngine {
                override suspend fun generateReply(context: List<ChatMessage>): Result<String> {
                    return Result.success(
                        """
                            后天福州可能有雨。

                            追问建议：
                            帮我查询福州未来一周天气？福州阴雨天适合去哪些室内景点？
                        """.trimIndent(),
                    )
                }
            },
        )

        session.updateInput("后天福州天气怎么样")
        assertTrue(session.send())

        val assistant = session.state.messages.last()
        assertEquals(
            listOf("帮我查询福州未来一周天气？", "福州阴雨天适合去哪些室内景点？"),
            session.state.followUpSuggestions[assistant.id],
        )
    }

    @Test
    fun sendShowsLocalFollowUpsWhenMainReplyHasNoFollowUps() = runBlocking {
        var followUpApiCalled = false
        val session = ChatSession(
            chatEngine = object : ChatEngine {
                override suspend fun generateReply(context: List<ChatMessage>): Result<String> {
                    return Result.success("全天有雨，出门记得带伞。")
                }
            },
            followUpEngine = object : ChatEngine {
                override suspend fun generateReply(context: List<ChatMessage>): Result<String> {
                    followUpApiCalled = true
                    return Result.success("不应该调用追问接口")
                }
            },
        )

        session.updateInput("广州今天天气怎么样")
        assertTrue(session.send())

        val assistant = session.state.messages.last()
        assertEquals(
            listOf("广州今天适合穿什么衣服？", "再帮我展开讲讲重点和下一步"),
            session.state.followUpSuggestions[assistant.id],
        )
        assertTrue(session.refreshLatestFollowUpSuggestions())
        assertFalse(followUpApiCalled)
    }

    @Test
    fun localWeatherFollowUpRemovesPossessiveAndPunctuationFromLocation() = runBlocking {
        val session = ChatSession(
            chatEngine = object : ChatEngine {
                override suspend fun generateReply(context: List<ChatMessage>): Result<String> {
                    return Result.success("后天可能有雨。")
                }
            },
        )

        session.updateInput("后天的福州天气怎么样？")
        assertTrue(session.send())

        val assistant = session.state.messages.last()
        assertEquals(
            listOf("福州后天适合穿什么衣服？", "再帮我展开讲讲重点和下一步"),
            session.state.followUpSuggestions[assistant.id],
        )
    }

    @Test
    fun generateImageAddsPromptAndImageUrlReply() = runBlocking {
        val session = ChatSession(
            imageGenerationEngine = object : ImageGenerationEngine {
                override suspend fun generateImage(prompt: String): Result<String> {
                    assertEquals("一只未来感机器人", prompt)
                    return Result.success("https://example.com/image.png")
                }
            },
        )

        session.updateInput("一只未来感机器人")
        val generated = session.generateImage()

        assertTrue(generated)
        assertEquals("", session.state.inputText)
        assertEquals(2, session.state.messages.size)
        assertEquals("生成图片：一只未来感机器人", session.state.messages[0].content)
        assertTrue(session.state.messages[1].content.contains("https://example.com/image.png"))
        assertEquals(MessageStatus.SUCCESS, session.state.messages[1].status)
    }

    @Test
    fun sendWithImageGenerationModeGeneratesImage() = runBlocking {
        var chatCalled = false
        val session = ChatSession(
            chatEngine = object : ChatEngine {
                override suspend fun generateReply(context: List<ChatMessage>): Result<String> {
                    chatCalled = true
                    return Result.success("chat reply")
                }
            },
            imageGenerationEngine = object : ImageGenerationEngine {
                override suspend fun generateImage(prompt: String): Result<String> {
                    assertEquals("一只小猫", prompt)
                    return Result.success("https://example.com/cat.png")
                }
            },
        )

        session.updateInput("一只小猫")
        val sent = session.send(enableImageGeneration = true)

        assertTrue(sent)
        assertFalse(chatCalled)
        assertEquals("生成图片：一只小猫", session.state.messages[0].content)
        assertTrue(session.state.messages[1].content.contains("https://example.com/cat.png"))
    }

    @Test
    fun regenerateImageReplyUsesImageEngine() = runBlocking {
        val prompts = mutableListOf<String>()
        val session = ChatSession(
            chatEngine = object : ChatEngine {
                override suspend fun generateReply(context: List<ChatMessage>): Result<String> {
                    return Result.failure(IllegalStateException("chat should not regenerate images"))
                }
            },
            imageGenerationEngine = object : ImageGenerationEngine {
                override suspend fun generateImage(prompt: String): Result<String> {
                    prompts += prompt
                    return Result.success("https://example.com/image-${prompts.size}.png")
                }
            },
        )

        session.updateInput("一只未来感机器人")
        assertTrue(session.generateImage())
        val assistantId = session.state.messages.last().id
        assertTrue(session.regenerate(assistantId))

        assertEquals(listOf("一只未来感机器人", "一只未来感机器人"), prompts)
        assertTrue(session.state.messages.last().content.contains("image-2.png"))
        assertEquals(MessageStatus.SUCCESS, session.state.messages.last().status)
    }

    @Test
    fun imageGenerationFailureKeepsTextChatAvailable() = runBlocking {
        val session = ChatSession(
            imageGenerationEngine = object : ImageGenerationEngine {
                override suspend fun generateImage(prompt: String): Result<String> {
                    return Result.failure(IllegalStateException("image unavailable"))
                }
            },
        )

        session.updateInput("失败的图片")
        assertTrue(session.generateImage())
        assertEquals(MessageStatus.FAILED, session.state.messages.last().status)

        session.updateInput("hello")
        assertTrue(session.send())

        assertEquals(MessageStatus.SUCCESS, session.state.messages.last().status)
        assertTrue(session.state.messages.last().content.contains("Mock 回复"))
    }

    @Test
    fun streamingReplyUpdatesAssistantMessageBeforeFinalSuccess() = runBlocking {
        val streamedContents = mutableListOf<String>()
        val session = ChatSession(
            chatEngine = object : StreamingChatEngine {
                override suspend fun generateReply(context: List<ChatMessage>): Result<String> {
                    return Result.success("unused")
                }

                override suspend fun generateStreamingReply(
                    context: List<ChatMessage>,
                    onDelta: (String) -> Unit,
                ): Result<String> {
                    onDelta("你")
                    streamedContents += context.last().content
                    onDelta("好")
                    return Result.success("你好")
                }
            },
            onStateChanged = { state ->
                val assistant = state.messages.lastOrNull { it.role == ChatRole.ASSISTANT }
                if (assistant?.status == MessageStatus.SENDING && assistant.content != "正在思考...") {
                    streamedContents += assistant.content
                }
            },
        )

        session.updateInput("hello")
        assertTrue(session.send())

        assertTrue(streamedContents.contains("你"))
        assertTrue(streamedContents.contains("你好"))
        assertEquals("你好", session.state.messages.last().content)
    }

    @Test
    fun webSearchPrefixAddsSearchResultsToChatContext() = runBlocking {
        var capturedContext = emptyList<ChatMessage>()
        val session = ChatSession(
            chatEngine = object : ChatEngine {
                override suspend fun generateReply(context: List<ChatMessage>): Result<String> {
                    capturedContext = context
                    return Result.success("基于搜索结果回答")
                }
            },
            webSearchEngine = object : WebSearchEngine {
                override suspend fun search(query: String): Result<List<WebSearchResult>> {
                    assertEquals("今日 AI 新闻", query)
                    return Result.success(
                        listOf(
                            WebSearchResult(
                                title = "AI 新闻标题",
                                snippet = "AI 新闻摘要",
                                url = "https://example.com/news",
                            ),
                        ),
                    )
                }
            },
        )

        session.updateInput("联网：今日 AI 新闻")
        assertTrue(session.send())

        assertTrue(capturedContext.any { it.content.contains("AI 新闻摘要") })
        assertTrue(capturedContext.any { it.content.contains("https://example.com/news") })
        assertEquals("基于搜索结果回答", session.state.messages.last().content)
    }

    @Test
    fun webSearchButtonModeUsesInputTextAsSearchQuery() = runBlocking {
        var capturedContext = emptyList<ChatMessage>()
        val session = ChatSession(
            chatEngine = object : ChatEngine {
                override suspend fun generateReply(context: List<ChatMessage>): Result<String> {
                    capturedContext = context
                    return Result.success("联网回答")
                }
            },
            webSearchEngine = object : WebSearchEngine {
                override suspend fun search(query: String): Result<List<WebSearchResult>> {
                    assertEquals("今日天气", query)
                    return Result.success(
                        listOf(
                            WebSearchResult(
                                title = "天气结果",
                                snippet = "晴天",
                                url = "https://example.com/weather",
                            ),
                        ),
                    )
                }
            },
        )

        session.updateInput("今日天气")
        assertTrue(session.send(enableWebSearch = true))

        assertTrue(capturedContext.any { it.content.contains("晴天") })
        assertEquals("联网回答", session.state.messages.last().content)
    }

    @Test
    fun normalChatDoesNotCallWebSearch() = runBlocking {
        val session = ChatSession(
            webSearchEngine = object : WebSearchEngine {
                override suspend fun search(query: String): Result<List<WebSearchResult>> {
                    return Result.failure(IllegalStateException("should not search"))
                }
            },
        )

        session.updateInput("普通问题")
        assertTrue(session.send())

        assertEquals(MessageStatus.SUCCESS, session.state.messages.last().status)
    }

    @Test
    fun webSearchFailureDoesNotBlockLaterNormalChat() = runBlocking {
        val session = ChatSession(
            webSearchEngine = object : WebSearchEngine {
                override suspend fun search(query: String): Result<List<WebSearchResult>> {
                    return Result.failure(IllegalStateException("search unavailable"))
                }
            },
        )

        session.updateInput("联网：今天新闻")
        assertTrue(session.send())
        assertEquals(MessageStatus.FAILED, session.state.messages.last().status)

        session.updateInput("普通问题")
        assertTrue(session.send())
        assertEquals(MessageStatus.SUCCESS, session.state.messages.last().status)
    }
}

package com.example.myapplication

import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.example.myapplication.chat.ChatEngine
import com.example.myapplication.chat.ChatMessage
import com.example.myapplication.chat.ChatRole
import com.example.myapplication.chat.ChatSession
import com.example.myapplication.chat.ChatUiState
import com.example.myapplication.chat.DisabledImageGenerationEngine
import com.example.myapplication.chat.HandPreference
import com.example.myapplication.chat.HandPreferenceDetector
import com.example.myapplication.chat.HandPreferenceHeuristic
import com.example.myapplication.chat.HandPreferenceStabilizer
import com.example.myapplication.chat.HandTouchSample
import com.example.myapplication.chat.ImageGenerationEngine
import com.example.myapplication.chat.InMemoryMessageStore
import com.example.myapplication.chat.MessageStatus
import com.example.myapplication.chat.MessageStore
import com.example.myapplication.chat.PendingImage
import com.example.myapplication.chat.Reaction
import com.example.myapplication.chat.UnknownHandPreferenceDetector
import com.example.myapplication.chat.DisabledWebSearchEngine
import com.example.myapplication.chat.WebSearchEngine
import kotlinx.coroutines.launch

@Composable
fun ChatApp(
    chatEngine: ChatEngine,
    imageGenerationEngine: ImageGenerationEngine = DisabledImageGenerationEngine,
    webSearchEngine: WebSearchEngine = DisabledWebSearchEngine,
    messageStore: MessageStore = InMemoryMessageStore(),
    handPreferenceDetector: HandPreferenceDetector = UnknownHandPreferenceDetector,
    onCopyText: (String) -> Unit = {},
    onSpeakText: (String) -> Unit = {},
    onHandPreferenceSelected: (HandPreference) -> Unit = {},
    onPickImage: ((PendingImage?) -> Unit) -> Unit = {},
    onSaveImage: (String) -> Unit = {},
    onVoiceInputToggle: (Boolean, (String?) -> Unit) -> Unit = { _, callback -> callback(null) },
) {
    var uiState by remember { mutableStateOf(ChatUiState()) }
    var detectedHandPreference by remember { mutableStateOf(HandPreference.UNKNOWN) }
    var handPreferenceHeuristic by remember { mutableStateOf(HandPreferenceHeuristic()) }
    var handPreferenceStabilizer by remember { mutableStateOf(HandPreferenceStabilizer()) }
    var webSearchEnabled by remember { mutableStateOf(false) }
    var imageGenerationEnabled by remember { mutableStateOf(false) }
    var voiceInputActive by remember { mutableStateOf(false) }
    val effectiveHandPreference = detectedHandPreference
    val session = remember(chatEngine, messageStore) {
        ChatSession(
            chatEngine = chatEngine,
            followUpEngine = chatEngine,
            imageGenerationEngine = imageGenerationEngine,
            webSearchEngine = webSearchEngine,
            messageStore = messageStore,
            onStateChanged = { uiState = it },
        )
    }
    val coroutineScope = rememberCoroutineScope()

    LaunchedEffect(session) {
        session.loadHistory()
    }

    MaterialTheme {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = Color(0xFFF5F6F8),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Final)
                                event.changes.firstOrNull { it.pressed }?.let { pressed ->
                                    val touchSidePreference = pressed.position.x.toTouchSidePreference(size.width.toFloat())
                                    handPreferenceHeuristic = handPreferenceHeuristic.recordTouch(
                                        pressed.position.x,
                                        size.width.toFloat(),
                                    )
                                    val heuristicResult = handPreferenceHeuristic.detect()
                                    val modelResult = handPreferenceDetector.recordTouch(
                                        HandTouchSample(
                                            x = pressed.position.x,
                                            y = pressed.position.y,
                                            width = size.width.toFloat(),
                                            height = size.height.toFloat(),
                                        ),
                                    )
                                    val rawHandPreference = when {
                                        modelResult == HandPreference.UNKNOWN -> heuristicResult
                                        touchSidePreference != HandPreference.UNKNOWN && modelResult != touchSidePreference -> {
                                            if (heuristicResult == touchSidePreference) heuristicResult else HandPreference.UNKNOWN
                                        }
                                        else -> modelResult
                                    }
                                    val stabilization = handPreferenceStabilizer.record(
                                        result = rawHandPreference,
                                        current = detectedHandPreference,
                                    )
                                    handPreferenceStabilizer = stabilization.stabilizer
                                    if (stabilization.preference != HandPreference.UNKNOWN) {
                                        detectedHandPreference = stabilization.preference
                                    }
                                }
                            }
                        }
                    }
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 16.dp),
            ) {
                ChatHeader(
                    title = "豆包",
                    subtitle = "内容由 AI 生成",
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(top = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    ChatContent(
                        uiState = uiState,
                        onCopyText = onCopyText,
                        onSpeakText = onSpeakText,
                        onSaveImage = onSaveImage,
                        onReaction = { messageId, reaction ->
                            coroutineScope.launch {
                                session.toggleReaction(messageId, reaction)
                            }
                        },
                        onRegenerate = { messageId ->
                            coroutineScope.launch {
                                session.regenerate(messageId)
                            }
                        },
                        onFollowUp = { question ->
                            coroutineScope.launch {
                                session.updateInput(question)
                                uiState = session.state
                                val sent = session.send(
                                    enableWebSearch = webSearchEnabled,
                                    enableImageGeneration = imageGenerationEnabled,
                                )
                                if (sent) {
                                    coroutineScope.launch {
                                        session.refreshLatestFollowUpSuggestions()
                                    }
                                }
                            }
                        },
                    )
                }
                ChatInputBar(
                    uiState = uiState,
                    handPreference = effectiveHandPreference,
                    onInputChanged = {
                        session.updateInput(it)
                        uiState = session.state
                    },
                    onSend = {
                        coroutineScope.launch {
                            val sent = session.send(
                                enableWebSearch = webSearchEnabled,
                                enableImageGeneration = imageGenerationEnabled,
                            )
                            if (sent) {
                                coroutineScope.launch {
                                    session.refreshLatestFollowUpSuggestions()
                                }
                            }
                        }
                    },
                    onPickImage = {
                        onPickImage { image ->
                            session.updatePendingImage(image)
                            uiState = session.state
                        }
                    },
                    onClearImage = {
                        session.updatePendingImage(null)
                        uiState = session.state
                    },
                    voiceInputActive = voiceInputActive,
                    onVoiceInputToggle = {
                        val shouldStart = !voiceInputActive
                        voiceInputActive = shouldStart
                        onVoiceInputToggle(shouldStart) { text ->
                            voiceInputActive = false
                            val recognizedText = text?.trim().orEmpty()
                            if (recognizedText.isNotBlank()) {
                                val currentInput = session.state.inputText.trim()
                                val nextInput = if (currentInput.isBlank()) {
                                    recognizedText
                                } else {
                                    "$currentInput $recognizedText"
                                }
                                session.updateInput(nextInput)
                                uiState = session.state
                            }
                        }
                    },
                    webSearchEnabled = webSearchEnabled,
                    onWebSearchEnabledChanged = { enabled ->
                        webSearchEnabled = enabled
                        if (enabled) {
                            imageGenerationEnabled = false
                        }
                    },
                    imageGenerationEnabled = imageGenerationEnabled,
                    onImageGenerationEnabledChanged = { enabled ->
                        imageGenerationEnabled = enabled
                        if (enabled) {
                            webSearchEnabled = false
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun ChatHeader(
    title: String,
    subtitle: String,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = title,
            color = Color(0xFF1F2329),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = subtitle,
            color = Color(0xFF8F949B),
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
private fun ChatContent(
    uiState: ChatUiState,
    onCopyText: (String) -> Unit,
    onSpeakText: (String) -> Unit,
    onSaveImage: (String) -> Unit,
    onReaction: (String, Reaction) -> Unit,
    onRegenerate: (String) -> Unit,
    onFollowUp: (String) -> Unit,
) {
    if (uiState.messages.isEmpty()) {
        EmptyChatState()
        return
    }

    val listState = rememberLazyListState()
    val latestAssistantId = uiState.messages.lastOrNull {
        it.role == ChatRole.ASSISTANT
    }?.id
    LaunchedEffect(uiState.messages.size) {
        listState.animateScrollToItem(uiState.messages.lastIndex)
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(uiState.messages, key = { it.id }) { message ->
            MessageBubble(
                message = message,
                onCopyText = onCopyText,
                onSpeakText = onSpeakText,
                onSaveImage = onSaveImage,
                onReaction = onReaction,
                onRegenerate = onRegenerate,
                followUpSuggestions = if (message.id == latestAssistantId) {
                    uiState.followUpSuggestions[message.id].orEmpty()
                } else {
                    emptyList()
                },
                onFollowUp = onFollowUp,
            )
        }
        uiState.errorMessage?.let { errorMessage ->
            item {
                Text(
                    text = errorMessage,
                    color = Color(0xFFC9353B),
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun EmptyChatState() {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier.padding(horizontal = 12.dp),
    ) {
        Text(
            text = "今天想聊点什么？",
            color = Color(0xFF1F2329),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
private fun MessageBubble(
    message: ChatMessage,
    onCopyText: (String) -> Unit,
    onSpeakText: (String) -> Unit,
    onSaveImage: (String) -> Unit,
    onReaction: (String, Reaction) -> Unit,
    onRegenerate: (String) -> Unit,
    followUpSuggestions: List<String>,
    onFollowUp: (String) -> Unit,
) {
    val isUser = message.role == ChatRole.USER
    val bubbleColor = when {
        message.status == MessageStatus.FAILED -> Color(0xFFFFECEC)
        isUser -> Color(0xFF2F6BFF)
        else -> Color.White
    }
    val textColor = if (isUser) Color.White else Color(0xFF1F2329)
    val imageUrl = message.imageUrlOrNull()
    val userImageUrl = message.imageUri ?: message.imageDataUrl
    val displayContent = if (isUser) message.content else message.content.normalizeAssistantOutput()
    var imageExpanded by remember(message.id) { mutableStateOf(false) }
    val bubbleShape = RoundedCornerShape(
        topStart = 16.dp,
        topEnd = 16.dp,
        bottomStart = if (isUser) 16.dp else 4.dp,
        bottomEnd = if (isUser) 4.dp else 16.dp,
    )

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
    ) {
        Column(horizontalAlignment = if (isUser) Alignment.End else Alignment.Start) {
            Column(
                modifier = Modifier
                    .sizeIn(minWidth = 48.dp, maxWidth = 304.dp)
                    .background(bubbleColor, bubbleShape)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            ) {
                if (imageUrl != null && message.status == MessageStatus.SUCCESS) {
                    ZoomableChatImage(
                        model = imageUrl,
                        contentDescription = "生成图片",
                        expanded = imageExpanded,
                        onToggleExpanded = { imageExpanded = !imageExpanded },
                        onSaveImage = { onSaveImage(imageUrl) },
                    )
                } else {
                    if (userImageUrl != null) {
                        ZoomableChatImage(
                            model = userImageUrl,
                            contentDescription = "用户图片",
                            expanded = imageExpanded,
                            onToggleExpanded = { imageExpanded = !imageExpanded },
                            onSaveImage = { onSaveImage(userImageUrl) },
                        )
                        if (displayContent.isNotImageOnlyPrompt()) {
                            Spacer(modifier = Modifier.height(8.dp))
                        }
                    }
                    if (displayContent.isNotBlank() && displayContent.isNotImageOnlyPrompt()) {
                        Text(
                            text = displayContent,
                            color = textColor,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
                if (message.status == MessageStatus.FAILED) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "回复失败",
                        color = Color(0xFFC9353B),
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
            }
            if (!isUser && message.status != MessageStatus.SENDING) {
                MessageActions(
                    message = message,
                    displayContent = displayContent,
                    onCopyText = onCopyText,
                    onSpeakText = onSpeakText,
                    onReaction = onReaction,
                    onRegenerate = onRegenerate,
                )
                if (followUpSuggestions.isNotEmpty()) {
                    FollowUpSuggestions(
                        suggestions = followUpSuggestions,
                        onFollowUp = onFollowUp,
                    )
                }
            }
        }
    }
}

@Composable
private fun ZoomableChatImage(
    model: String,
    contentDescription: String,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    onSaveImage: () -> Unit,
) {
    AsyncImage(
        model = model,
        contentDescription = contentDescription,
        contentScale = if (expanded) ContentScale.Fit else ContentScale.Crop,
        modifier = Modifier
            .fillMaxWidth()
            .height(if (expanded) 420.dp else 220.dp)
            .pointerInput(model) {
                detectTapGestures(
                    onTap = { onToggleExpanded() },
                    onLongPress = { onSaveImage() },
                )
            },
    )
}

private fun ChatMessage.imageUrlOrNull(): String? {
    val prefix = "图片已生成："
    if (!content.startsWith(prefix)) {
        return null
    }
    return content.removePrefix(prefix)
        .trim()
        .takeIf { it.startsWith("http://") || it.startsWith("https://") }
}

private fun String.isNotImageOnlyPrompt(): Boolean {
    return this != "请描述这张图片"
}

private fun String.normalizeAssistantOutput(): String {
    return lines()
        .joinToString("\n") { line ->
            line.trim()
                .replace(Regex("^#{1,6}\\s*"), "")
                .replace(Regex("^\\*\\s+"), "• ")
                .replace(Regex("\\*\\*(.*?)\\*\\*"), "$1")
                .replace(Regex("__(.*?)__"), "$1")
        }
        .trim()
}

private fun Float.toTouchSidePreference(width: Float): HandPreference {
    if (width <= 0f) {
        return HandPreference.UNKNOWN
    }
    val position = this / width
    return when {
        position <= 0.45f -> HandPreference.LEFT
        position >= 0.55f -> HandPreference.RIGHT
        else -> HandPreference.UNKNOWN
    }
}

@Composable
private fun MessageActions(
    message: ChatMessage,
    displayContent: String,
    onCopyText: (String) -> Unit,
    onSpeakText: (String) -> Unit,
    onReaction: (String, Reaction) -> Unit,
    onRegenerate: (String) -> Unit,
) {
    val isImageReply = message.imageUrlOrNull() != null
    Row(
        modifier = Modifier
            .sizeIn(maxWidth = 304.dp)
            .padding(top = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!isImageReply) {
            ActionIconButton(icon = ChatIcon.Copy, onClick = { onCopyText(displayContent) })
            ActionIconButton(icon = ChatIcon.Speaker, onClick = { onSpeakText(displayContent) })
        }
        ActionIconButton(
            icon = ChatIcon.ThumbUp,
            selected = message.reaction == Reaction.LIKED,
            onClick = { onReaction(message.id, Reaction.LIKED) },
        )
        ActionIconButton(
            icon = ChatIcon.ThumbDown,
            selected = message.reaction == Reaction.DISLIKED,
            onClick = { onReaction(message.id, Reaction.DISLIKED) },
        )
        ActionIconButton(icon = ChatIcon.Refresh, onClick = { onRegenerate(message.id) })
    }
}

@Composable
private fun FollowUpSuggestions(
    suggestions: List<String>,
    onFollowUp: (String) -> Unit,
) {
    Column(
        modifier = Modifier
            .sizeIn(maxWidth = 304.dp)
            .padding(top = 6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        suggestions.forEach { suggestion ->
            OutlinedButton(
                onClick = { onFollowUp(suggestion) },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = Color.White,
                    contentColor = Color(0xFF1F2329),
                ),
                shape = RoundedCornerShape(10.dp),
            ) {
                Text(
                    text = suggestion,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

@Composable
private fun ChatInputBar(
    uiState: ChatUiState,
    handPreference: HandPreference,
    onInputChanged: (String) -> Unit,
    onSend: () -> Unit,
    onPickImage: () -> Unit,
    onClearImage: () -> Unit,
    voiceInputActive: Boolean,
    onVoiceInputToggle: () -> Unit,
    webSearchEnabled: Boolean,
    onWebSearchEnabledChanged: (Boolean) -> Unit,
    imageGenerationEnabled: Boolean,
    onImageGenerationEnabledChanged: (Boolean) -> Unit,
) {
    val canSend = if (imageGenerationEnabled) {
        uiState.inputText.isNotBlank() && !uiState.isSending
    } else {
        uiState.canSend
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                color = Color.White,
                shape = RoundedCornerShape(24.dp),
            )
            .padding(start = 12.dp, top = 10.dp, end = 12.dp, bottom = 10.dp),
    ) {
        uiState.pendingImage?.let { image ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                AsyncImage(
                    model = image.uri,
                    contentDescription = "待发送图片",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(72.dp)
                        .background(Color(0xFFEDEFF3), RoundedCornerShape(10.dp)),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "已选择图片",
                    color = Color(0xFF646A73),
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onClearImage) {
                    ChatIconGlyph(icon = ChatIcon.Close, color = Color(0xFF646A73))
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            ImageQuickPrompts(
                enabled = !uiState.isSending,
                onPromptSelected = onInputChanged,
            )
            Spacer(modifier = Modifier.height(8.dp))
        }
        InputActions(
            uiState = uiState,
            webSearchEnabled = webSearchEnabled,
            onWebSearchEnabledChanged = onWebSearchEnabledChanged,
            imageGenerationEnabled = imageGenerationEnabled,
            onImageGenerationEnabledChanged = onImageGenerationEnabledChanged,
        )
        Spacer(modifier = Modifier.height(10.dp))
        when (handPreference) {
            HandPreference.LEFT -> Row(verticalAlignment = Alignment.CenterVertically) {
                InputButtonGroup(
                    canSend = canSend,
                    isSending = uiState.isSending,
                    voiceInputActive = voiceInputActive,
                    onPickImage = onPickImage,
                    onVoiceInputToggle = onVoiceInputToggle,
                    onSend = onSend,
                )
                Spacer(modifier = Modifier.width(6.dp))
                ChatTextField(
                    uiState = uiState,
                    onInputChanged = onInputChanged,
                    modifier = Modifier.weight(1f),
                )
            }
            HandPreference.RIGHT,
            HandPreference.UNKNOWN -> Row(verticalAlignment = Alignment.CenterVertically) {
                ChatTextField(
                    uiState = uiState,
                    onInputChanged = onInputChanged,
                    modifier = Modifier.weight(1f),
                )
                Spacer(modifier = Modifier.width(6.dp))
                InputButtonGroup(
                    canSend = canSend,
                    isSending = uiState.isSending,
                    voiceInputActive = voiceInputActive,
                    onPickImage = onPickImage,
                    onVoiceInputToggle = onVoiceInputToggle,
                    onSend = onSend,
                )
            }
        }
    }
}

@Composable
private fun InputButtonGroup(
    canSend: Boolean,
    isSending: Boolean,
    voiceInputActive: Boolean,
    onPickImage: () -> Unit,
    onVoiceInputToggle: () -> Unit,
    onSend: () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        InputIconButton(icon = ChatIcon.Camera, enabled = !isSending, onClick = onPickImage)
        Spacer(modifier = Modifier.width(6.dp))
        InputIconButton(icon = if (voiceInputActive) ChatIcon.Stop else ChatIcon.Mic, enabled = !isSending, onClick = onVoiceInputToggle)
        Spacer(modifier = Modifier.width(6.dp))
        SendButton(enabled = canSend, onSend = onSend)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ImageQuickPrompts(
    enabled: Boolean,
    onPromptSelected: (String) -> Unit,
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        listOf("这是什么 →", "图片配文 →", "提取图中文字 →", "翻译图片 →").forEach { prompt ->
            OutlinedButton(
                onClick = { onPromptSelected(prompt.removeSuffix(" →")) },
                enabled = enabled,
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = Color.White,
                    contentColor = Color(0xFF1F2329),
                ),
                shape = RoundedCornerShape(12.dp),
            ) {
                Text(prompt)
            }
        }
    }
}

@Composable
private fun ChatTextField(
    uiState: ChatUiState,
    onInputChanged: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    OutlinedTextField(
        value = uiState.inputText,
        onValueChange = onInputChanged,
        modifier = modifier,
        placeholder = {
            Text(
                text = "发消息或按住说话...",
                maxLines = 1,
                softWrap = false,
            )
        },
        minLines = 1,
        maxLines = 5,
        shape = RoundedCornerShape(22.dp),
        colors = TextFieldDefaults.colors(
            focusedContainerColor = Color.White,
            unfocusedContainerColor = Color.White,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
        ),
    )
}

@Composable
private fun SendButton(
    enabled: Boolean,
    onSend: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Button(
        onClick = onSend,
        enabled = enabled,
        modifier = modifier.size(40.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = Color(0xFF0B72FF),
            disabledContainerColor = Color(0xFFBCC4D6),
            disabledContentColor = Color.White,
        ),
        contentPadding = PaddingValues(0.dp),
    ) {
        Text(
            text = "↑",
            color = Color.White,
            modifier = Modifier.fillMaxWidth(),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun InputActions(
    uiState: ChatUiState,
    webSearchEnabled: Boolean,
    onWebSearchEnabledChanged: (Boolean) -> Unit,
    imageGenerationEnabled: Boolean,
    onImageGenerationEnabledChanged: (Boolean) -> Unit,
) {
    val selectedContainerColor = Color(0xFFEAF3FF)
    val selectedContentColor = Color(0xFF0B72FF)
    val unselectedContentColor = Color(0xFF1F2329)
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OutlinedButton(
            onClick = { onWebSearchEnabledChanged(!webSearchEnabled) },
            enabled = !uiState.isSending,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, if (webSearchEnabled) selectedContentColor else Color(0xFFE5E7EB)),
            colors = ButtonDefaults.outlinedButtonColors(
                containerColor = if (webSearchEnabled) selectedContainerColor else Color.White,
                contentColor = if (webSearchEnabled) selectedContentColor else unselectedContentColor,
                disabledContainerColor = Color.White,
                disabledContentColor = Color(0xFF9AA4B2),
            ),
        ) {
            Text(if (webSearchEnabled) "联网中" else "联网")
        }
        OutlinedButton(
            onClick = { onImageGenerationEnabledChanged(!imageGenerationEnabled) },
            enabled = !uiState.isSending,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, if (imageGenerationEnabled) selectedContentColor else Color(0xFFE5E7EB)),
            colors = ButtonDefaults.outlinedButtonColors(
                containerColor = if (imageGenerationEnabled) selectedContainerColor else Color.White,
                contentColor = if (imageGenerationEnabled) selectedContentColor else unselectedContentColor,
                disabledContainerColor = Color.White,
                disabledContentColor = Color(0xFF9AA4B2),
            ),
        ) {
            Text(if (imageGenerationEnabled) "生图中" else "AI 生图")
        }
    }
}

@Composable
private fun InputIconButton(
    icon: ChatIcon,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    TextButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier
            .size(40.dp)
            .border(1.dp, Color(0xFFE5E7EB), RoundedCornerShape(20.dp)),
        contentPadding = PaddingValues(0.dp),
    ) {
        ChatIconGlyph(icon = icon, color = if (enabled) Color(0xFF0B72FF) else Color(0xFF9AA4B2))
    }
}

@Composable
private fun ActionIconButton(
    icon: ChatIcon,
    selected: Boolean = false,
    onClick: () -> Unit,
) {
    TextButton(
        onClick = onClick,
        colors = ButtonDefaults.textButtonColors(
            containerColor = if (selected) Color(0xFF0B72FF) else Color.Transparent,
            contentColor = if (selected) Color.White else Color(0xFF0B72FF),
        ),
    ) {
        ChatIconGlyph(icon = icon, color = if (selected) Color.White else Color(0xFF0B72FF))
    }
}

private enum class ChatIcon {
    Copy,
    Speaker,
    ThumbUp,
    ThumbDown,
    Refresh,
    Camera,
    Mic,
    Stop,
    Send,
    Close,
}

@Composable
private fun ChatIconGlyph(
    icon: ChatIcon,
    color: Color,
    modifier: Modifier = Modifier.size(24.dp),
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val strokeWidth = w * 0.095f
        val stroke = Stroke(
            width = strokeWidth,
            cap = StrokeCap.Round,
            join = StrokeJoin.Round,
        )
        fun line(startX: Float, startY: Float, endX: Float, endY: Float) {
            drawLine(
                color = color,
                start = Offset(w * startX, h * startY),
                end = Offset(w * endX, h * endY),
                strokeWidth = strokeWidth,
                cap = StrokeCap.Round,
            )
        }

        when (icon) {
            ChatIcon.Copy -> {
                drawRoundRect(
                    color = color,
                    topLeft = Offset(w * 0.18f, h * 0.28f),
                    size = Size(w * 0.42f, h * 0.52f),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(w * 0.08f, h * 0.08f),
                    style = stroke,
                )
                drawRoundRect(
                    color = color,
                    topLeft = Offset(w * 0.36f, h * 0.14f),
                    size = Size(w * 0.46f, h * 0.56f),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(w * 0.08f, h * 0.08f),
                    style = stroke,
                )
            }
            ChatIcon.Speaker -> {
                val horn = Path().apply {
                    moveTo(w * 0.16f, h * 0.46f)
                    lineTo(w * 0.32f, h * 0.46f)
                    lineTo(w * 0.52f, h * 0.28f)
                    lineTo(w * 0.52f, h * 0.72f)
                    lineTo(w * 0.32f, h * 0.56f)
                    lineTo(w * 0.16f, h * 0.56f)
                }
                drawPath(horn, color = color, style = stroke)
                drawArc(
                    color = color,
                    startAngle = -42f,
                    sweepAngle = 84f,
                    useCenter = false,
                    topLeft = Offset(w * 0.46f, h * 0.28f),
                    size = Size(w * 0.30f, h * 0.44f),
                    style = stroke,
                )
                drawArc(
                    color = color,
                    startAngle = -42f,
                    sweepAngle = 84f,
                    useCenter = false,
                    topLeft = Offset(w * 0.54f, h * 0.18f),
                    size = Size(w * 0.38f, h * 0.64f),
                    style = stroke,
                )
            }
            ChatIcon.ThumbUp, ChatIcon.ThumbDown -> {
                val flip = icon == ChatIcon.ThumbDown
                fun y(value: Float): Float = if (flip) 1f - value else value
                drawRoundRect(
                    color = color,
                    topLeft = Offset(w * 0.14f, h * if (flip) 0.28f else 0.42f),
                    size = Size(w * 0.18f, h * 0.30f),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(w * 0.04f, h * 0.04f),
                    style = stroke,
                )
                val thumb = Path().apply {
                    moveTo(w * 0.32f, h * y(0.44f))
                    lineTo(w * 0.46f, h * y(0.44f))
                    lineTo(w * 0.54f, h * y(0.16f))
                    lineTo(w * 0.66f, h * y(0.16f))
                    lineTo(w * 0.66f, h * y(0.44f))
                    lineTo(w * 0.82f, h * y(0.44f))
                    lineTo(w * 0.76f, h * y(0.76f))
                    lineTo(w * 0.42f, h * y(0.76f))
                    lineTo(w * 0.32f, h * y(0.68f))
                }
                drawPath(thumb, color = color, style = stroke)
            }
            ChatIcon.Refresh -> {
                drawArc(
                    color = color,
                    startAngle = 35f,
                    sweepAngle = 285f,
                    useCenter = false,
                    topLeft = Offset(w * 0.18f, h * 0.18f),
                    size = Size(w * 0.64f, h * 0.64f),
                    style = stroke,
                )
                line(0.72f, 0.20f, 0.86f, 0.20f)
                line(0.82f, 0.18f, 0.82f, 0.34f)
            }
            ChatIcon.Camera -> {
                drawRoundRect(
                    color = color,
                    topLeft = Offset(w * 0.12f, h * 0.28f),
                    size = Size(w * 0.76f, h * 0.52f),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(w * 0.10f, h * 0.10f),
                    style = stroke,
                )
                line(0.34f, 0.28f, 0.42f, 0.18f)
                line(0.42f, 0.18f, 0.58f, 0.18f)
                line(0.58f, 0.18f, 0.66f, 0.28f)
                drawCircle(color = color, radius = w * 0.14f, center = Offset(w * 0.50f, h * 0.54f), style = stroke)
            }
            ChatIcon.Mic -> {
                drawRoundRect(
                    color = color,
                    topLeft = Offset(w * 0.36f, h * 0.16f),
                    size = Size(w * 0.28f, h * 0.44f),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(w * 0.14f, h * 0.14f),
                    style = stroke,
                )
                drawArc(
                    color = color,
                    startAngle = 0f,
                    sweepAngle = 180f,
                    useCenter = false,
                    topLeft = Offset(w * 0.22f, h * 0.38f),
                    size = Size(w * 0.56f, h * 0.34f),
                    style = stroke,
                )
                line(0.50f, 0.72f, 0.50f, 0.86f)
                line(0.36f, 0.86f, 0.64f, 0.86f)
            }
            ChatIcon.Stop -> {
                drawRoundRect(
                    color = color,
                    topLeft = Offset(w * 0.28f, h * 0.28f),
                    size = Size(w * 0.44f, h * 0.44f),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(w * 0.06f, h * 0.06f),
                )
            }
            ChatIcon.Send -> {
                line(0.50f, 0.76f, 0.50f, 0.22f)
                line(0.50f, 0.22f, 0.28f, 0.44f)
                line(0.50f, 0.22f, 0.72f, 0.44f)
            }
            ChatIcon.Close -> {
                line(0.28f, 0.28f, 0.72f, 0.72f)
                line(0.72f, 0.28f, 0.28f, 0.72f)
            }
        }
    }
}

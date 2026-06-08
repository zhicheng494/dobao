package com.example.myapplication

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.myapplication.chat.ChatEngine
import com.example.myapplication.chat.ChatMessage
import com.example.myapplication.chat.ChatRole
import com.example.myapplication.chat.ChatSession
import com.example.myapplication.chat.ChatUiState
import com.example.myapplication.chat.InMemoryMessageStore
import com.example.myapplication.chat.MessageStatus
import com.example.myapplication.chat.MessageStore
import com.example.myapplication.chat.Reaction
import kotlinx.coroutines.launch

@Composable
fun ChatApp(
    chatEngine: ChatEngine,
    messageStore: MessageStore = InMemoryMessageStore(),
    onCopyText: (String) -> Unit = {},
) {
    var uiState by remember { mutableStateOf(ChatUiState()) }
    val session = remember(chatEngine, messageStore) {
        ChatSession(
            chatEngine = chatEngine,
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
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(horizontal = 16.dp, vertical = 16.dp),
            ) {
                ChatHeader()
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
                    )
                }
                ChatInputBar(
                    uiState = uiState,
                    onInputChanged = {
                        session.updateInput(it)
                        uiState = session.state
                    },
                    onSend = {
                        coroutineScope.launch {
                            session.send()
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun ChatHeader() {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = "AI 智能助手",
            color = Color(0xFF1F2329),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "连续追问、历史恢复和消息互动已就绪",
            color = Color(0xFF646A73),
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

@Composable
private fun ChatContent(
    uiState: ChatUiState,
    onCopyText: (String) -> Unit,
    onReaction: (String, Reaction) -> Unit,
    onRegenerate: (String) -> Unit,
) {
    if (uiState.messages.isEmpty()) {
        EmptyChatState()
        return
    }

    val listState = rememberLazyListState()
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
                onReaction = onReaction,
                onRegenerate = onRegenerate,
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
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = "输入问题后，消息会进入聊天列表；未配置 API 时使用 Mock 回复兜底。",
            color = Color(0xFF646A73),
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun MessageBubble(
    message: ChatMessage,
    onCopyText: (String) -> Unit,
    onReaction: (String, Reaction) -> Unit,
    onRegenerate: (String) -> Unit,
) {
    val isUser = message.role == ChatRole.USER
    val bubbleColor = when {
        message.status == MessageStatus.FAILED -> Color(0xFFFFECEC)
        isUser -> Color(0xFF2F6BFF)
        else -> Color.White
    }
    val textColor = if (isUser) Color.White else Color(0xFF1F2329)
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
                Text(
                    text = message.content,
                    color = textColor,
                    style = MaterialTheme.typography.bodyMedium,
                )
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
                    onCopyText = onCopyText,
                    onReaction = onReaction,
                    onRegenerate = onRegenerate,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MessageActions(
    message: ChatMessage,
    onCopyText: (String) -> Unit,
    onReaction: (String, Reaction) -> Unit,
    onRegenerate: (String) -> Unit,
) {
    FlowRow(
        modifier = Modifier
            .sizeIn(maxWidth = 304.dp)
            .padding(top = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalArrangement = Arrangement.spacedBy(0.dp),
    ) {
        TextButton(onClick = { onCopyText(message.content) }) {
            Text("复制")
        }
        TextButton(onClick = { onReaction(message.id, Reaction.LIKED) }) {
            Text(if (message.reaction == Reaction.LIKED) "已赞" else "点赞")
        }
        TextButton(onClick = { onReaction(message.id, Reaction.DISLIKED) }) {
            Text(if (message.reaction == Reaction.DISLIKED) "已踩" else "点踩")
        }
        TextButton(onClick = { onRegenerate(message.id) }) {
            Text("重新回复")
        }
    }
}

@Composable
private fun ChatInputBar(
    uiState: ChatUiState,
    onInputChanged: (String) -> Unit,
    onSend: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                color = Color.White,
                shape = RoundedCornerShape(18.dp),
            )
            .padding(start = 12.dp, top = 8.dp, end = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OutlinedTextField(
            value = uiState.inputText,
            onValueChange = onInputChanged,
            modifier = Modifier.weight(1f),
            placeholder = {
                Text("给 AI 智能助手发送消息")
            },
            minLines = 1,
            maxLines = 5,
        )
        Spacer(modifier = Modifier.width(8.dp))
        Button(
            onClick = onSend,
            enabled = uiState.canSend,
            colors = ButtonDefaults.buttonColors(
                containerColor = Color(0xFF2F6BFF),
                disabledContainerColor = Color(0xFFBCC4D6),
                disabledContentColor = Color.White,
            ),
        ) {
            Text("发送")
        }
    }
}

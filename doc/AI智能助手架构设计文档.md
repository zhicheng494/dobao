# AI 智能助手架构设计文档

## 1. 架构目标

本项目是个人使用的训练营作业，第一目标是在 DDL 前稳定完成可运行、可演示、可提交的 MVP。架构设计不追求一开始拆得很复杂，而是采用单模块 KMP 工程先交付，同时通过清晰接口边界为后续性能优化、端智能替换和跨端扩展留下空间。

默认技术路线：

- 主语言：Kotlin。
- 目标端：Android。
- 跨平台框架：KMP。
- 界面方案：CMP（Compose Multiplatform）。
- 基础 AI 能力：远端大模型 API。
- 端智能能力：默认左右手识别。

## 2. 技术栈结论

| 层级 | 技术选型 | 说明 |
| --- | --- | --- |
| 主语言 | Kotlin | KMP 和 CMP 的主语言，不推荐 Java 作为主开发语言 |
| UI | Compose Multiplatform | 用于实现聊天页、消息气泡、输入区和互动按钮 |
| 跨平台 | KMP | 共享业务逻辑、数据模型、Repository 和部分 UI |
| 状态管理 | Coroutines + StateFlow | 管理聊天状态、加载态、错误态和端智能状态 |
| 网络 | OkHttp | Android 端调用远端大模型、搜索、生图和语音识别 API |
| JSON 处理 | org.json | 当前接口请求体和响应解析集中在 Android 端，保持轻量实现 |
| 本地存储 | Android SQLite | 当前使用 Android SQLiteOpenHelper 实现本地消息库；后续可替换为 SQLDelight |
| 端智能 | TensorFlow Lite | 默认用于左右手识别端侧推理 |
| 平台能力 | Android Clipboard、TextToSpeech | 支持复制和 TTS 语音播报 |
| 测试 | kotlin.test + Turbine | 测试核心逻辑、StateFlow 状态变化和 Repository 行为 |
| 构建管理 | Gradle Version Catalog | 统一管理依赖版本，降低维护成本 |

### 2.0 当前 Demo 落地差异

上表是规划版架构选型。当前 Android Demo 为降低短周期交付风险，实际采用以下轻量实现：

| 能力 | 当前实现 | 后续替换方向 |
| --- | --- | --- |
| 状态管理 | `ChatSession` + Compose `mutableStateOf` | 复杂会话后可升级为 ViewModel + StateFlow |
| 网络请求 | Android 端 OkHttp | 跨平台复用增强后可再评估 KMP HTTP 客户端 |
| 本地存储 | `MessageStore` 抽象 + Android SQLiteOpenHelper | 消息量继续增加后可替换为 SQLDelight 或分页 DAO |
| 聊天模型 | OpenAI 兼容 Chat Completions；支持普通和 SSE 流式回复 | 可增加厂商专用参数或端侧模型实现 |
| 联网搜索 | `WebSearchEngine` 抽象；支持通用 GET 搜索和火山联网搜索 POST | 可扩展更多搜索供应商适配器 |
| 生图 | `ImageGenerationEngine` 抽象；兼容 OpenAI 风格图片生成接口；当前已支持气泡内图片直显、点击放大和长按保存 | 后续可扩展更多图片供应商 |
| 端智能 | OHR `mymodel.tflite` + TFLite Interpreter + 启发式兜底 | 后续可采集真实 App 数据重新训练 |

### 2.1 不推荐 Java 的原因

- KMP 的 `commonMain` 共享代码需要使用 Kotlin。
- CMP 的 UI 写法是 Kotlin DSL，使用 Kotlin 最自然。
- Coroutines、StateFlow、OkHttp、SQLDelight 等生态均以 Kotlin 为优先支持对象。
- 普通客户端业务中 Kotlin 与 Java 的 JVM 性能差异不是主要瓶颈。

如果后续存在极端性能敏感场景，应优先通过数据库索引、列表分页、上下文裁剪、模型推理优化或 C++/JNI 能力解决，而不是切换到 Java。

## 3. 项目目录架构

MVP 阶段建议采用单模块 KMP 结构，避免过早拆分模块导致配置复杂度上升。目录设计如下：

```text
doubao-ai-assistant/
├── settings.gradle.kts
├── build.gradle.kts
├── gradle/
│   └── libs.versions.toml
├── composeApp/
│   ├── build.gradle.kts
│   └── src/
│       ├── commonMain/
│       │   ├── kotlin/com/example/doubao/
│       │   │   ├── app/
│       │   │   ├── core/
│       │   │   ├── feature/chat/
│       │   │   ├── data/
│       │   │   └── platform/
│       │   └── sqldelight/
│       ├── androidMain/
│       │   └── kotlin/com/example/doubao/
│       └── commonTest/
│           └── kotlin/com/example/doubao/
└── README.md
```

### 3.1 目录职责

| 目录 | 职责 |
| --- | --- |
| `app` | App 入口、主题、页面导航、依赖组装 |
| `core` | 通用模型、错误类型、结果封装、时间和 ID 工具 |
| `feature/chat` | 聊天 UI、聊天状态、ViewModel、用户事件、聊天用例 |
| `data` | Repository 实现、远端 API、本地数据库访问、数据映射 |
| `platform` | 跨平台接口定义，例如剪贴板、TTS、端智能检测 |
| `androidMain` | Android 入口、平台接口实现、TFLite、数据库 driver |
| `commonTest` | 核心业务逻辑和状态流测试 |

### 3.2 后续模块拆分预留

当 MVP 稳定后，如果项目复杂度增加，可以再拆分为：

- `:core`：通用模型、错误处理、工具能力。
- `:feature-chat`：聊天页面和聊天业务。
- `:data`：远端和本地数据实现。
- `:platform-android`：Android 平台能力。
- `:model-inference`：端智能模型推理。

当前阶段不建议提前拆分多模块，单人作业会明显增加 Gradle 配置和调试成本。

## 4. 核心模块拆分

### 4.1 表现层

表现层负责用户界面和 UI 状态展示，主要位于 `feature/chat`：

- `ChatScreen`：聊天主页面。
- `MessageList`：聊天消息列表。
- `MessageBubble`：用户消息和 AI 消息气泡。
- `ChatInputBar`：底部输入区。
- `MessageActionBar`：复制、点赞、点踩、重新回复等操作。
- `ChatViewModel`：接收用户事件，维护 `ChatUiState`。

表现层只关心 UI 状态和用户事件，不直接访问网络、数据库或 Android 平台 API。
AI 消息在表现层展示前会进行轻量规范化，将行首标题井号、加粗星号/下划线和行首星号列表转换为更适合移动端阅读的文本；该规范化只用于展示、复制和播报，不写回原始消息内容。

### 4.2 领域层

领域层负责业务规则，主要包括：

- 发送用户消息。
- 生成 AI 回复。
- 连续追问上下文裁剪。
- 重新回复。
- 更新点赞、点踩状态。
- 根据左右手识别结果调整输入区布局。

MVP 可以把用例类放在 `feature/chat/domain` 下，不需要单独建复杂领域模块。

### 4.3 数据层

数据层负责协调远端 API 和本地数据库：

- `ChatRepositoryImpl`：聊天数据总入口。
- `RemoteChatEngine`：远端大模型 API 实现。
- `AndroidMessageStore`：Android 端 SQLite 消息持久化实现。
- DTO 与业务模型之间的转换。

数据层要保证远端失败时不会丢失本地用户消息。

### 4.4 平台层

平台层负责 Android 相关能力，并通过接口隔离：

- 剪贴板复制。
- TTS 语音播报。
- 录音文件采集与语音识别。
- Android SQLiteOpenHelper。
- TFLite 模型加载与推理。
- 本地配置读取。

平台层实现放在 `androidMain`，接口定义放在 `commonMain/platform`。

### 4.5 AI 引擎层

AI 引擎层通过 `ChatEngine` 抽象具体模型来源：

- MVP：`RemoteChatEngine` 调用远端大模型 API。
- 后续：可以增加 `LocalChatEngine` 接入端侧大模型。
- 后续：可以增加 `StreamingChatEngine` 支持流式回复。
- 当前实现：`OpenAiCompatibleChatEngine` 读取 `local.properties` 注入的 `ai.api.url`、`ai.api.key`、`ai.api.model`、`ai.api.streaming`，缺配置时回退到 `MockChatEngine`。

### 4.5.1 搜索增强层

联网能力不直接绑定到聊天模型参数，而是通过 `WebSearchEngine` 独立抽象：

- `联网关`：用户输入直接进入 `ChatEngine`。
- `联网开`：用户输入先进入 `WebSearchEngine`，搜索结果被整理为一条临时上下文消息，再进入 `ChatEngine`。
- `生图开`：同一个发送按钮进入 `ChatSession.send(enableImageGeneration = true)`，由会话层转入 `ImageGenerationEngine`；当前与 `联网开` 互斥。
- 通用搜索：`web.search.api.url` 支持 `{query}` 占位符，或自动追加 `q=关键词`。
- 火山联网搜索：当 URL 为 `https://open.feedcoopapi.com/search_api/web_search` 时，Android 端使用 POST JSON 调用，携带 `Query`、`SearchType=web`、`Count=5`，并用 `Authorization: Bearer <web.search.api.key>` 鉴权。
- 搜索失败只影响当前联网请求，不破坏普通文本聊天路径。

### 4.6 端智能层

端智能层通过 `HandPreferenceDetector` 抽象左右手识别能力：

- MVP：返回左手、右手、未知三种状态。
- Android 实现：优先使用 TFLite。
- 兜底策略：模型加载失败时返回 `UNKNOWN`；初始 `UNKNOWN` 使用右手默认布局，运行中再次识别到 `UNKNOWN` 不覆盖当前已识别的左手或右手状态。
- 当前实现采集整页触摸/滑动轨迹，输入包括触点坐标、页面宽高、density 和时间间隔；OHR 模型样本不足、模型输出不确定或加载失败时回退到左右边缘触摸启发式。
- 自动模式增加 `HandPreferenceStabilizer`，要求连续 3 次同方向结果一致后才切换，避免滑动聊天记录造成左右手模式瞬时抖动。
- 自动识别会用触摸所在侧约束模型结果：右侧触摸不会直接接受模型返回的 `LEFT`，左侧触摸不会直接接受模型返回的 `RIGHT`，降低按钮在左右布局之间横跳的概率。
- 当前 UI 不再提供手动左手/右手按钮，左右手布局仅由自动识别驱动。

## 5. 核心接口设计

```kotlin
interface ChatEngine {
    suspend fun generateReply(context: List<ChatMessage>): ChatResult
}

interface ChatRepository {
    suspend fun loadHistory(conversationId: String): List<ChatMessage>
    suspend fun sendMessage(text: String): ChatSendResult
    suspend fun retryAssistantMessage(messageId: String): ChatSendResult
    suspend fun updateReaction(messageId: String, reaction: Reaction)
}

interface MessageStore {
    suspend fun getMessages(
        conversationId: String,
        limit: Int,
        beforeTime: Long?
    ): List<ChatMessage>

    suspend fun upsertMessage(message: ChatMessage)
    suspend fun updateMessageStatus(messageId: String, status: MessageStatus)
    suspend fun updateReaction(messageId: String, reaction: Reaction)
}

interface HandPreferenceDetector {
    suspend fun detect(): HandPreference
}

interface WebSearchEngine {
    suspend fun search(query: String): Result<List<WebSearchResult>>
}

interface ImageGenerationEngine {
    suspend fun generateImage(prompt: String): Result<String>
}

interface ClipboardController {
    fun copy(text: String)
}

interface SpeechPlayer {
    fun speak(text: String)
    fun stop()
}

interface SpeechAsrEngine {
    suspend fun recognize(file: File): Result<String>
}
```

## 6. 数据模型设计

### 6.1 消息模型

```kotlin
data class ChatMessage(
    val id: String,
    val conversationId: String,
    val role: MessageRole,
    val content: MessageContent,
    val status: MessageStatus,
    val reaction: Reaction,
    val createdAt: Long,
    val updatedAt: Long
)

enum class MessageRole {
    USER,
    ASSISTANT
}

sealed interface MessageContent {
    data class Text(val text: String) : MessageContent
    data class Image(val url: String, val prompt: String?) : MessageContent
}

enum class MessageStatus {
    SENDING,
    SUCCESS,
    FAILED
}

enum class Reaction {
    NONE,
    LIKED,
    DISLIKED
}
```

### 6.2 会话模型

MVP 阶段只使用默认单会话，但保留会话模型，方便后续扩展多会话列表。

```kotlin
data class Conversation(
    val id: String,
    val title: String,
    val createdAt: Long,
    val updatedAt: Long
)
```

### 6.3 端智能模型

```kotlin
enum class HandPreference {
    LEFT,
    RIGHT,
    UNKNOWN
}
```

### 6.4 UI 状态模型

```kotlin
data class ChatUiState(
    val messages: List<ChatMessage>,
    val inputText: String,
    val isGenerating: Boolean,
    val handPreference: HandPreference,
    val errorMessage: String?
)
```

### 6.5 结果模型

```kotlin
data class ChatResult(
    val message: ChatMessage
)

data class ChatSendResult(
    val userMessage: ChatMessage,
    val assistantMessage: ChatMessage?
)
```

## 7. 数据库设计

### 7.1 conversation 表

用于预留多会话能力。MVP 可以只写入一条默认会话。

```sql
CREATE TABLE conversation (
    id TEXT NOT NULL PRIMARY KEY,
    title TEXT NOT NULL,
    created_at INTEGER NOT NULL,
    updated_at INTEGER NOT NULL
);
```

### 7.2 message 表

用于保存聊天消息、状态和互动信息。

```sql
CREATE TABLE message (
    id TEXT NOT NULL PRIMARY KEY,
    conversation_id TEXT NOT NULL,
    role TEXT NOT NULL,
    content_type TEXT NOT NULL,
    text_content TEXT,
    image_url TEXT,
    image_prompt TEXT,
    status TEXT NOT NULL,
    reaction TEXT NOT NULL,
    created_at INTEGER NOT NULL,
    updated_at INTEGER NOT NULL
);

CREATE INDEX message_conversation_time_index
ON message(conversation_id, created_at);
```

### 7.3 存储策略

- MVP 启动时加载默认会话最近消息。
- 消息发送后先保存用户消息，再请求 AI 回复。
- AI 回复成功后保存 AI 消息。
- AI 回复失败时保留用户消息，并保存失败状态或展示失败占位。
- 点赞、点踩只更新当前消息的 `reaction` 字段。
- 当前 Android 实现使用 `chat_messages.db` 中的 `messages` 表保存单会话消息，字段包含 `id`、`role`、`content`、`status`、`reaction`、`created_at`。
- `id` 作为主键，保存消息时使用 replace/upsert 语义；重新回复会复用原 AI 消息 id 原位更新。
- 首次升级 SQLite 时，如果数据库为空且旧版 `SharedPreferences` JSON 存在，会迁移旧消息到 SQLite 并标记迁移完成。

## 8. 关键流程

### 8.1 发送消息流程

1. 用户输入文本。
2. `ChatViewModel` 校验文本非空。
3. 创建用户消息并立即更新 UI。
4. `ChatRepository` 保存用户消息到本地。
5. `ChatRepository` 获取最近 N 条上下文。
6. `ChatEngine` 请求远端大模型。
7. 回复成功时保存 AI 消息并更新 UI。
8. 回复失败时更新错误状态，并提供重试入口。

### 8.2 历史恢复流程

1. App 启动进入聊天页。
2. `ChatViewModel` 请求加载默认会话历史。
3. `MessageStore` 从本地数据库读取消息。
4. 消息按时间排序展示。
5. 如无历史消息，展示空状态。

### 8.3 点赞点踩流程

1. 用户点击 AI 消息的点赞或点踩按钮。
2. `ChatViewModel` 更新当前消息互动状态。
3. 点赞和点踩互斥。
4. `ChatRepository` 持久化最新 `reaction`。

### 8.4 左右手识别流程

1. App 启动时读取手动覆盖状态。
2. 自动模式下，整页触摸/滑动轨迹被记录为 `HandTouchSample`。
3. Android 端优先通过 TFLite OHR 模型推理，失败或不确定时使用触摸位置启发式结果。
4. 模型结果会先经过触摸侧约束，避免右侧触摸误判为左手或左侧触摸误判为右手时直接切换布局。
5. 原始结果进入 `HandPreferenceStabilizer`，连续 3 次同向后才更新自动识别结果。
6. 输入区根据最终结果调整图片、语音、发送按钮组合位置；左手在左，右手在右。
7. 初始 `UNKNOWN` 按右手默认布局展示；运行中 `UNKNOWN` 不更新当前状态，避免覆盖已经稳定识别出的左手或右手布局。

### 8.5 联网搜索流程

1. 用户点击输入区“联网关 / 联网开”切换本次发送是否启用联网。
2. 联网开关和生图开关当前互斥，打开联网会关闭生图，打开生图会关闭联网。
3. 联网关闭且生图关闭时，`ChatSession.send()` 直接使用最近上下文请求 `ChatEngine`。
4. 联网开启时，`ChatSession.send(enableWebSearch = true)` 先调用 `WebSearchEngine.search(query)`。
5. 生图开启时，`ChatSession.send(enableImageGeneration = true)` 直接调用 `ImageGenerationEngine`，不进入联网搜索。
6. 搜索成功后，将前 5 条搜索结果整理为临时 USER 上下文，提示模型基于来源回答。
7. 搜索失败时，将当前 AI 消息置为失败态，并保留普通聊天可用。
8. 文本模型仍使用 OpenAI 兼容 `ChatEngine`，不依赖某个厂商专用联网参数。

### 8.6 重新回复流程

1. 用户点击 AI 消息操作区“重新回复”。
2. `ChatSession.regenerate(messageId)` 校验目标消息必须是 AI 消息且当前没有发送中消息。
3. 原 AI 消息原位切换为 `SENDING`，清空互动态。
4. 普通文本回复使用该消息之前的最近上下文重新请求 `ChatEngine`。
5. 生图回复从上一条用户消息的 `生成图片：...` 中提取原提示词，重新调用 `ImageGenerationEngine` 生成图片。
6. 成功后原位替换为新回复；失败后原位展示失败态。
7. UI 不再在重新回复完成后额外调用 `refreshLatestFollowUpSuggestions()`，避免原位替换消息再次补本地兜底追问。
8. 整页触摸轨迹监听使用 `PointerEventPass.Final`，避免抢先处理按钮触摸而干扰点击事件。

### 8.7 追问建议生成流程

1. Android 端主回复请求追加格式指令，要求模型正常回答后在正文末尾输出 `追问建议：` 和 2 行中文追问；追问必须是用户接下来可以直接发给助手的问题，禁止“你需要”“需要帮你”等助手问用户的口吻。
2. 普通文本 AI 回复成功后，`ChatSession.send()` 或 `regenerate()` 从主回复文本中拆分正文与追问块；追问解析优先按问号位置拆分，并保留对模型未换行、口吻反向和地点粘连等异常输出的本地清洗兜底。
3. AI 消息只保存和展示回答正文，追问块写入 `ChatUiState.followUpSuggestions`，UI 读取后展示可点击追问按钮。
4. `refreshLatestFollowUpSuggestions()` 不再请求模型；如果当前回复已经有追问则直接返回。
5. 如果主回复未带追问、追问格式不合适或解析为空，才根据用户输入生成本地兜底追问。
6. 生图回复不生成追问建议。

### 8.8 AI 回复展示规范化流程

1. `ChatSession` 继续保存模型返回的正文，避免影响历史记录、上下文续聊和重新回复。
2. `MessageBubble` 渲染 AI 文本前调用展示层规范化逻辑，去掉行首 `###` 标题标记，移除 `**加粗**`、`__加粗__` 包裹，并将行首 `*` 列表转为圆点。
3. 复制和 TTS 播报使用同一份规范化后的展示文本，保证用户看到、复制到和听到的内容一致。
4. 图片生成消息仍优先按图片 URL 识别和渲染，不把图片链接当普通文本规范化。

### 8.9 语音输入流程

1. 用户点击输入区“语音”按钮。
2. Android 端检查并申请 `RECORD_AUDIO` 权限。
3. 权限通过后，`VoiceRecorder` 使用 `MediaRecorder` 录制 m4a 文件，按钮切换为“停止”。
4. 用户点击“停止”后结束录音，`SpeechAsrEngine.recognize(file)` 提交录音文件到火山引擎录音文件识别大模型接口。
5. Android 端按 `submit/query` 形态提交任务并轮询结果；识别成功后把文本追加到输入框。
6. 语音识别不会自动发送消息，用户仍需检查输入内容并点击发送。
7. 权限拒绝、未配置 `speech.asr.*`、网络失败或识别失败时，仅 Toast 提示，不影响其他聊天能力。

## 9. 性能优化预留

### 9.1 聊天列表

- 使用 `LazyColumn` 展示消息列表。
- 消息项使用稳定 id，减少 Compose 不必要重组。
- 长消息气泡限制最大宽度，避免测量和布局异常。
- 后续历史消息多时改为分页加载。

### 9.2 数据库

- `message` 表按 `conversation_id` 和 `created_at` 建索引。
- MVP 可加载全部消息，后续切换为按页加载。
- 更新互动状态时只更新单条消息，避免全表刷新。

### 9.3 大模型请求

- 每次请求只携带最近 N 条上下文。
- 后续可增加摘要消息，压缩长会话上下文。
- `ChatEngine` 保持抽象，后续可替换为流式引擎。
- 网络请求设置超时，避免 UI 长时间等待。
- Android 端网络请求统一使用 OkHttp，不再直接使用 `HttpURLConnection`。
- 联网搜索请求和聊天模型请求都在 IO 调度器中执行，不在主线程发起网络请求。
- 联网搜索结果只取有限条数拼入上下文，避免 prompt 过长。

### 9.4 端智能

- TFLite 模型独立封装，不直接耦合 UI。
- 模型加载失败时返回 `UNKNOWN`，不阻塞聊天主流程。
- 后续可替换模型、推理框架或增加缓存策略。

## 10. 代码规范建议

### 10.1 Kotlin 命名规范

- 类名、接口名、枚举名使用 `PascalCase`。
- 函数、变量、属性使用 `camelCase`。
- 常量使用 `UPPER_SNAKE_CASE`。
- Compose 函数使用名词化命名，例如 `ChatScreen`、`MessageBubble`、`ChatInputBar`。
- 接口实现类以能力命名，例如 `RemoteChatEngine`、`AndroidMessageStore`。

### 10.2 分层规范

- UI 层只处理展示和事件分发，不直接访问网络或数据库。
- ViewModel 负责组合状态和调用 Repository。
- Repository 负责协调远端和本地数据。
- 平台能力必须通过接口隔离，避免 Android API 泄漏到 `commonMain`。
- DTO、DB Entity 和业务模型分开，避免接口变更影响 UI。

### 10.3 Compose 规范

- 复杂页面拆成小组件。
- 组件参数保持稳定，避免无意义重组。
- 列表项使用稳定 key。
- 不在 Composable 中直接发起网络请求。
- 页面状态统一从 `ChatUiState` 渲染。

### 10.4 错误处理规范

- 底层异常统一映射为业务错误。
- UI 层只展示可理解的错误文案。
- 网络失败、空回复、鉴权失败要有明确兜底。
- 端智能失败不能影响聊天主流程。

### 10.5 安全与配置规范

- API key 不提交仓库。
- 本地密钥使用 local properties、环境变量或构建配置注入。
- `ai.api.key` 用于聊天模型，`web.search.api.key` 用于联网搜索，两者按供应商控制台实际 key 分开配置。
- 不在日志中打印完整请求头、token 或用户敏感输入。
- 演示录屏前检查测试账号和密钥是否暴露。

### 10.6 依赖规范

- 依赖版本统一放在 `gradle/libs.versions.toml`。
- OkHttp 作为 Android 端 HTTP 客户端依赖，由 `app` 模块直接声明。
- 不引入复杂 DI 框架，MVP 使用手动依赖组装。
- 只有实际实现图片展示时再引入 Coil。
- 只有实际实现端智能模型时再引入 TFLite。

## 11. 测试建议

### 11.1 ViewModel 测试

- 空文本不可发送。
- 发送文本后用户消息立即进入状态。
- AI 回复成功后追加 AI 消息。
- AI 回复失败后展示错误状态。
- 重新回复可以替换或追加新的 AI 回复。
- 点赞和点踩互斥。

### 11.2 Repository 测试

- 发送消息时先保存用户消息。
- 远端回复成功后保存 AI 消息。
- 远端失败时用户消息不丢失。
- 历史消息可以按时间顺序加载。

### 11.3 MessageStore 测试

- 插入消息。
- 更新消息状态。
- 更新互动状态。
- 根据会话和时间分页查询。

### 11.4 ChatEngine 测试

- 正常返回文本。
- 空回复转换为业务错误。
- 网络错误转换为业务错误。
- 上下文裁剪符合预期。

### 11.5 HandPreferenceDetector 测试

- 左手结果返回 `LEFT`。
- 右手结果返回 `RIGHT`。
- 无法判断时返回 `UNKNOWN`。
- 模型加载失败时不抛出阻塞性异常。

## 12. 实施建议

- 第一阶段优先完成 KMP/CMP 工程和聊天 UI。
- 第二阶段接入远端模型和本地数据库。
- 第三阶段完成消息互动和 UI 打磨。
- 第四阶段再接入左右手识别和 TTS 等加分项。
- DDL 前一天停止新增功能，只修阻塞问题并完成文档录屏。

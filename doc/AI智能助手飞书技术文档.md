# AI 智能助手飞书技术文档

## 文档说明

本文档基于以下四份本地 Markdown 文档整理：

- `26年客户端训练营-AI智能助手.md`
- `AI智能助手产品需求文档.md`
- `AI智能助手项目排期规划.md`
- `AI智能助手架构设计文档.md`

项目定位为个人训练营作业，目标是在 DDL 前完成一个可运行、可演示、可提交的 AI 智能助手客户端。技术路线固定为 **Kotlin + Android + KMP + CMP（Compose Multiplatform）**，优先保证基础聊天闭环完整，同时为历史分页、流式回复、端智能模型替换等性能优化方向预留空间。

---

# Part 1：分析实现方式

## 1.1 需求理解

本项目需要仿照豆包 App 主会话聊天界面，实现一个简易 AI 智能助手，核心能力包括：

- 文本输入与消息发送。
- AI 文本回复。
- 连续追问。
- 历史消息本地保存，kill app 后仍可恢复。
- 消息互动，包括复制、点赞、点踩。
- 端智能能力二选一，默认推荐实现左右手识别。
- 提交 GitHub 项目、展示录屏和技术文档。

验收重点包括功能完整度、UI 和交互还原度、技术方案合理性和代码质量。

## 1.2 技术选型

| 层级 | 技术选型 | 选择原因 |
| --- | --- | --- |
| 主语言 | Kotlin | KMP 和 CMP 的主语言，生态适配最好 |
| 目标端 | Android | 单人作业调试、运行和录屏成本最低 |
| 跨平台框架 | KMP | 满足作业要求，共享模型、状态、Repository 和部分 UI |
| UI 框架 | CMP | 使用 Compose 声明式 UI 实现聊天页面 |
| 状态管理 | Coroutines + StateFlow | 适合聊天流、加载态、错误态和端智能状态 |
| 网络请求 | Ktor Client | KMP 友好，适合远端大模型 API 接入 |
| JSON 序列化 | kotlinx.serialization | Kotlin 原生生态，和 Ktor 适配好 |
| 本地存储 | SQLDelight | 类型安全 SQL，便于 KMP 复用和后续分页优化 |
| 端智能 | TensorFlow Lite | Android 端模型部署成熟，适合左右手识别 |
| 平台能力 | Android Clipboard、TextToSpeech | 支持复制和 TTS 语音播报 |
| 测试 | kotlin.test + Turbine | 测试核心业务逻辑和 StateFlow 状态变化 |
| 构建管理 | Gradle Version Catalog | 统一依赖版本，降低维护成本 |

不推荐 Java 作为主语言。KMP 的 `commonMain`、CMP 的 UI DSL、Coroutines、StateFlow、Ktor、SQLDelight 等都以 Kotlin 为优先支持对象。性能敏感问题应通过分页、索引、上下文裁剪、推理优化等方式解决，而不是切换到 Java。

## 1.3 总体实现思路

项目采用“单模块 KMP 先交付，接口边界预留扩展”的策略：

- `commonMain` 放 Compose UI、业务状态、核心模型、Repository 接口、ChatEngine 接口和 MessageStore 接口。
- `androidMain` 放 Android 入口、数据库 driver、剪贴板、TTS、TFLite 和本地配置读取。
- MVP 只实现默认单会话，数据库表结构预留多会话能力。
- AI 回复先采用远端大模型 API，`ChatEngine` 接口预留后续本地模型和流式回复能力。
- 端智能默认实现左右手识别，识别结果影响发送按钮位置；模型失败时返回 `UNKNOWN`，不影响聊天主流程。

## 1.4 MVP 功能实现

### 聊天页面

使用 CMP 实现聊天主界面：

- `LazyColumn` 展示消息列表。
- 用户消息与 AI 消息使用不同气泡样式。
- 底部固定输入区，支持文本输入和发送。
- 消息支持发送中、成功、失败状态。
- 长文本自动换行，消息气泡限制最大宽度。

### 文本对话

通过 `RemoteChatEngine` 调用远端大模型 API：

- 用户点击发送后，用户消息立即上屏并保存到本地。
- Repository 获取最近 N 条上下文，调用远端模型生成回复。
- 成功后保存 AI 回复并更新 UI。
- 失败时保留用户消息，展示错误状态和重试入口。

### 历史记录

使用 SQLDelight 保存聊天数据：

- MVP 阶段只维护一个默认会话。
- `message` 表保存消息内容、角色、状态、互动状态和时间。
- 启动聊天页时加载默认会话历史。
- 后续可基于 `conversation_id + created_at` 索引实现分页加载。

### 消息互动

基础互动包括：

- 复制：通过 Android Clipboard 实现。
- 点赞、点踩：更新消息 `reaction` 字段，二者互斥并持久化。
- 重新回复：作为 P1 加分项，可重新请求最后一条 AI 回复。

## 1.5 端智能实现方式

端智能二选一中，默认推荐左右手识别：

- 通过 `HandPreferenceDetector` 抽象端智能能力。
- Android 端使用 TensorFlow Lite 或最小可演示识别逻辑实现。
- 识别结果包括 `LEFT`、`RIGHT`、`UNKNOWN`。
- 左手结果将发送按钮放在输入区左侧。
- 右手结果将发送按钮放在输入区右侧。
- 未知或失败时保持默认右侧布局。

相比端侧大模型，左右手识别模型更小、部署路径更短、UI 联动更直观，更适合短周期个人作业。

## 1.6 性能优化空间

本项目在 MVP 交付的同时保留以下优化空间：

- 聊天列表使用 `LazyColumn` 和稳定 key，减少无意义重组。
- 消息数据库按 `conversation_id` 和 `created_at` 建索引。
- 历史记录 MVP 可全量加载，后续支持分页。
- 每次请求远端模型只携带最近 N 条消息，避免 token 膨胀。
- `ChatEngine` 预留流式回复扩展。
- `HandPreferenceDetector` 独立封装，后续可替换模型或推理框架。
- TFLite 模型失败不阻塞主流程，避免端智能影响基础聊天体验。

## 1.7 AI 辅助说明

本项目允许使用 AI 辅助。计划中 AI 辅助主要用于：

- 需求分析和功能优先级拆解。
- PRD、排期和技术文档初稿整理。
- 架构设计建议与风险分析。
- 部分样板代码、测试用例和流程图生成。

最终代码实现、调试、运行验证、录屏和提交材料由开发者确认完成。

---

# Part 2：UML结构

## 2.1 分层架构

```mermaid
flowchart TB
    UI["表现层<br/>CMP UI / ChatScreen / ChatViewModel"]
    DOMAIN["领域层<br/>UseCase / Chat State / Business Rules"]
    DATA["数据层<br/>ChatRepository / RemoteChatEngine / MessageStore"]
    PLATFORM["平台层<br/>Clipboard / TTS / TFLite / DB Driver"]
    REMOTE["远端大模型 API"]
    DB["本地数据库<br/>SQLDelight"]

    UI --> DOMAIN
    DOMAIN --> DATA
    DATA --> REMOTE
    DATA --> DB
    DATA --> PLATFORM
    PLATFORM --> DB
```

## 2.2 KMP Source Set 结构

```mermaid
flowchart LR
    COMMON["commonMain<br/>UI / State / Model / Repository Interface"]
    ANDROID["androidMain<br/>MainActivity / Clipboard / TTS / TFLite / Driver"]
    TEST["commonTest<br/>ViewModel / Repository / Store Tests"]

    COMMON --> ANDROID
    COMMON --> TEST
```

## 2.3 核心类图

```mermaid
classDiagram
    class ChatViewModel {
        -ChatRepository repository
        -ClipboardController clipboard
        -SpeechPlayer speechPlayer
        -HandPreferenceDetector detector
        +StateFlow~ChatUiState~ uiState
        +loadHistory()
        +sendMessage(text)
        +retryMessage(messageId)
        +updateReaction(messageId, reaction)
        +copyMessage(text)
        +detectHandPreference()
    }

    class ChatRepository {
        <<interface>>
        +loadHistory(conversationId) List~ChatMessage~
        +sendMessage(text) ChatSendResult
        +retryAssistantMessage(messageId) ChatSendResult
        +updateReaction(messageId, reaction)
    }

    class ChatRepositoryImpl {
        -ChatEngine chatEngine
        -MessageStore messageStore
        +loadHistory(conversationId) List~ChatMessage~
        +sendMessage(text) ChatSendResult
        +retryAssistantMessage(messageId) ChatSendResult
        +updateReaction(messageId, reaction)
    }

    class ChatEngine {
        <<interface>>
        +generateReply(context) ChatResult
    }

    class RemoteChatEngine {
        -HttpClient client
        +generateReply(context) ChatResult
    }

    class MessageStore {
        <<interface>>
        +getMessages(conversationId, limit, beforeTime) List~ChatMessage~
        +upsertMessage(message)
        +updateMessageStatus(messageId, status)
        +updateReaction(messageId, reaction)
    }

    class SqlDelightMessageStore {
        +getMessages(conversationId, limit, beforeTime) List~ChatMessage~
        +upsertMessage(message)
        +updateMessageStatus(messageId, status)
        +updateReaction(messageId, reaction)
    }

    class HandPreferenceDetector {
        <<interface>>
        +detect() HandPreference
    }

    class TFLiteHandPreferenceDetector {
        +detect() HandPreference
    }

    ChatViewModel --> ChatRepository
    ChatRepository <|.. ChatRepositoryImpl
    ChatRepositoryImpl --> ChatEngine
    ChatRepositoryImpl --> MessageStore
    ChatEngine <|.. RemoteChatEngine
    MessageStore <|.. SqlDelightMessageStore
    ChatViewModel --> HandPreferenceDetector
    HandPreferenceDetector <|.. TFLiteHandPreferenceDetector
```

## 2.4 数据模型关系

```mermaid
classDiagram
    class Conversation {
        +String id
        +String title
        +Long createdAt
        +Long updatedAt
    }

    class ChatMessage {
        +String id
        +String conversationId
        +MessageRole role
        +MessageContent content
        +MessageStatus status
        +Reaction reaction
        +Long createdAt
        +Long updatedAt
    }

    class MessageContent {
        <<sealed interface>>
    }

    class TextContent {
        +String text
    }

    class ImageContent {
        +String url
        +String? prompt
    }

    class MessageRole {
        <<enum>>
        USER
        ASSISTANT
    }

    class MessageStatus {
        <<enum>>
        SENDING
        SUCCESS
        FAILED
    }

    class Reaction {
        <<enum>>
        NONE
        LIKED
        DISLIKED
    }

    Conversation "1" --> "*" ChatMessage
    ChatMessage --> MessageContent
    MessageContent <|.. TextContent
    MessageContent <|.. ImageContent
    ChatMessage --> MessageRole
    ChatMessage --> MessageStatus
    ChatMessage --> Reaction
```

---

# Part 3：主要流程图

## 3.1 发送消息与 AI 回复流程

```mermaid
sequenceDiagram
    participant User as 用户
    participant UI as ChatScreen
    participant VM as ChatViewModel
    participant Repo as ChatRepository
    participant Store as MessageStore
    participant Engine as RemoteChatEngine
    participant API as 远端大模型 API

    User->>UI: 输入文本并点击发送
    UI->>VM: sendMessage(text)
    VM->>VM: 校验文本非空
    VM->>Repo: sendMessage(text)
    Repo->>Store: 保存用户消息
    Repo->>Store: 查询最近 N 条上下文
    Repo->>Engine: generateReply(context)
    Engine->>API: 请求 AI 回复
    API-->>Engine: 返回文本结果
    Engine-->>Repo: ChatResult
    Repo->>Store: 保存 AI 消息
    Repo-->>VM: ChatSendResult
    VM-->>UI: 更新 ChatUiState
    UI-->>User: 展示 AI 回复
```

## 3.2 发送失败流程

```mermaid
flowchart TD
    A["用户点击发送"] --> B["用户消息立即上屏"]
    B --> C["保存用户消息到本地"]
    C --> D["调用远端大模型 API"]
    D --> E{"请求是否成功"}
    E -->|成功| F["保存 AI 回复"]
    F --> G["UI 展示 AI 消息"]
    E -->|失败| H["保留用户消息"]
    H --> I["展示失败状态和错误提示"]
    I --> J["提供重试或重新回复入口"]
```

## 3.3 历史消息恢复流程

```mermaid
flowchart TD
    A["App 启动"] --> B["进入聊天页面"]
    B --> C["ChatViewModel 请求加载默认会话"]
    C --> D["MessageStore 查询本地数据库"]
    D --> E{"是否存在历史消息"}
    E -->|是| F["按时间顺序返回消息列表"]
    F --> G["ChatUiState 更新 messages"]
    G --> H["聊天列表展示历史消息"]
    E -->|否| I["展示空状态"]
```

## 3.4 点赞点踩流程

```mermaid
flowchart TD
    A["用户点击点赞或点踩"] --> B["ChatViewModel 接收事件"]
    B --> C["计算新的 Reaction"]
    C --> D["保证点赞和点踩互斥"]
    D --> E["更新 UI 状态"]
    E --> F["ChatRepository 持久化互动状态"]
    F --> G["MessageStore 更新 message.reaction"]
```

## 3.5 重新回复流程

```mermaid
flowchart TD
    A["用户点击重新回复"] --> B["定位对应 AI 消息"]
    B --> C["获取该消息之前的上下文"]
    C --> D["调用 ChatEngine 重新生成"]
    D --> E{"生成是否成功"}
    E -->|成功| F["保存新的 AI 回复"]
    F --> G["刷新消息列表"]
    E -->|失败| H["展示失败提示"]
```

## 3.6 左右手识别流程

```mermaid
flowchart TD
    A["进入聊天页或触发识别"] --> B["调用 HandPreferenceDetector"]
    B --> C{"识别结果"}
    C -->|LEFT| D["发送按钮放在输入区左侧"]
    C -->|RIGHT| E["发送按钮放在输入区右侧"]
    C -->|UNKNOWN| F["保持默认右侧布局"]
    D --> G["更新 ChatUiState"]
    E --> G
    F --> G
    G --> H["ChatInputBar 重新渲染"]
```

---

# Part 4：工作拆分 + 排期

## 4.1 交付优先级

### P0 必须完成

- KMP + CMP Android 工程可运行。
- 聊天主页面。
- 文本输入与发送。
- AI 文本回复。
- 连续追问。
- 历史消息本地持久化。
- 复制、点赞、点踩。
- 一个端智能能力最小闭环。
- GitHub 项目、演示录屏、飞书技术文档。

### P1 优先加分

- 重新回复。
- TTS 语音播报。

### P2 视进度选择

- 生图能力。
- 流式回复。
- 联网能力。

### P3 低优先级

- 图片识别。
- 语音输入。

## 4.2 逐日排期

| 日期 | 阶段目标 | 主要任务 | 验收标准 |
| --- | --- | --- | --- |
| 6月3日 | 工程搭建与方案确认 | 创建 KMP + CMP 工程；配置 Android target；建立 `commonMain`、`androidMain`、`commonTest`；定义核心模型和接口；初始化 README | App 可启动，进入聊天页空状态 |
| 6月4日 | 聊天页面与 Mock 流程 | 实现消息列表、消息气泡、输入区、发送按钮、空状态、发送中和失败状态；使用 mock 模拟 AI 回复 | 不接 API 也能演示输入、发送、上屏和滚动 |
| 6月5日 | 远端大模型文本对话 | 实现 `RemoteChatEngine`；封装请求响应；支持最近 N 条上下文；处理超时、失败、空回复；API key 本地配置 | 可以连续多轮真实文本对话 |
| 6月6日 | 本地持久化与互动能力 | 接入 SQLDelight；保存历史消息、状态和互动；实现复制、点赞、点踩；实现重新回复 | kill app 后历史可恢复，互动状态可持久化 |
| 6月7日 | UI 打磨与文档骨架 | 打磨聊天气泡、输入区、操作按钮、间距和颜色；适配键盘和长文本；整理 UML 和流程图初稿 | 聊天页达到可录屏展示水平 |
| 6月8日 | 端智能最小闭环 | 定义并实现 `HandPreferenceDetector`；接入 TFLite 或最小识别逻辑；根据结果调整发送按钮位置；增加兜底 | 端智能效果在 App 内可见 |
| 6月9日 | 进阶功能与稳定性补强 | 优先实现 TTS；视 API 情况实现生图或流式回复；回归测试核心流程 | 至少一个进阶功能稳定演示 |
| 6月10日 | 交付材料与收尾 | 完成 README、飞书技术文档、展示录屏；检查仓库无 API key 和无关文件；完整回归演示路径 | 项目可按 README 运行，录屏覆盖核心功能 |
| 6月11日 | 最终检查与正式提交 | 最后回归核心流程；检查 GitHub、飞书文档和录屏链接；只修 P0 阻塞问题 | 所有材料可打开，Demo 主流程稳定 |

## 4.3 模块工作拆分

| 模块 | 负责人 | 工作内容 | 优先级 |
| --- | --- | --- | --- |
| 工程基础 | 个人 | KMP/CMP 工程、依赖管理、主题、入口页面 | P0 |
| 聊天 UI | 个人 | 聊天列表、消息气泡、输入区、消息操作区 | P0 |
| 状态管理 | 个人 | `ChatViewModel`、`ChatUiState`、用户事件、错误态 | P0 |
| AI 对话 | 个人 | `ChatEngine`、Ktor 请求、上下文裁剪、错误处理 | P0 |
| 本地存储 | 个人 | SQLDelight 表设计、消息保存、历史加载、互动持久化 | P0 |
| 消息互动 | 个人 | 复制、点赞、点踩、重新回复 | P0/P1 |
| 端智能 | 个人 | 左右手识别、TFLite 接入或最小识别逻辑、UI 联动 | P0 |
| 进阶能力 | 个人 | TTS、生图、流式回复按时间选择 | P1/P2 |
| 文档录屏 | 个人 | README、飞书技术文档、展示录屏、提交检查 | P0 |

## 4.4 测试计划

### 基础聊天测试

- 空文本不可发送。
- 普通文本可以发送并上屏。
- AI 可以返回文本回复。
- AI 回复失败时展示失败状态。
- 连续追问能够使用上下文。
- 快速连续点击发送不会产生异常状态。

### 历史记录测试

- 用户消息可以保存。
- AI 消息可以保存。
- kill app 后再次打开可以恢复历史消息。
- 历史消息顺序正确。
- 失败消息不会导致历史加载异常。

### 消息互动测试

- 复制消息文本成功。
- 点赞和点踩互斥。
- 点赞、点踩状态可以持久化。
- 重新回复后消息顺序和上下文正确。

### 端智能测试

- 左手识别结果可以调整发送按钮到左侧。
- 右手识别结果可以调整发送按钮到右侧。
- 未知状态下使用默认布局。
- 模型或识别逻辑失败时不影响聊天。
- 手动兜底开关可用。

## 4.5 风险与缓冲

| 风险 | 影响 | 缓冲策略 |
| --- | --- | --- |
| 远端 API 不稳定 | 聊天主流程不可用 | 保留 mock 回复兜底，优先修复 API 接入 |
| KMP/CMP 配置耗时 | 压缩功能开发时间 | 优先保证 Android 单端可运行 |
| 端智能模型部署失败 | 端智能验收风险 | 使用最小识别逻辑和手动兜底保证可演示 |
| UI 还原度不足 | 影响评审体验 | 6月7日集中进行视觉和交互打磨 |
| 进阶功能拖慢主线 | P0 交付风险 | 6月9日后不再新增高风险能力 |
| 文档录屏时间不足 | 影响最终提交 | 6月10日停止新增功能，只做材料收尾 |

## 4.6 最终交付物

- Android + KMP + CMP 项目源码。
- GitHub 仓库地址。
- 项目展示录屏。
- 飞书技术文档。
- README。
- 本地 PRD、排期规划和架构设计文档。
---

# Part 5：当前实现落地说明

## 5.1 Day5 UI 打磨结果

- `shared/src/commonMain/kotlin/com/example/myapplication/App.kt` 承载 CMP 聊天主页面，保持标题区、消息列表和底部输入区三段式结构。
- 页面背景调整为浅灰工作区，消息气泡使用用户右侧蓝色、AI 左侧白色、失败浅红色的视觉区分。
- 消息气泡设置稳定最大宽度和异形圆角，长文本在气泡内自然换行，避免撑出屏幕。
- 底部输入区增加 `imePadding()` 和 `navigationBarsPadding()`，键盘弹起和系统导航栏场景下不遮挡输入区。
- AI 消息操作区使用可换行布局，复制、点赞、点踩、重新回复在窄屏下可自动换行。
- 发送按钮禁用态颜色与可用态区分，发送期间 `ChatUiState.canSend` 为 false，避免快速重复发送。

## 5.2 文档骨架状态

- Part 1 已覆盖需求理解、技术选型、总体实现思路、MVP 功能、端智能方案、性能优化空间和 AI 辅助说明。
- Part 2 已包含分层架构、KMP Source Set 结构、核心类图和数据模型关系图。
- Part 3 已包含发送消息、发送失败、历史恢复、点赞点踩、重新回复和左右手识别流程图。
- Part 4 已包含交付优先级、逐日排期、模块拆分、测试计划、风险缓冲和最终交付物。

## 5.3 当前代码与文档差异

- 架构文档建议本地存储使用 SQLDelight；当前 Android Demo 为降低构建风险，先使用 `MessageStore` 抽象加 `SharedPreferences` JSON 实现。
- 该实现仍保留 KMP/CMP 边界：`ChatSession` 和 UI 依赖 `MessageStore` 接口，后续可以替换为 SQLDelight 实现而不改业务调用方式。
- 技术文档中的 `ChatViewModel` 在当前 Demo 中由轻量 `ChatSession` 承担同类职责，后续接入更复杂状态流时可平滑升级。

## 5.4 Day5 验证记录

- `:shared:testAndroidHostTest` 通过，覆盖空文本、Mock 成功/失败、上下文裁剪、发送中防重复、历史恢复、互动持久化和重新回复顺序。
- `:app:assembleDebug` 通过，证明 Android 端平台能力和 CMP UI 可编译打包。

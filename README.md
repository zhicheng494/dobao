# AI 智能助手

训练营 Android Demo，目标是仿照豆包 App 主会话聊天界面，实现简易 AI 聊天助手。

## Day1 完成内容

- Android 工程保持可运行，入口为 `app` 模块的 `MainActivity`。
- 建立 `app` + `shared` 双模块结构，`shared` 使用 KMP + CMP 承载公共 UI 和业务模型。
- 首屏从默认 Hello World 调整为聊天页空状态。
- 配置基础标题区、空状态和底部文本输入区。
- 定义聊天核心模型与接口骨架：`ChatMessage`、`ChatEngine`、`ChatRepository`、`MessageStore`、`HandPreferenceDetector`。
- 使用 Git 管理仓库，当前阶段避免提交构建产物和本地配置。

## Day2 完成内容

- 实现消息列表、消息气泡、输入区和发送按钮。
- 支持空文本不可发送、发送中状态、失败状态和滚动查看历史消息。
- 使用 `MockChatEngine` 模拟 AI 回复，未接 API 时也可演示完整聊天闭环。

## Day3 完成内容

- Android 端接入 OpenAI 兼容 Chat Completions API。
- 通过 `local.properties` 配置 `ai.api.url`、`ai.api.key`、`ai.api.model`。
- 支持最近 N 条上下文，便于连续追问。
- API 配置缺失时自动回退到 Mock 回复。

## Day4 完成内容

- 在 shared common 层接入 `MessageStore`，聊天会话支持加载历史、发送后持久化用户消息和 AI 消息。
- Android 端新增 `AndroidMessageStore`，使用 SQLite 保存单会话消息；App 重启后可恢复历史。
- 首次升级到 SQLite 时会兼容迁移旧版 `SharedPreferences` JSON 消息，避免历史记录丢失。
- 失败回复会保留用户消息，并保存失败态 AI 消息，避免历史加载时丢失上下文。
- AI 消息支持复制、点赞、点踩和重新回复；点赞与点踩互斥，互动状态会写回本地存储。
- 重新回复复用原 AI 消息位置，不追加错序消息。
- 新增持久化与互动相关 common tests，继续使用 `:shared:testAndroidHostTest` 作为核心逻辑回归。

## Day5 完成内容

- 打磨聊天页背景、标题区、消息气泡圆角、输入区间距和禁用态颜色。
- 输入区支持键盘避让和系统导航栏避让，长文本输入上限提升到 5 行。
- AI 消息操作区改为可换行布局，避免复制、点赞、点踩、重新回复按钮在窄屏下拥挤溢出。
- 统一 shared 层演示文案，修复录屏时可见的乱码状态文案。
- 增加发送中状态测试，验证点击发送后立即清空输入并禁止二次发送。
- 更新飞书技术文档落地说明，并在排期文档追加 Day5 完成记录。

## Day6 完成内容

- 保留 `HandPreferenceDetector` 作为端智能抽象，并新增整页触摸轨迹识别逻辑。
- 自动模式下会累计页面触摸/滑动样本，优先使用 OHR 的 `mymodel.tflite` 输出左右手识别结果。
- 聊天页标题区展示端智能状态，支持自动识别、左手覆盖、右手覆盖三种选择。
- 左手识别结果下发送按钮移动到输入框左侧，右手和未知状态下保持右侧默认布局。
- 手动覆盖选择会通过 `SharedPreferences` 保存，App 重启后可恢复。
- 已接入 `org.tensorflow:tensorflow-lite` 和 `app/src/main/assets/mymodel.tflite`；模型加载失败、样本不足或置信度不足时回退到触摸启发式。
- 自动识别增加 3 次一致结果的稳定判定，避免滑动聊天记录时左右手模式瞬时抖动。

## Day7 完成内容

- AI 消息操作区新增“播报”按钮，支持使用 Android 系统 TTS 播放 AI 回复文本。
- TTS 初始化失败、系统缺少中文语音包或文本为空时静默跳过，不影响文本聊天主流程。
- 远端聊天支持 OpenAI 兼容普通回复和流式回复，可通过豆包/火山方舟等外部 API 提供真实模型回复。
- 输入区新增“生图关 / 生图开”开关，开启后点击同一个“发送”按钮调用 OpenAI 兼容生图接口；缺配置或失败时只展示失败态 AI 消息。
- 输入区新增“联网关 / 联网开”按钮，开启联网后先调用搜索 API，再把搜索摘要拼入文本模型上下文回答。
- 当前生图和联网是互斥发送模式，打开其中一个会关闭另一个，避免一次发送同时命中两条接口链路。
- 联网搜索兼容通用 GET 搜索接口，也兼容火山引擎联网搜索 `POST https://open.feedcoopapi.com/search_api/web_search`。
- 输入区布局调整为上一行联网/生图，下一行消息框占 3/4、发送按钮占 1/4；修复键盘弹出时输入栏间距过大的问题。
- 调整整页触摸轨迹监听优先级，避免左右手识别采样干扰“重新回复”等消息操作按钮点击。
- 已回归 shared 逻辑测试和 Debug APK 构建。

## Day8 完成内容

- 真实接入火山方舟大模型 API 后完成端到端验证，确认普通远端聊天可以返回真实模型文本。
- 文本模型兼容火山方舟 Responses API：当 `ai.api.url` 使用 `/api/v3/responses` 时，请求体使用 `input`，流式响应解析 `response.output_text.delta`。
- 火山联网搜索请求体对齐官方示例，补充 `Filter`、`NeedSummary`、`TimeRange` 和 `QueryControl` 参数；搜索结果解析支持嵌套 JSON，真实联网回答可返回来源链接。
- 生图请求体对齐火山方舟 `images/generations` 示例，补充 `sequential_image_generation`、`stream`、`watermark`，尺寸使用 `2K`。
- 生图结果不再只显示图片 URL，shared UI 接入 Coil，在 AI 消息气泡内直接预览生成图片；复制按钮仍可复制原始图片链接。
- 生图消息点击“重新回复”时会复用原 `生成图片：...` 提示词并调用 `ImageGenerationEngine`，普通文本消息重新回复仍走 `ChatEngine`。
- 追问建议改为由主回复 API 一次带回：Android 端在主回复请求中追加格式指令，要求模型在正文末尾输出 `追问建议：` 两行；追问必须是用户接下来可以直接发给助手的问题，禁止“你需要”“需要帮你”等助手问用户的口吻；`ChatSession` 优先按问号拆分追问，未解析到时才使用本地兜底，不再单独调用追问 API。
- 重新回复完成后不再额外调用 `refreshLatestFollowUpSuggestions()`，避免原位替换的 AI 消息被再次补上本地兜底追问。
- 真机 `MAA-AN10` 验证：普通聊天、联网搜索增强、生图返回与图片直显均可跑通。
- 已回归 `:shared:testAndroidHostTest` 和 `:app:assembleDebug`。

## Day9 完成内容

- 完成 P3 语音输入：输入区新增“语音 / 停止”按钮，点击后录音，再次点击后停止录音并识别。
- Android 端使用 `MediaRecorder` 录制 m4a 文件，申请 `RECORD_AUDIO` 权限，不再依赖 Google 系统语音输入。
- 接入火山引擎录音文件识别大模型接口，识别成功后把文本追加到输入框，由用户确认后再发送。
- 新增 `speech.asr.*` 本地配置项，未配置或识别失败时仅 Toast 提示，不影响普通文本、联网、生图、图片输入和历史记录。
- 已回归 `:shared:testAndroidHostTest` 和 `:app:assembleDebug`。

## Day10 完成内容

- 聊天主界面对齐豆包样式：标题改为“豆包 / 内容由 AI 生成”，移除端智能手动按钮，左右手布局仅按自动识别结果生效。
- AI 消息操作区调整为同一行图标按钮，支持复制、播报、点赞、点踩和重新回复；点赞与点踩选中后通过蓝底白字区分状态。
- 生图结果消息不再展示复制和播报按钮，仅保留点赞、点踩和重新生成，避免把图片 URL 当作普通文本操作。
- 输入区保留“联网 / AI 生图”文字按钮；图片、语音、发送三个图标按钮组合在一起，并根据左右手识别结果整体移动到输入框左侧或右侧。
- 联网或 AI 生图模式选中后，文字按钮使用蓝色边框、蓝色文字和浅蓝背景；图片、语音、发送图标按钮缩小并收紧间距，输入框占用剩余宽度，保证“发消息或按住说话...”占位文案单行展示。
- AI 回复展示层会清理常见 Markdown 标记：行首 `###` 不直接展示，`**加粗**` 和 `__加粗__` 还原为普通文字，行首 `*` 列表转为圆点；复制和播报也使用清理后的文本，原始消息内容不改。
- 左右手识别初始 `UNKNOWN` 状态按右手布局展示；运行中再次识别到 `UNKNOWN` 时不覆盖当前已识别的左手或右手状态。
- 自动识别增加触摸侧约束：右侧触摸不会被模型偶发误判为 `LEFT` 直接切到左侧，左侧同理，减少输入区按钮横跳。
- 选择图片后展示快捷输入提示，包括“这是什么”“图片配文”“提取图中文字”“翻译图片”，点击后填入输入框。
- 用户发送图片和模型生成图片均支持点击放大、再次点击还原；长按图片会保存到系统图片库，兼容 `content://`、`data:` 和网络图片地址。
- Android 端网络请求已从 `HttpURLConnection` 切换为 OkHttp，覆盖聊天、流式回复、生图、联网搜索、语音识别和网络图片下载；耗时请求仍在 `Dispatchers.IO` 执行。
- 输入区、消息操作区和图片移除按钮统一抽象为图标入口；曾尝试 Canvas 自绘图标并因闪退排查做过止血回退，当前保留自绘图标版本。
- 本轮主要修改 `shared/src/commonMain/kotlin/com/example/myapplication/App.kt` 和 `app/src/main/java/com/example/myapplication/MainActivity.kt`，已回归 `:shared:compileAndroidMain` 与 `:app:assembleDebug`。

## 工程结构

- `app`：Android application 壳，负责启动 `ChatApp`，提供远端模型、剪贴板和本地持久化等平台能力。
- `shared`：KMP/CMP 模块，包含 `commonMain`、Android target 和 `commonTest`，承载公共 UI、聊天状态和核心业务逻辑。

## 运行方式

```powershell
.\gradlew.bat assembleDebug
```

构建成功后可通过 Android Studio 或 adb 安装 `app-debug.apk` 进行体验。

## 测试方式

```powershell
.\gradlew.bat :shared:testAndroidHostTest
```

## 远端模型配置

在本机 `local.properties` 中配置 OpenAI 兼容的 Chat Completions 接口：

```properties
ai.api.url=https://example.com/v1/chat/completions
ai.api.key=your_api_key
ai.api.model=your_model_name
ai.api.streaming=false
```

`local.properties` 已被 Git 忽略。三项任意缺失时，App 会自动使用 Mock 回复兜底。

如使用豆包/火山方舟 OpenAI 兼容接口，可按实际控制台信息配置：

```properties
ai.api.url=https://ark.cn-beijing.volces.com/api/v3/chat/completions
ai.api.key=your_ark_api_key
ai.api.model=your_doubao_endpoint_id_or_model
ai.api.streaming=true
```

如使用火山方舟 Responses API，也可以配置：

```properties
ai.api.url=https://ark.cn-beijing.volces.com/api/v3/responses
ai.api.key=your_ark_api_key
ai.api.model=your_doubao_endpoint_id_or_model
ai.api.streaming=true
```

具体模型名或 endpoint id 以火山方舟控制台为准，不要把 API key 提交到仓库。

## 生图 API 配置

如外部服务提供 OpenAI 兼容生图接口，可继续在 `local.properties` 中配置：

```properties
ai.image.api.url=https://example.com/v1/images/generations
ai.image.api.key=your_image_api_key
ai.image.api.model=your_image_model
```

`ai.image.api.key` 为空时会复用 `ai.api.key`。如果生图接口未配置，开启“生图开”后点击“发送”会生成失败态提示，但不会影响文本聊天。火山方舟生图接口当前请求体使用 `sequential_image_generation=disabled`、`response_format=url`、`size=2K`、`stream=false`、`watermark=true`；成功后聊天气泡会直接展示图片，不只展示 URL。生图回复点击“重新回复”会继续调用生图接口生成新图，不会误走文本聊天模型。

## 联网搜索配置

输入区有“联网关 / 联网开”按钮。开启联网后，点击“发送”会先调用搜索接口，再把搜索摘要交给文本模型回答。联网和生图当前互斥：打开“联网开”会关闭“生图开”，打开“生图开”也会关闭“联网开”。未配置搜索接口时只影响本次联网请求，普通聊天仍可用。

当前联网不是作为豆包聊天接口的通用参数传入，而是 App 侧先搜索、再把搜索结果作为上下文交给聊天模型。这样可以避免不同厂商联网参数不一致的问题。

```properties
web.search.api.url=https://example.com/search?q={query}
web.search.api.key=your_search_api_key
```

`web.search.api.url` 支持 `{query}` 占位符；如果不写占位符，App 会自动追加 `q=关键词`。返回 JSON 支持常见的 `results`、`organic_results`、`items` 或 `data` 数组字段，每项优先读取 `title/snippet/url`。

火山引擎联网搜索 API 使用固定地址，App 会自动用 POST JSON 调用：

```properties
web.search.api.url=https://open.feedcoopapi.com/search_api/web_search
web.search.api.key=your_volcengine_web_search_api_key
```

火山联网搜索请求会使用 `Authorization: Bearer <web.search.api.key>`，请求体包含 `Query`、`SearchType=web`、`Count=5`、`Filter.NeedContent=true`、`NeedSummary=true` 和 `QueryControl.QueryRewrite=false`。这个 key 和 `ai.api.key` 可以不同，请按火山引擎联网搜索控制台实际发放的 key 填写。

## 语音输入配置

输入区有“语音 / 停止”按钮。点击“语音”后 App 会申请录音权限并录制 m4a 文件；再次点击“停止”后，App 调用火山引擎录音文件识别大模型接口，识别成功后把文本追加到输入框。

在 `local.properties` 中配置：

```properties
speech.asr.app.key=your_volcengine_speech_app_key
speech.asr.access.key=your_volcengine_speech_access_key
speech.asr.resource.id=volc.bigasr.auc
speech.asr.uid=android-user
speech.asr.submit.url=https://openspeech.bytedance.com/api/v3/auc/bigmodel/submit
speech.asr.query.url=https://openspeech.bytedance.com/api/v3/auc/bigmodel/query
```

`speech.asr.submit.url`、`speech.asr.query.url`、`speech.asr.resource.id` 和 `speech.asr.uid` 都有默认值；至少需要配置 `speech.asr.app.key` 和 `speech.asr.access.key`。当前实现按火山语音 v3 常见 `submit/query` 和 `X-Api-*` 请求头形态封装，如果控制台文档中的字段名或资源 ID 有调整，以控制台实际参数为准。

## 后续计划

- Day8 以后：收尾 README、飞书技术文档、录屏和最终提交材料。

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
- Android 端新增 `AndroidMessageStore`，使用 `SharedPreferences` 保存消息 JSON；App 重启后可恢复单会话历史。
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
```

`local.properties` 已被 Git 忽略。三项任意缺失时，App 会自动使用 Mock 回复兜底。

## 后续计划

- Day6：完成端智能最小闭环。
- Day7 以后：补强进阶功能、稳定性和最终交付材料。

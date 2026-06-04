# AI 智能助手

训练营 Android Demo，目标是仿照豆包 App 主会话聊天界面，实现简易 AI 聊天助手。

## Day1 完成内容

- Android 工程保持可运行，入口为 `app` 模块的 `MainActivity`。
- 建立 `app` + `shared` 双模块结构，`shared` 使用 KMP + CMP 承载公共 UI 和业务模型。
- 首屏从默认 Hello World 调整为聊天页空状态。
- 配置基础标题区、空状态和底部文本输入区。
- 定义聊天核心模型与接口骨架：`ChatMessage`、`ChatEngine`、`ChatRepository`、`MessageStore`、`HandPreferenceDetector`。
- 使用 Git 管理仓库，当前阶段避免提交构建产物和本地配置。

## 工程结构

- `app`：Android application 壳，负责启动 `ChatApp`。
- `shared`：KMP/CMP 模块，包含 `commonMain`、`android` target 和 `commonTest`。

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

- Day2：已实现消息列表、消息气泡、输入发送和 Mock AI 回复。
- Day3：已接入可配置远端大模型文本对话，支持最近上下文和 Mock 兜底。
- Day4：接入本地持久化，完成复制、点赞、点踩。
- Day5 以后：继续打磨 UI，并完成端智能最小闭环。

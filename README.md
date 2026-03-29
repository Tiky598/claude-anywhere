<div align="center">

# Claude Anywhere

**Language / 语言**

[![English](https://img.shields.io/badge/English-0078D4?style=for-the-badge)](README.md#english)
[![中文](https://img.shields.io/badge/中文-E83E3E?style=for-the-badge)](README.md#中文)

</div>

---

<div id="english">

<div align="center">

# Claude Anywhere

### Claude Code Agent on Your Phone — No Server Required

[![Android](https://img.shields.io/badge/Platform-Android-3DDC84?logo=android&logoColor=white)](https://android.com)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.1-7F52FF?logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![API](https://img.shields.io/badge/Anthropic-API-D97757?logo=anthropic&logoColor=white)](https://anthropic.com)
[![License](https://img.shields.io/badge/License-MIT-blue)](LICENSE)

> Bring the full power of Claude Code's agentic AI directly to your Android phone.
> Use your own API key. No server setup. No proxies. Just open and code.

</div>

---

## Why Claude Anywhere?

You want to use Claude's agent capabilities on your phone — read files, write code, search a codebase — but:

- Claude.ai mobile is just a chatbot, no file tools, no agent loop
- OpenClaw, Open WebUI and similar solutions require you to self-host a server and configure everything yourself
- Chatbox and Cherry Studio mobile are polished, but they don't have Claude Code's **agentic tool-calling** (Read / Write / Edit / Glob / Grep)
- Claude Code CLI is **desktop-only**

**Claude Anywhere** solves all of this. It's a native Android app that calls the Anthropic API directly from your phone with the same tool-use loop that Claude Code CLI uses — no middleman, no server, just your API key.

---

## Features

### Core
- **Streaming responses** — real-time token-by-token output with a typing cursor, just like Claude Code
- **Full agentic tool loop** — Claude reads files, edits code, searches your project, then reflects and loops — automatically
- **Tool calling** — Read, Write, Edit, Glob, Grep with Android Storage Access Framework (SAF)
- **Permission model** — read-only tools run automatically; write/edit tools ask for your approval first
- **Custom API endpoint** — works with Anthropic, OpenRouter, any OpenAI-compatible proxy, or your own gateway
- **Custom system prompt** — fully editable, with a sensible mobile-optimized default based on Claude Code's prompt
- **Context window indicator** — live bar showing token usage (green → yellow → red)
- **Cost tracking** — per-message and per-conversation token count and USD estimate

### File Operations (in your selected folder)
| Tool | Description | Auto-approved |
|------|-------------|:---:|
| `Read` | Read file content with line numbers, supports offset/limit | ✅ |
| `Glob` | Find files by pattern (`**/*.kt`, `src/*.py`) | ✅ |
| `Grep` | Regex search across file contents | ✅ |
| `Write` | Create or overwrite files | 🔐 |
| `Edit` | Surgical string replacement (safe, fails if ambiguous) | 🔐 |

### Conversations
- Multi-conversation support with persistent history
- Swipe to delete, timestamp, cost per conversation
- Cherry Studio-inspired UI: rounded cards, smooth animations

### Remote (Phase 2 — Roadmap)
- **SSH client** — connect to any remote server
- **Remote Claude Code sync** — monitor and delegate tasks to a running Claude Code session on your server; the task continues even after you close the app

---

## Getting Started

### Prerequisites
- Android 8.0 (API 26) or higher
- An Anthropic API key (or any compatible endpoint)
- Android Studio Meerkat (2024.3) or newer

### Build from Source

```bash
git clone https://github.com/yourusername/claude-anywhere.git
cd claude-anywhere
# Open in Android Studio, or:
./gradlew assembleDebug
```

### Configuration

1. Open the app → tap **Settings** (⚙ top right)
2. Enter your **API Base URL** (default: `https://api.anthropic.com`)
3. Enter your **API Key** (`sk-ant-...`)
4. Choose a **model** (Claude Sonnet 4.5, Opus 4.6, etc.)
5. Tap **Save**

That's it. No server. No Docker. No YAML files.

### Select a Working Directory

Tap the **folder icon** (📁) in the top bar of any chat to grant Claude access to a folder on your device. Claude can then read, search, and edit files within that folder.

---

## Architecture

```
ClaudeAnywhere/
├── app/              # Hilt DI, MainActivity
├── core/             # Shared models: Message, Conversation, ContentBlock, ApiConfig
├── data/             # API client (OkHttp SSE), Room database, DataStore
├── domain/           # Repository interfaces, Tool interface
├── tool/             # Tool implementations (ReadFileTool, WriteTool, GlobTool, ...)
└── presentation/     # Jetpack Compose UI, ViewModels, Navigation
```

**Tech Stack**: Kotlin 2.1 · Jetpack Compose Material 3 · Hilt · Room · OkHttp SSE · Gradle KTS

**Streaming pipeline**:
```
User sends message
    → OkHttp SSE EventSource
    → ClaudeStreamParser (accumulates partial tool JSON)
    → Flow<StreamEvent> collected in ChatViewModel
    → TextDelta → real-time UI update
    → ToolInputReady → execute tool (with permission check)
    → tool_result → re-call API
    → loop until stop_reason = end_turn
```

---

## Roadmap

- [x] Phase 1 — Core chat + streaming + file tools
- [ ] Phase 2 — SSH client + remote Claude Code sync
- [ ] Phase 3 — Markdown rendering, syntax highlighting, FTS search, i18n
- [ ] Phase 4 — MCP protocol support
- [ ] Phase 5 — Codex / OpenAI API support, tablet layout

---

## Contributing

PRs welcome. Please open an issue first for major changes.

```bash
# Run tests
./gradlew test

# Lint
./gradlew lint
```

---

## License

MIT © 2025

---

</div>

---

<div id="中文">

<div align="center">

# Claude Anywhere

### 手机上的 Claude Code Agent — 无需任何服务器

[![Android](https://img.shields.io/badge/平台-Android-3DDC84?logo=android&logoColor=white)](https://android.com)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.1-7F52FF?logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![API](https://img.shields.io/badge/Anthropic-API-D97757?logo=anthropic&logoColor=white)](https://anthropic.com)
[![License](https://img.shields.io/badge/开源协议-MIT-blue)](LICENSE)

> 把 Claude Code 的 Agent 能力完整搬到 Android 手机。
> 用你自己的 API Key，零服务器，零配置，打开即用。

</div>

---

## 为什么要做 Claude Anywhere？

你想在手机上用 Claude 的 Agent 能力——读文件、写代码、搜索代码库——但：

- **Claude.ai 手机版**只是个聊天机器人，没有文件工具，没有 Agent 循环
- **OpenClaw、Open WebUI** 等方案需要自己搭服务器、配置 Docker，门槛高
- **Chatbox、Cherry Studio** 手机版界面精美，但没有 Claude Code 那种**自主工具调用**（读文件、写文件、搜索……）
- **Claude Code CLI** 只能在电脑上用

**Claude Anywhere** 解决以上所有痛点：这是一款原生 Android 应用，直接从手机调用 Anthropic API，复现 Claude Code CLI 的完整工具调用循环——无中间层，无服务器，只需你的 API Key。

---

## 功能特性

### 核心能力
- **流式输出** — 实时逐字显示，带打字光标，体验和 Claude Code 完全一致
- **完整 Agent 循环** — Claude 自动读文件、改代码、搜索项目，再反思、再循环，不需要你手动确认每一步
- **工具调用** — Read、Write、Edit、Glob、Grep，基于 Android 存储访问框架（SAF）
- **权限模型** — 只读工具自动执行；写入/编辑工具先弹窗让你确认
- **自定义 API 端点** — 支持 Anthropic 官方、OpenRouter、任何 OpenAI 兼容代理，或你自己的网关
- **自定义系统提示词** — 完整可编辑，内置基于 Claude Code 提示词优化的移动版默认值
- **上下文窗口指示条** — 实时显示 Token 用量（绿 → 黄 → 红）
- **费用追踪** — 每条消息、每个会话的 Token 数和美元估算

### 文件操作（在你选定的文件夹内）
| 工具 | 功能描述 | 自动批准 |
|------|----------|:---:|
| `Read` | 读取文件内容，带行号，支持 offset/limit 分页 | ✅ |
| `Glob` | 按模式搜索文件（`**/*.kt`、`src/*.py`） | ✅ |
| `Grep` | 在文件内容中正则搜索 | ✅ |
| `Write` | 创建或覆写文件 | 🔐 需确认 |
| `Edit` | 精确字符串替换（有歧义时安全失败） | 🔐 需确认 |

### 会话管理
- 多会话，持久化历史记录
- 滑动删除，时间戳，每个会话的费用显示
- Cherry Studio 风格 UI：圆角卡片、流畅动画

### 远程连接（Phase 2 — 规划中）
- **SSH 客户端** — 连接任意远程服务器
- **远程 Claude Code 同步** — 在手机上监控并委派任务给服务器上正在运行的 Claude Code 进程；关闭 App 后任务仍在服务端继续执行

---

## 快速开始

### 环境要求
- Android 8.0（API 26）及以上
- Anthropic API Key（或任何兼容的 API 端点）
- Android Studio Meerkat（2024.3）或更新版本

### 从源码构建

```bash
git clone https://github.com/yourusername/claude-anywhere.git
cd claude-anywhere
# 用 Android Studio 打开，或者：
./gradlew assembleDebug
```

### 配置

1. 打开 App → 点击右上角 **设置**（⚙）
2. 填入 **API Base URL**（默认：`https://api.anthropic.com`）
3. 填入你的 **API Key**（`sk-ant-...`）
4. 选择 **模型**（Claude Sonnet 4.5、Opus 4.6 等）
5. 点击 **保存**

完成。无需服务器，无需 Docker，无需任何配置文件。

### 选择工作目录

在任意会话的顶栏点击 **文件夹图标**（📁），给 Claude 授权访问手机上的某个文件夹。Claude 就可以读取、搜索、修改这个文件夹内的所有文件了。

---

## 项目架构

```
ClaudeAnywhere/
├── app/              # Hilt DI 入口，MainActivity
├── core/             # 共享模型：Message、Conversation、ContentBlock、ApiConfig
├── data/             # API 客户端（OkHttp SSE）、Room 数据库、DataStore
├── domain/           # Repository 接口、Tool 接口
├── tool/             # 工具实现（ReadFileTool、WriteTool、GlobTool……）
└── presentation/     # Jetpack Compose UI、ViewModel、导航
```

**技术栈**：Kotlin 2.1 · Jetpack Compose Material 3 · Hilt · Room · OkHttp SSE · Gradle KTS

**流式 Pipeline**：
```
用户发送消息
    → OkHttp SSE EventSource
    → ClaudeStreamParser（累积工具调用的 partial JSON）
    → Flow<StreamEvent> 在 ChatViewModel 中收集
    → TextDelta → 实时更新 UI
    → ToolInputReady → 执行工具（权限检查）
    → tool_result → 重新调用 API
    → 循环，直到 stop_reason = end_turn
```

---

## 开发路线图

- [x] Phase 1 — 核心聊天 + 流式输出 + 文件工具
- [ ] Phase 2 — SSH 客户端 + 远程 Claude Code 同步
- [ ] Phase 3 — Markdown 渲染、语法高亮、FTS 搜索、国际化
- [ ] Phase 4 — MCP 协议支持
- [ ] Phase 5 — Codex / OpenAI API 支持、平板适配

---

## 参与贡献

欢迎提 PR。重大修改请先开 Issue 讨论。

```bash
# 运行测试
./gradlew test

# 代码检查
./gradlew lint
```

---

## 开源协议

MIT © 2025

</div>

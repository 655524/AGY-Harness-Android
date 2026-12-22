# Gemini Harness (GMH) — Liquid Glass Edition (v1.3.0)

本地运行于 Android（`arm64-v8a`，免 Root / 免 Termux / 免电脑）的个人 **Antigravity CLI (`agy`)** Agent 宿主应用，界面采用 [655524/ALG-Library](https://github.com/655524/ALG-Library) (`v1.0.0`) AGSL 液态玻璃组件库（已内置为 `:liquidglass` 模块）。

## 核心特性
- **原生官方 Antigravity CLI (`agy acp`) + Gemini 4**：在私有 `proot` Ubuntu 24.04 ARM64 容器内直接运行官方 `agy` 二进制，支持个人 Google AI Pro 账号登录（Chrome Custom Tabs + 授权码粘贴持久化）及加密存储的备用 `GEMINI_API_KEY` 模式；支持 `Auto`、`gemini-4-neon`、`gemini-4-carbon`、`gemini-helium`、`gemini-4-hydrogen` 及自定义思考档位模型 ID。
- **多会话历史与剩余额度查询**：本地持久化多会话记录，支持对话列表切换、新建、删除并自动通过 ACP `session/load` 恢复上下文；支持在会话面板与设置页一键调用 `agy usage` 实时查询模型剩余配额与重置时间。
- **ALG 液态玻璃 UI**：默认跟随系统深浅色（支持 OLED 纯黑/浅色/跟随系统三档切换），悬浮输入栏自动跟随输入法上移并与底部液态玻璃导航栏无重叠。
- **安全与隔离红线**：不修改官方 CLI、不读取/导出凭证；本地 Bridge 仅监听 `127.0.0.1` 随机端口 + `stdin` 256-bit 临时 Token + 拒绝浏览器 `Origin`；默认仅挂载 `/storage/emulated/0/GMH_Workspace` -> `/workspace`；默认开启 ACP `session/request_permission` 高危操作液态玻璃确认弹窗；支持一键卸载本地容器环境。

## 构建说明（本地或 GitHub Actions）
- **GitHub Actions 自动构建**：直接将本仓库代码推送至 GitHub（包含 `.github/workflows/build.yml`），Actions 会自动配置 JDK 17、Gradle 8.11.1、校验 `arm64-v8a` `proot` 二进制并产出 Debug / Release APK。
- **本地 Gradle 构建**：
  ```bash
  chmod +x scripts/fetch-proot-arm64.sh && ./scripts/fetch-proot-arm64.sh
  gradle :app:assembleDebug
  ```

# JARVIS 中文输入法

独立 Android 中文输入法项目。目标包含普通语音转文字与 AI 语音对话两种模式。

## 当前阶段
首版工程骨架：Android 原生输入法服务、基础键盘布局、系统语音识别入口与设置/模式演示页。

## 构建
使用 Android Studio 打开本项目，或通过 GitHub Actions 自动构建 Debug APK。

## 重要说明
- 这是独立输入法，不依赖 JARVIS 主应用。
- 输入法需要用户在 Android 系统设置中手动启用。
- 语音识别使用设备可用的 Android RecognitionService；是否可用取决于设备配置。
- AI 对话界面先搭建安全接入边界，尚未连接云端模型。不要把 API 密钥写入 APK。
- 输入法不会记录或上传用户键入内容。

# 俄中翻译助手 (WeChat Russian-Chinese Translator)

面向微信 / QQ 场景的俄中双向实时翻译 Android App，支持悬浮窗翻译、剪贴板监听、语音输入、翻译历史。

## 功能特性

- **悬浮翻译球**：聊天时在屏幕边缘显示悬浮球，点击展开翻译面板
- **双向翻译**：俄文→中文 / 中文→俄文，自动检测语言方向
- **微信取词支持**：通过 `SelectToSpeakService` 兼容方案支持微信场景取词
- **QQ 拖拽取词**：将悬浮球拖到文字上松手即可自动取词翻译
- **剪贴板自动翻译**：复制俄文/中文后，点击气泡即可自动带入并翻译
- **语音输入**：使用 Whisper API 进行语音转文字，再自动翻译
- **翻译历史**：本地保存所有翻译记录，支持收藏
- **一键复制**：翻译结果一键复制，直接粘贴发送

## 使用流程

1. 在设置页填入 DeepSeek API Key
2. 在设置页填入 Whisper API Key（语音功能）
3. 点击「启动悬浮翻译」
4. 首次启动时按引导开启无障碍服务，返回 App 后会自动启动悬浮翻译

### 微信使用方式

1. 打开微信聊天界面
2. 将悬浮球拖到俄文消息上松手，即可自动取词翻译
3. 如果只是复制消息内容，点击气泡后也会自动带入并翻译
4. 输入中文回复后点击翻译，复制俄文结果再发送

### QQ 使用方式

1. 打开 QQ 聊天界面
2. 将悬浮球拖到文字上松手
3. 自动识别并翻译该位置附近文字

### 通用方式

1. 点击气泡打开翻译面板
2. 使用 `📖` 按钮扫描屏幕文字并选择要翻译的内容
3. 或点击麦克风按钮录音，使用 Whisper 进行语音识别后翻译

## 技术栈

- Kotlin + Jetpack Compose
- DeepSeek API (兼容 OpenAI 格式)
- Whisper API (语音识别)
- Room 数据库 (翻译历史)
- DataStore (设置存储)
- OkHttp (网络请求)

## 关键实现

- **无障碍取词**：基于 `AccessibilityService` 获取屏幕节点文字
- **微信兼容方案**：注册为 `com.google.android.accessibility.selecttospeak.SelectToSpeakService`
- **悬浮窗交互**：通过 `FloatingWindowService` 管理悬浮球和翻译面板
- **自动引导**：首次启动自动引导用户开启无障碍服务，返回后自动检测并启动

## 构建方式

1. 安装 [Android Studio](https://developer.android.com/studio)（需要 Hedgehog 2023.1+ 版本）
2. File → Open → 选择本项目根目录 `微信实时翻译`
3. Android Studio 会自动下载 Gradle Wrapper 和依赖，等待 Sync 完成
4. 连接 Android 手机（开启 USB 调试）或启动模拟器
5. 点击 Run ▶ 运行到设备上

## 获取 DeepSeek API Key

1. 访问 https://platform.deepseek.com/
2. 注册账号并创建 API Key
3. 在 App 设置页填入即可

## 权限说明

- `INTERNET`：调用翻译 API
- `SYSTEM_ALERT_WINDOW`：悬浮窗显示
- `FOREGROUND_SERVICE`：后台翻译服务
- `BIND_ACCESSIBILITY_SERVICE`：读取屏幕文本并实现拖拽取词
- `RECORD_AUDIO`：语音输入
- `POST_NOTIFICATIONS`：前台服务通知 (Android 13+)

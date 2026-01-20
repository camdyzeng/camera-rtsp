# 📱 RTSP Camera

[![Android](https://img.shields.io/badge/Platform-Android-green.svg)](https://android.com)
[![API](https://img.shields.io/badge/API-24%2B-brightgreen.svg)](https://android-arsenal.com/api?level=24)
[![Kotlin](https://img.shields.io/badge/Language-Kotlin-blue.svg)](https://kotlinlang.org)
[![License](https://img.shields.io/badge/License-MIT-blue.svg)](LICENSE)

将 Android 手机摄像头转换为 RTSP 服务器，支持实时视频流传输。基于 RootEncoder 和 RTSP-Server 库构建，使用 Jetpack Compose 现代化 UI。

## ✨ 功能特性

- 📹 **实时视频推流**：将手机摄像头画面通过 RTSP 协议推送
- 🎤 **音频传输**：支持麦克风音频同步传输
- 🔄 **前后摄像头切换**：支持前置和后置摄像头
- ⚙️ **参数配置**：可调节分辨率、码率、帧率等参数
- 📊 **实时统计**：显示连接客户端数量、推流状态等信息
- 🔔 **后台服务**：支持后台持续推流
- 🎨 **现代化 UI**：基于 Jetpack Compose 构建

## 📸 应用截图

> 待添加应用截图

## 🚀 快速开始

### 系统要求

- Android 7.0 (API 24) 及以上
- 摄像头和麦克风权限
- 网络连接

### 安装方式

#### 方式一：下载 APK
1. 前往 [Releases](https://github.com/camdyzeng/camera-rtsp/releases) 页面
2. 下载最新版本的 APK 文件
3. 在手机上安装并授予必要权限

#### 方式二：从源码构建
```bash
# 克隆项目
git clone https://github.com/camdyzeng/camera-rtsp.git
cd camera-rtsp

# 构建 Debug APK
./gradlew assembleDebug

# 安装到设备
adb install app/build/outputs/apk/debug/app-debug.apk
```

### 使用方法

1. **启动应用**：打开 RTSP Camera 应用
2. **配置参数**：在设置页面调整视频参数（分辨率、码率等）
3. **开始推流**：点击"开始推流"按钮
4. **获取地址**：复制显示的 RTSP 地址
5. **客户端连接**：使用支持 RTSP 的播放器连接

### RTSP 地址格式

```
rtsp://[手机IP地址]:8554/
```

例如：`rtsp://192.168.1.100:8554/`

## 🛠️ 技术架构

### 核心依赖

| 库名 | 版本 | 用途 |
|------|------|------|
| [RootEncoder](https://github.com/pedroSG94/RootEncoder) | 2.6.1 | 视频编码和推流 |
| [RTSP-Server](https://github.com/pedroSG94/RTSP-Server) | 1.3.6 | RTSP 服务端实现 |
| Jetpack Compose | BOM 2024.12.01 | 现代化 UI 框架 |
| CameraX | 1.4.1 | 摄像头管理 |
| DataStore | 1.1.1 | 设置持久化 |

### 架构设计

```
┌─────────────────┐    ┌─────────────────┐    ┌─────────────────┐
│   UI Layer      │    │  Domain Layer   │    │   Data Layer    │
│                 │    │                 │    │                 │
│ • HomeScreen    │◄──►│ • MainViewModel │◄──►│ • RtspManager   │
│ • SettingsScreen│    │ • StreamingState│    │ • StreamService │
│ • Compose UI    │    │                 │    │ • DataStore     │
└─────────────────┘    └─────────────────┘    └─────────────────┘
```

### 关键组件

- **RtspServerManager**: RTSP 服务核心管理
- **RtspStreamingService**: 前台服务，保持后台推流
- **MainViewModel**: UI 状态管理和业务逻辑
- **StreamingSettings**: 推流参数配置

## ⚙️ 配置选项

### 视频参数

| 参数 | 默认值 | 说明 |
|------|--------|------|
| 分辨率 | 1280x720 | 支持多种分辨率选择 |
| 码率 | 2500 kbps | 影响画质和网络占用 |
| 帧率 | 30 fps | 推荐 15-30 fps |
| I帧间隔 | 2秒 | 关键帧间隔 |

### 音频参数

| 参数 | 默认值 | 说明 |
|------|--------|------|
| 采样率 | 44100 Hz | 音频采样频率 |
| 码率 | 128 kbps | 音频质量 |
| 声道 | 立体声 | 单声道/立体声 |

### 网络参数

| 参数 | 默认值 | 说明 |
|------|--------|------|
| RTSP 端口 | 8554 | 服务监听端口 |
| 最大连接数 | 10 | 同时连接的客户端数量 |

## 📱 支持的客户端

### 桌面播放器
- **VLC Media Player** ✅
- **PotPlayer** ✅
- **MPC-HC** ✅
- **FFplay** ✅

### 移动端播放器
- **VLC for Android/iOS** ✅
- **MX Player** ✅
- **BSPlayer** ✅

### 开发工具
- **FFmpeg** ✅
- **GStreamer** ✅
- **OpenCV** ✅

### 连接示例

```bash
# VLC 命令行
vlc rtsp://192.168.1.100:8554/

# FFplay 命令行
ffplay rtsp://192.168.1.100:8554/

# FFmpeg 录制
ffmpeg -i rtsp://192.168.1.100:8554/ -c copy output.mp4
```

## 🔧 开发指南

### 环境要求

- Android Studio Hedgehog | 2023.1.1 或更高版本
- JDK 17
- Android SDK 36
- Kotlin 1.9.22

### 项目结构

```
app/src/main/java/com/example/camera_rtsp/
├── data/
│   └── StreamingSettings.kt          # 配置数据类
├── rtsp/
│   └── RtspServerManager.kt          # RTSP 服务管理
├── service/
│   └── RtspStreamingService.kt       # 前台服务
├── ui/
│   ├── screens/
│   │   ├── HomeScreen.kt             # 主界面
│   │   └── SettingsScreen.kt         # 设置界面
│   └── theme/                        # UI 主题
├── viewmodel/
│   └── MainViewModel.kt              # 视图模型
├── CameraRtspApplication.kt          # 应用入口
└── MainActivity.kt                   # 主活动
```

### 构建命令

```bash
# 清理项目
./gradlew clean

# 构建 Debug 版本
./gradlew assembleDebug

# 构建 Release 版本
./gradlew assembleRelease

# 运行测试
./gradlew test

# 安装到设备
./gradlew installDebug
```

## 🐛 故障排除

### 常见问题

**Q: 无法连接到 RTSP 流**
- 确保手机和客户端在同一网络
- 检查防火墙设置
- 确认 IP 地址和端口正确

**Q: 画面卡顿或延迟高**
- 降低分辨率或码率
- 检查网络带宽
- 尝试调整 I 帧间隔

**Q: 应用崩溃或无法启动推流**
- 检查摄像头和麦克风权限
- 确保没有其他应用占用摄像头
- 查看 Logcat 错误日志

### 调试方法

```bash
# 查看应用日志
adb logcat | grep "CameraRtsp"

# 检查网络连接
adb shell netstat -an | grep 8554

# 测试 RTSP 连接
ffprobe rtsp://[手机IP]:8554/
```

## 🤝 贡献指南

欢迎提交 Issue 和 Pull Request！

1. Fork 本项目
2. 创建功能分支 (`git checkout -b feature/AmazingFeature`)
3. 提交更改 (`git commit -m 'Add some AmazingFeature'`)
4. 推送到分支 (`git push origin feature/AmazingFeature`)
5. 创建 Pull Request

## 📄 开源协议

本项目基于 MIT 协议开源，详见 [LICENSE](LICENSE) 文件。

## 🙏 致谢

- [RootEncoder](https://github.com/pedroSG94/RootEncoder) - 强大的视频编码库
- [RTSP-Server](https://github.com/pedroSG94/RTSP-Server) - RTSP 服务端实现
- [Jetpack Compose](https://developer.android.com/jetpack/compose) - 现代化 UI 工具包

## 📞 联系方式

- GitHub Issues: [提交问题](https://github.com/camdyzeng/camera-rtsp/issues)
- Email: camdyzeng@qq.com

---

⭐ 如果这个项目对你有帮助，请给个 Star 支持一下！
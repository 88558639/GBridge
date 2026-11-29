# GBridge

<p align="center"><img src="lemuroid-app/src/main/res/mipmap-xxxhdpi/lemuroid_launcher.png" width="96" alt="GBridge Logo"></p>

<p align="center"><strong>掌机模拟 · Lemuroid 定制版</strong></p>

> **修改声明**：
GBridge 是一个基于 [Lemuroid](https://github.com/Swordfish90/Lemuroid) 的 Android 模拟器定制版，由 88558639 修改并维护。在保留原版功能的基础上，针对触控按键、实时时钟、音效和 NDS 显示做了专项优化。
> 修改起始日期 2026-11-15。本项目整体遵循 GNU General Public License v3.0（见 `COPYING`）。原作品版权归原作者所有，本项目不承担原作品的责任。



## 界面预览

| GBC（宝可梦·水晶） | NDS（宝可梦·心金） |
|:---:|:---:|
| <img src="docs/screenshots/01-gbc.jpg" width="250"> | <img src="docs/screenshots/02-nds.jpg" width="250"> |

| GBA 竖屏（宝可梦·绿宝石） | GBA 横屏（宝可梦·绿宝石） |
|:---:|:---:|
| <img src="docs/screenshots/03-gba-portrait.jpg" width="250"> | <img src="docs/screenshots/04-gba-landscape.jpg" width="250"> |

> 截图拍摄于改名前的定制版本，界面布局与功能与当前版本一致。

## 定制功能

### 1. 触控按键
- **四套布局出厂默认**：NDS、GBC、GBA 竖屏、GBA 横屏四套按键布局的调校数值已写死为出厂默认。全新安装或清除数据后，按键即为调好的位置，无需重新拖动。
- **复位按钮正确恢复出厂值**：点击复位会删除新旧两套偏好记录，可靠回到出厂默认布局，不会复活旧版遗留布局。
- **统一描边样式**：所有圆形主按键（方向键、A/B/X/Y、菜单键、摇杆等）加上与 START/SELECT 一致的 1.5dp 描边环；已有边框的键帽与肩键不重复描边；用于定位的小圆点保持无描边。
- **独立调校**：四套布局各自独立保存，可分别调整大小与位置。

### 2. 实时时钟（RTC）
- Gambatte 核心的 RTC 支持持久化：存档尾部追加 RTC 数据块（含 magic `LRDRTC01`、版本号、长度与时钟基准），在存档加载时回灌核心。
- 解决 Game Boy/GBC 游戏（如宝可梦水晶）退出后游戏内时间冻结或错乱的问题，游戏内昼夜与实时时间保持同步。

### 3. 音效
- 将默认的线性插值重采样替换为加窗 Sinc 重采样，消除 Game Boy 方波/噪声被线性插值混叠产生的“沙沙/滋滋”杂音。
- 强制使用 AAudio 低延迟音频流并压缩 FIFO 缓冲，显著降低按键音效的听感延迟，声音与画面保持同步。
- 保持核心原生 32768Hz 采样率，不修改核心上报参数，避免缓冲欠载导致的杂音。

### 4. NDS 双屏
- 在核心初始化前强制注入上下双屏布局变量（MelonDS / DeSmuME 均覆盖），确保竖屏下为上下排列而非左右并排。
- 解决 GL 表面重建、切后台返回后布局回退为左右并排的问题。

### 5. 构建
- LibretroDroid native 源码内置于 `libretrodroid/` 模块，RTC、音效、NDS 等修复随主工程一起编译，不再需要单独编译 so 再手工注入。
- 使用统一的 Gradle 工具链（AGP 8.4 / Gradle 8.9 / Kotlin 2.0.21 / NDK 30 / CMake 4.1.2），仅构建 arm64-v8a 架构。
- 构建命令：
  ```bash
  ./gradlew assembleFreeDynamicRelease
  ```
  产物位于 `lemuroid-app/build/outputs/apk/freeDynamic/release/`。

> 注意：签名密钥 `release.jks` / `debug.keystore` 未被纳入版本控制。如需自行签名，请自行准备密钥并在 `lemuroid-app/build.gradle.kts` 的 `signingConfigs` 中配置。

## 身份与共存

- 应用名：GBridge
- 包名（applicationId）：`cn.gbridge.zhag`
- 桌面图标：GBC/GBA/3DS 像素字样六边形标识，经高清重绘与抗锯齿优化，不含上游标识
- 深度链接 scheme：`gbridge`

由于包名已更换，GBridge 可与官方 Lemuroid 同时安装，两者数据互相独立。

## 上游项目

本项目基于以下开源项目：

- [Lemuroid](https://github.com/Swordfish90/Lemuroid) — Android 模拟器主工程，GPL-3.0
- [LibretroDroid](https://github.com/Swordfish90/LibretroDroid) — Libretro 核心的 Android 封装，GPL-3.0
- [Oboe](https://github.com/google/oboe) — 高性能音频库，Apache-2.0
- [libretro-common](https://github.com/libretro/libretro-common) — Libretro 公共库

Lemuroid 原版支持数十种游戏机（NES、SNES、GB/GBC、GBA、NDS、PSX、N64、PSP、街机等），具备 ROM 扫描、即时存档、云同步、手柄支持、显示滤镜等功能。GBridge 完整继承这些能力。

<div align="center">

<img src="assets/logo.svg" width="96" height="96" alt="HyperLuma Logo" />

# HyperLuma

**HyperOS 自动亮度调校模块 —— 解锁强光下最低亮度限制，可视化定制默认亮度曲线**

![Target](https://img.shields.io/badge/Target-HyperOS-2563EB?style=flat-square)
![Android](https://img.shields.io/badge/Android-13%2B-3DDC84?style=flat-square)
![Scope](https://img.shields.io/badge/LSPosed%20作用域-android-6D28D9?style=flat-square)
![Version](https://img.shields.io/badge/Version-0.1-0EA5E9?style=flat-square)

</div>

---

## 简介

在搭载新亮度策略的 HyperOS 设备上，开启自动亮度后，系统会根据当前环境光动态抬高亮度条底限——在较亮环境中即使手动把亮度拉到最低，屏幕依然偏亮，只有在暗处才能进一步变暗。

**HyperLuma** 通过注入系统框架，赋予你对自动亮度曲线的精细掌控权：既能让亮度条在任意光线下直达或按比例逼近面板物理最暗亮度，也能可视化重塑系统原厂的 4 端点默认亮度曲线，并支持保存即刻生效与系统重启后持久化。

## 核心功能

- **实时状态监测**：顶部仪表盘实时反馈当前环境光照（`lux`）、屏幕实际亮度（`nit`）、控制中心滑块百分比及当前生效的下限系数。
- **最低亮度下限曲线调校**：
  - 提供 **直达最暗**、**按原厂比例（10% ~ 90%）**、**原厂默认** 快捷预设及个人「我的预设」槽位。
  - 支持在可视化坐标图上直接拖拽各环境光节点系数，保持硬件 `MIN_NIT` 底限保护。
- **自定义默认自动亮度曲线**：
  - 独立开关控制是否覆盖系统 4 端点默认逻辑亮度曲线（`0 lux` / 端点 1 / 端点 2 / 满载光照）。
  - 支持坐标图拖拽微调端点 0 / 1 / 2 或精确输入数值，并即时预览对应逻辑亮度、估算实际 `nit` 与滑块百分比。
- **自适应本机参数与 Material You 界面**：自动读取当前设备的原厂亮度策略表生成对照曲线与选项，原生跟随系统壁纸动态取色，安装包轻量化约 `70 KB`。

## 基本信息

| 项目 | 说明 |
| :--- | :--- |
| 模块包名 | `com.hyperos.luma` |
| LSPosed 作用域 | `android`（系统框架） |
| 系统要求 | Android 13 及以上，且已 Root 并启用 LSPosed |
| 适配策略 | 开启 `RefactorBrightnessUtil` / `RefactorNitController` 亮度策略的 HyperOS（实机已验证于小米 15 HyperOS 4） |
| 配置持久化路径 | `/data/system/hyperluma.properties` |

## 安装与使用

1. 安装 `hyperluma-v0.1.apk`（可从 Releases 获取或自行构建）。
2. 打开 **LSPosed 管理器** → **模块** → 启用 **HyperLuma** 并勾选作用域 **系统框架（`android`）**。
3. **重启手机**，完成系统框架注入。
4. 从桌面或 LSPosed 模块设置打开 **HyperLuma**，按需拖动坐标节点或选择预设后点击底部 **保存并立即应用** 即可即时生效。

## 工作原理

在 HyperOS 的新版亮度控制器中，最低可用亮度与默认自动亮度曲线分别由两个核心类决定：

1. **最低亮度抬升机制**：`com.android.server.display.RefactorBrightnessUtil.getFirstFactor(float lux)` 会根据环境光照返回一个放大倍率，使得自动亮度模式下的亮度条底限被抬高为 `MIN_NIT × firstFactor`。HyperLuma 拦截该方法返回值，使你能够在各光照区间独立设定更低的下限系数（最低可降至 `1`，即直接放开到硬件最低亮度）。
2. **默认亮度曲线重置**：`com.android.server.display.RefactorNitController` 维护着 4 个关键断点字段（`mDefNit0`、`mLuxSeg0`、`mDefNit30`、`mLuxSeg1`、`mDefNitMidHigh`、`mLuxMax`）。HyperLuma 在运行时覆盖这些断点并触发控制器执行 `resetDefaultSpline()`，使自定义默认曲线无需再次重启即可重新计算生效。

## 本地构建

环境需配置 **JDK 17** 与 **Android SDK Build-Tools**（支持 macOS 与 Linux），执行构建脚本即可生成已签名 APK：

```bash
./build.sh
```

未指定签名环境变量时，脚本会自动生成临时 `debug.keystore` 并输出至 `build/out/hyperluma-v0.1.apk`。如需自定义输出版本或签名证书，可通过环境变量传入：

- `APP_VERSION_NAME` / `APP_VERSION_CODE`：覆盖 APK 版本名与版本号
- `OUT_APK_NAME`：自定义输出文件名（位于 `build/out/` 下）
- `KEYSTORE_PATH` / `KEYSTORE_PASS` / `KEY_ALIAS` / `KEY_PASS`：指定签名证书路径、别名与密码

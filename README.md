# PermGuard 轻权限

轻量级 Android 权限与隐私管控工具，面向希望替代重型系统套件、专注于**权限控制、隐私防护与活动审计**的用户。

支持 **Root + Xposed（LSPosed / Vector）完整模式**，也兼容 **Shizuku 免 Root 增强模式**（无 Root 时自动按能力降级）。

## 核心特性

- **双层权限控制模型**
  - 设置「允许 / 仅前台 / 返回空」时**不自动**执行 `pm grant`，未授权的运行时权限仍按 Android 原生逻辑弹窗询问，由 `system_server` 策略层作为上限兜底。
  - 仅「拒绝」会执行 `pm revoke`，并在系统设置与模块规则不一致时明确标记 `拒绝(冲突)` 与再次撤回入口。
- **系统框架级 Hook（单一 `android` 作用域）**
  - **AppOps 管控**：覆盖 `noteOperationUnchecked`、`startOperationUnchecked`、`noteProxyOperation`、`checkOperationImpl`。
  - **应用列表隐藏**：保护 Google 核心框架组件与用户白名单，避免一键收紧导致应用闪退或无法启动。
  - **剪贴板读写防护**：支持前后台策略拦截与事件记录。
  - **虚拟定位与地图选点**：适配 Android 12–17（覆盖 `LocationManagerService` 与 `LocationProviderManager`），内置纯 Compose 瓦片地图选点与地名搜索。
  - **Android ID 伪装**：支持按应用查看、随机生成、自定义 16 位十六进制 ID 及恢复默认。
- **双引擎防摇一摇**
  - 通用 `sensorservice` 静音 + 应用侧运动传感器过滤（保留光线、距离等日常传感器）。
- **分网络防火墙**
  - 基于 `iptables` / `ip6tables` 的独立链，分别控制单个应用的 Wi-Fi 与移动网络联网权限。
- **NOIR 静态隐私扫描 & 追踪域名实时黑洞**（深度融合 NoirGuard）
  - 首页「防护能力与策略」与「应用」页右上角均提供**全机隐私扫描（NOIR）**入口，离线流式解析全机 APK 中的追踪/广告 SDK 与上报域名，给出风险评分与整改建议。
  - 支持**全局一键批量拦截全部追踪域名**（默认跳过 Google 核心框架与个人白名单），也可点进单应用详情页直接查看完整报告、手动增删黑洞规则（支持域名后缀及 `host/path` 前缀）与放行白名单，进程内拦截 `InetAddress` / `URL` / `Socket` / `OkHttp3` 请求并同步汇入「记录」时间线。
  - *作用域说明*：启用某应用的追踪域名实时黑洞或进程内防摇一摇时，需在 LSPosed/Vector 中额外按需勾选该应用作用域；其余核心功能仍只需勾选 `系统框架 (android)`。
- **模板与批量加固**
  - 支持内置与自定义权限模板、按应用 / 按权限双视图筛选、5 模式批量操作（允许 / 仅前台 / 返回空 / 拒绝 / 默认）。
  - 一键隐私加固前提供变更预览弹窗，默认跳过 Google 核心框架与自定义白名单。
- **活动统计与审计记录**
  - 24 小时 / 7 天 / 30 天前后台堆叠柱状图、单应用活动详情、高频异常提醒、系统例行事件折叠。
  - 默认仅记录拦截与伪装事件以节省电量；可在「设置 → 记录与数据 → 记录放行访问」中按需开启全量日志。
- **界面与动效**
  - Jetpack Compose + `Kyant0/backdrop` 液态玻璃风格，支持浅色（瓷白）与深色（曜石）双主题及无断层沉浸式 Edge-to-Edge。
  - 5 页常驻 `HorizontalPager` 与可拖动水滴感 `LiquidBottomTabs` 联动，R8 混淆压缩后 Release APK 约 3.5 MB。

## 环境要求

| 运行模式 | 要求 | 可用能力 |
| :--- | :--- | :--- |
| **完整模式（推荐）** | Root（KernelSU / Magisk / APatch）+ Xposed（LSPosed / Vector，勾选作用域 `系统框架 / android` 并重启） | 全部功能（AppOps、5 项系统 Hook、防火墙、冻结/强停、活动审计） |
| **免 Root 增强模式** | Shizuku 已启动并授权 | AppOps 权限管理等免 Root 能力 |
| **基础模式** | 无需 Root / Shizuku | 查看应用信息与引导配置 |

- 系统版本：Android 10+（`minSdk 29`，`targetSdk 35`，`compileSdk 35`）
- 提示：切回前台时会自动重新探测 Root / Shizuku 状态，并增量同步新安装或卸载的应用列表。

## 从源码构建

### 1. 环境准备
- JDK 17
- Android SDK（API 35）
- Gradle Wrapper（仓库已内置）

### 2. 编译与单元测试

```bash
# 运行单元测试
./gradlew testDebugUnitTest

# 构建 R8 优化 Release APK（未配置签名时默认使用 debug keystore）
./gradlew assembleRelease
```

产物位于：`app/build/outputs/apk/release/app-release.apk`

### 3. 配置正式签名（可选）

在项目根目录创建 `keystore.properties`（已被 `.gitignore` 忽略，**切勿提交到仓库**）：

```properties
storeFile=path/to/your-release.jks
storePassword=YOUR_STORE_PASSWORD
keyAlias=YOUR_KEY_ALIAS
keyPassword=YOUR_KEY_PASSWORD
```

或通过环境变量传入：`PERMGUARD_STORE_FILE`、`PERMGUARD_STORE_PASSWORD`、`PERMGUARD_KEY_ALIAS`、`PERMGUARD_KEY_PASSWORD`。

### 4. GitHub Actions 自动构建与发布

仓库已内置 [build.yml](.github/workflows/build.yml)：
- 每次推送到 `main`、发起 PR 或手动触发时，自动执行 `testDebugUnitTest` + `assembleRelease`，并上传 `PermGuard-release-apk` 构建产物（保留 30 天）。
- 推送形如 `v1.0.1` 的标签时，自动创建 GitHub Release 并挂载 `PermGuard-v1.0.1.apk`。
- 如需 CI 自动使用正式签名，在仓库 **Settings → Secrets and variables → Actions** 中添加以下 4 个 Secrets（未配置时自动退回 debug 签名）：
  - `PERMGUARD_KEYSTORE_BASE64`（`.jks` 文件的 Base64 编码）
  - `PERMGUARD_STORE_PASSWORD`
  - `PERMGUARD_KEY_ALIAS`
  - `PERMGUARD_KEY_PASSWORD`

## 技术栈

- **Kotlin** `2.3.0` / **AGP** `8.7.3` / **JDK 17**
- **Jetpack Compose**（BOM `2026.02.01`）+ **Material 3**
- **Liquid Glass**：`io.github.kyant0:backdrop:1.0.4`
- **Shizuku**：`dev.rikka.shizuku:api:13.1.5` / `provider:13.1.5`
- **Xposed API**：`de.robv.android.xposed:api:82`（`compileOnly`）
- **序列化与异步**：`kotlinx-serialization-json`、`kotlinx-coroutines-android`

## 开源许可

本项目基于 [GNU General Public License v3.0 (GPL-3.0)](LICENSE) 开源。

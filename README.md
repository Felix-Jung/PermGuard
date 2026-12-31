# PermGuard 轻权限

<p>
  <strong>轻量级 Android 权限管控、NOIR 静态隐私扫描与追踪域名实时黑洞工具。</strong><br />
  面向希望替代重型系统套件、专注于<strong>权限控制、隐私审计、追踪拦截与活动记录</strong>的用户。<br />
  支持 <strong>Root + Xposed（LSPosed / Vector）完整模式</strong>，也兼容 <strong>Shizuku 免 Root 增强模式</strong>。
</p>

<p>
  <a href="https://github.com/Felix-Jung/PermGuard/releases/latest"><img alt="Latest Release" src="https://img.shields.io/github/v/release/Felix-Jung/PermGuard?color=4353E8" /></a>
  <a href="https://github.com/Felix-Jung/PermGuard/actions/workflows/build.yml"><img alt="Android CI" src="https://github.com/Felix-Jung/PermGuard/actions/workflows/build.yml/badge.svg" /></a>
  <img alt="Android API 29+" src="https://img.shields.io/badge/Android-10%2B%20(API%2029)-3DDC84?logo=android&logoColor=white" />
  <img alt="Kotlin 2.3" src="https://img.shields.io/badge/Kotlin-2.3.0-7F52FF?logo=kotlin&logoColor=white" />
  <img alt="License GPL-3.0" src="https://img.shields.io/badge/License-GPL--3.0-blue" />
</p>

---

## 核心特性

- **双层权限控制模型**
  - 设置「允许 / 仅前台 / 返回空」时**不自动**执行 `pm grant`，未授权的运行时权限仍按 Android 原生逻辑弹窗询问，由 `system_server` 策略层作为上限兜底。
  - 仅「拒绝」会执行 `pm revoke`，并在系统设置与模块规则不一致时明确标记 `拒绝(冲突)` 与再次撤回入口。
- **NOIR 静态隐私扫描 & 追踪域名实时黑洞**（深度整合 NoirGuard）
  - 独立一级 **「扫描」** Tab（同时在首页「防护能力与策略」与「应用」页右上角提供直达入口），离线流式解析全机 APK 中的追踪/广告 SDK 与上报域名，给出风险评分、高频 SDK 筛选、全局域名库、分类统计与整改建议。
  - 扫描结果**本地保存**，支持**增量扫描**（只重扫新装或更新过的应用）与完整重扫；自动提示上次扫描后新安装/更新的应用，并可一键**导出文字报告**。
  - 支持 **一键批量拦截全部追踪域名**（自动跳过 Google 核心组件与个人白名单），并在检测到 Vector/LSPosed CLI 时**自动把目标应用加入作用域**；点击任一应用可直达详情页并**自带扫描报告**。
  - 支持按应用手动增删黑洞规则（域名后缀与 `host/path` 前缀）和放行白名单，在进程内拦截 `InetAddress` / `URL` / `Socket` / `OkHttp3` 请求；界面实时读取真实作用域，明确区分 `已生效` 与 `未勾作用域`。
  - 拦截事件本地归档保留 7 天（不再随系统日志滚动丢失），「记录」页新增「追踪拦截」筛选。
- **防探测的规则下发**
  - 追踪黑洞与防摇一摇规则不再写入任何应用都能读取的 `Settings.Global`；被注入的应用只能通过系统服务、按自身 UID 查询到**属于自己的规则**，无法窥探其他应用的配置，升级后自动清理旧版残留键。
- **系统框架级 Hook（单一 `android` 作用域）**
  - **AppOps 管控**：覆盖 `noteOperationUnchecked`、`startOperationUnchecked`、`noteProxyOperation`、`checkOperationImpl`。
  - **应用列表隐藏**：保护 Google 核心框架组件与用户白名单，避免一键收紧导致应用闪退或无法启动。
  - **剪贴板读写防护**：支持前后台策略拦截与事件记录。
  - **虚拟定位与地图选点**：适配 Android 12–17（覆盖 `LocationManagerService` 与 `LocationProviderManager`），内置纯 Compose 瓦片地图选点与地名搜索。
  - **Android ID 伪装**：支持按应用查看、随机生成、自定义 16 位十六进制 ID 及恢复默认。
- **双引擎防摇一摇 & 分网络防火墙**
  - 通用 `sensorservice` 静音 + 进程内运动传感器过滤（保留光线、距离等日常传感器）。
  - 基于 `iptables` / `ip6tables` 独立链，分别控制单个应用的 Wi-Fi 与移动网络联网权限。
- **模板与批量加固**
  - 内置与自定义权限模板、按应用 / 按权限双视图筛选、5 模式批量操作（允许 / 仅前台 / 返回空 / 拒绝 / 默认）。
  - 一键隐私加固前提供变更预览弹窗，默认跳过 Google 核心框架与自定义白名单。
- **活动统计与审计记录**
  - 24 小时 / 7 天 / 30 天前后台堆叠柱状图、单应用活动详情、高频异常提醒、系统例行事件折叠。
  - 默认仅记录拦截与伪装事件以节省电量；可在「设置 → 记录与数据 → 记录放行访问」中按需开启全量日志。
- **应用内自动更新 & 液态玻璃界面**
  - 内置 GitHub Releases 自动检测更新（每 12 小时静默检查），支持应用内带进度条下载 APK、自动 `.sha256` 完整性校验及一键调起系统安装器。
  - Jetpack Compose + `Kyant0/backdrop` 液态玻璃风格，浅色（瓷白）/ 深色（曜石）双主题与无断层沉浸式 Edge-to-Edge。
  - 6 页常驻 `HorizontalPager` + 可拖拽水滴感 `LiquidBottomTabs` 联动（`概览` · `应用` · `扫描` · `模板` · `记录` · `设置`），R8 混淆压缩后 Release APK 约 **3.5 MB**。

---

## 下载与安装

前往 [**Releases**](https://github.com/Felix-Jung/PermGuard/releases/latest) 页面下载正式签名的 `PermGuard-vX.Y.Z-release.apk`（附带 `.sha256` 校验文件）。

| 运行模式 | 环境要求 | 可用能力 |
| :--- | :--- | :--- |
| **完整模式（推荐）** | Root（KernelSU / Magisk / APatch）+ Xposed（LSPosed / Vector） | 全部功能（AppOps、5 项系统 Hook、NOIR 扫描与黑洞、防火墙、冻结/强停、活动审计） |
| **免 Root 增强模式** | Shizuku 已启动并授权 | AppOps 权限管理等免 Root 能力 + NOIR 离线静态扫描 |
| **基础模式** | 无需 Root / Shizuku | 查看应用信息、引导配置与 NOIR 离线静态扫描 |

> **Xposed 作用域说明**
> - 核心功能（AppOps、隐藏应用列表、剪贴板、虚拟定位、Android ID）：**只需勾选 `系统框架 (android)`** 并重启一次。
> - 按需增强（**追踪域名实时黑洞**、**进程内防摇一摇**）：仅在需要针对特定 App 生效时，在 LSPosed/Vector 中额外勾选该目标 App 即可。
> - 切回前台会自动重新探测 Root / Shizuku 状态，并增量同步新安装或卸载的应用列表。

---

## 从源码构建

### 1. 环境准备
- JDK 17 / Android SDK（API 35）/ Gradle Wrapper（仓库已内置）

### 2. 编译与单元测试

```bash
# 运行单元测试
./gradlew testDebugUnitTest

# 构建 R8 优化 Release APK（未配置签名时自动退回 debug keystore）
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

仓库内置 [build.yml](.github/workflows/build.yml)：
- 推送到 `main` 或发起 PR 时，自动执行 `testDebugUnitTest` + `lintVitalRelease` + `assembleRelease`，并上传 `PermGuard-release-apk`（保留 30 天）。
- 推送 `v*` 标签（或手动 `workflow_dispatch` 填写 `tag`）时，自动强制校验已启用正式签名、标签与 `app/build.gradle.kts` `versionName` 一致，生成 `PermGuard-vX.Y.Z-release.apk` 与 `.sha256` 校验文件并发布（已存在时通过 `--clobber` 幂等覆盖）。
- 如需 CI 使用正式签名，在仓库 **Settings → Secrets and variables → Actions** 中添加：`PERMGUARD_KEYSTORE_BASE64`、`PERMGUARD_STORE_PASSWORD`、`PERMGUARD_KEY_ALIAS`、`PERMGUARD_KEY_PASSWORD`。

## 技术栈

- **Kotlin** `2.3.0` / **AGP** `8.7.3` / **JDK 17**
- **Jetpack Compose**（BOM `2026.02.01`）+ **Material 3**
- **Liquid Glass**：`io.github.kyant0:backdrop:1.0.4`
- **Shizuku**：`dev.rikka.shizuku:api:13.1.5` / `provider:13.1.5`
- **Xposed API**：`de.robv.android.xposed:api:82`（`compileOnly`）
- **序列化与异步**：`kotlinx-serialization-json`、`kotlinx-coroutines-android`
- **静态扫描与黑洞引擎**：内置自研 NOIR 模块（零额外第三方依赖）

## 开源许可

本项目基于 [GNU General Public License v3.0 (GPL-3.0)](LICENSE) 开源。

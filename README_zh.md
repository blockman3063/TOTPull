# TOTPull

[English](README.md) | [简体中文](README_zh.md)

TOTPull 是一个离线 Android 二次验证（2FA）保险库，可从其他应用的私有存储中提取 TOTP、HOTP 与 Steam 种子，帮助你在换机或卸载原客户端后继续自行生成验证码。当源应用使用绑定自身身份的密钥保护秘密时，TOTPull 通过 Xposed 模块在目标进程内完成提取；受支持的明文或密码加密存储也可以通过 root 直接读取；文件、二维码、剪贴板和备份导入则无需 root 或模块即可使用。

## 功能亮点

- **多应用机内提取**：通过 Xposed（LSPosed / LSPatch）进程内提取或独立 root 读取，直接从受支持的验证器与应用中取出种子。
- **广泛的导入与导出**：支持从文件、应用内相机扫码、剪贴板、分享文本与迁移链接导入，兼容 Aegis、2FAS、Stratum、Bitwarden、FreeOTP / FreeOTP+、andOTP、Proton Authenticator、Ente Auth、KeePass、Steam `.maFile` 及通用 CSV/TSV；支持导出为加密或明文备份（含 `.2fas`）、`otpauth://` 文本或 Google 验证器二维码批次。
- **加密备份与本地自动备份**：写出无损的加密 `.totpull`（或明文 `.totpull.json`）备份，完整保留条目、分组、排序与偏好设置；支持定时本地自动备份、保留份数管理与一键还原点恢复。
- **应用锁、回收站与保险库体检**：支持 PIN 码与可选强生物识别解锁、可配自动锁定、禁止截屏、剪贴板定时清除、在锁屏与隐藏模式下屏蔽桌面小组件和快捷磁贴的明文显示，以及加密的 30 天回收站与离线保险库体检。
- **可选多包 Aegis 图标系统**：默认使用简洁的字母徽章，也可同时安装多个可调优先级的图标包——按需从 4 个精选 Aegis 社区源（`aegis-icons`、`delta-aegis-icons`、`aegis-simple-icons`、`aegis-simple-icons-outlined`）手动下载、支持打开管理页时的前台会话缓存预检与手动检查更新，或导入本地 ZIP 压缩包——同时支持按优先级自动匹配发行方、后台图标预加载与逐条自定义选择图标。

## 支持的应用与兼容性

| 应用与包名 | Root 导入 | Xposed 导入 | 无特权导入 | Root 导出 | Xposed 导出 | 无特权导出 |
| --- | :-: | :-: | :-: | :-: | :-: | :-: |
| Riot Mobile<br>`com.riotgames.mobile.leagueconnect` | ❌ | ✅ | ❌ | ❌ | ❌ | ❌ |
| Steam<br>`com.valvesoftware.android.steam.community` | ❌ | ✅ | ✅ `.maFile` | ❌ | ❌ | ❌ |
| Google Authenticator<br>`com.google.android.apps.authenticator2` | ❌ | ✅ | ✅ 二维码 | — | — | ✅ 二维码 |
| Aegis<br>`com.beemdevelopment.aegis` | ✅ 密码 | ✅ 解锁 | ✅ JSON | — | — | ✅ JSON |
| Microsoft Authenticator<br>`com.azure.authenticator` | ✅ | ✅ | ❌ | — | — | ❌ |
| Bitwarden 验证器<br>`com.bitwarden.authenticator` | ✅ | ✅ | ✅ JSON | — | — | — |
| Bitwarden<br>`com.x8bit.bitwarden` | ❌ | ✅ 解锁 | ✅ | — | — | ⚠️ |
| Stratum<br>`com.stratumauth.app` | ✅ | ✅ | ✅ JSON | — | — | ✅ otpauth / Steam |
| FreeOTP<br>`org.fedorahosted.freeotp` | ❌ | ⚠️ 2.x | ✅ JSON | — | — | — |
| FreeOTP+<br>`org.liberty.android.freeotpplus` | ✅ | ✅ | ✅ JSON | — | — | — |
| 2FAS Auth<br>`com.twofasapp` | ❌ | ✅ | ✅ `.2fas` | — | — | ✅ `.2fas` |
| Authy 27.7.2<br>`com.authy.authy` | ❌ | ✅ | ⚠️ 转储 | — | — | — |
| andOTP<br>`org.shadowice.flocke.andotp` | ❌ | ✅ 解锁 | ✅ JSON | — | — | — |
| Proton Authenticator<br>`proton.android.authenticator` | — | — | ✅ JSON | — | — | — |

图例：

- `✅` 该路径已完整适配。
- `⚠️` 可用但需注意：Bitwarden 导入 Steam 链接会得到错误类型的验证码；Authy 只能取出存储中已经解开的条目；FreeOTP 2.x 需要通过 Xposed 模块捕获新添加的令牌或使用备份密码解锁后读取，早已以硬件密钥封存的旧令牌仍无法导出。
- `❌` 受目标应用自身限制：密文离开所属进程无法解密，或客户端没有提供导入/导出通道。
- `—` 本软件尚未实现该路径（机内提取，或向该应用的专用导出）。

独立 root 导入（无需 Xposed 模块）支持 Microsoft Authenticator、Aegis（需保险库密码）、FreeOTP+ 3.8、Stratum（未设置数据库密码时）以及 Bitwarden 验证器。对于使用 keystore 或加密数据库的其他应用，单靠 root 无法解开磁盘文件；但在开启快速通道后，root 可在模块首次读取成功后直接复用缓存快照。各应用的技术细节与提取机制请参阅 [提取原理与细节](docs/extraction_zh.md)。

## 环境要求

- Android 8.0+（API 26）
- 机内提取时，对应源应用已安装并登录（部分应用需处于解锁状态）
- 进程内提取需要兼容 Xposed 的框架：
  - **LSPosed**（需 root）
  - **LSPatch**（无 root）——给每一个要导入的源应用打补丁

在 Xposed 管理器中，请**仅**勾选受支持的源应用包名，不要勾选系统框架或无关应用。完整的作用域列表与具体提取机制请参阅 [提取原理与细节](docs/extraction_zh.md)。

## 技术文档

- [提取原理与细节](docs/extraction_zh.md) — 完整 Xposed 作用域列表、root 与 Xposed 传输机制、应用排序规则、14 款应用的逐项技术说明，以及目标应用内注入浮层机制。
- [架构与内部实现](docs/architecture_zh.md) — 统一解析器、传输面板与导航栈、`.totpull` 备份与本地自动备份内部机制、支持格式清单、Steam 链接方言、存储安全、应用锁与界面交互细节。

## 构建

```sh
./gradlew :app:assembleDebug
```

产物：`app/build/outputs/apk/debug/app-debug.apk`。

运行单元测试：

```sh
./gradlew :app:testDebugUnitTest
```

`keystore/` 中的调试密钥库使用标准的公开 Android 调试密钥（`android` / `android`），仅用于让新克隆的仓库无需额外配置即可编译，切勿用于正式发布。正式签名会在设置了 `TOTPULL_KEYSTORE_PATH`、`TOTPULL_KEYSTORE_PASSWORD`、`TOTPULL_KEY_ALIAS` 和 `TOTPULL_KEY_PASSWORD` 环境变量时读取它们。

## 法律声明

本工具从你安装的应用、在你拥有的设备上、为你控制的账户提取秘密。请仅用于自己的账户。

Riot 与 Valve 的服务条款可能不允许修改其客户端。这一风险需要你自行评估。

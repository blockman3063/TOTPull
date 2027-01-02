# 架构与内部实现

[English](architecture.md) | [简体中文](architecture_zh.md) | [返回 README](../README_zh.md)

本文档记录 TOTPull 的导入导出管线、`prism_ui` 传输面板与动效、`.totpull` 私有备份与本地自动备份、受支持的第三方格式、Steam 深链方言、保险库存储安全、应用锁与隐私控制、预测性返回处理以及设置页架构。

## 导入与导出内部机制

### 统一解析器

文件、剪贴板、分享文本、`otpauth://` / `otpauth-migration://` 深链以及相机扫码，都会进入同一套解析器：

- 在格式允许时，结构化导入也接受有效的短 Base32 秘密。
- 无法识别的 JSON 会递归遍历嵌套的秘密字段。
- CSV/TSV 会识别更多 OTP 列名。
- 导出内容会在解开常见 JSON/XML 转义后扫描内嵌的 `otpauth://` URI。
- 重复的秘密会保留；去重是单独的保险库工具。
- 导入时若跳过 Yandex 或 mOTP 行，会明确提示跳过数量。

### 导出面板、传输挑选器与导航栈

- **导出全部面板**：从设置 → 数据与备份、验证码溢出菜单、保险库工具、多选底栏以及分组导出打开 `prism_ui` 底栏面板。面板把 **导出全部** 和候选条目数量固定在顶部，突出的 **TOTPull 加密备份** 卡片以及带格式胶囊和简短说明的备份文件、迁移分组在下方滚动。
- **右侧箭头规则**：右侧箭头只出现在会打开子菜单的行上：**从应用导入** 保留箭头；该列表里只有可提取且支持 root 的应用，才会在进入三级导入方式页前显示箭头。文件格式行和 Xposed/Root 导入方式行会直接开始对应操作。
- **导出二级页过渡**：点按导出格式后仍留在同一张面板里，并以 `prism_ui` 横向滑动、下层变暗和高度过渡推入二级传输挑选页；圆形返回按钮和嵌套预测性返回会回到格式列表。若所选模式没有可导出条目，TOTPull 会提示没有可导出的条目，并留在格式列表。
- **传输挑选器布局与高度规则**：
  - 按字母顺序展示，底部固定实时多词搜索框，弱化显示不支持的行，并带已在保险库标记，以及至少勾选一条后才可点的取消 / 确认一行按钮。
  - 每一项都是紧凑的两行：发行方或名称旁边是行内类型胶囊，下一行是账号与来源。
  - 标题和摘要留在顶部，条目列表在中间，**全选 / 反转 / 仅新增** 胶囊放在底部控制区，紧挨取消 / 确认和搜索框上方，所有可点控件都在拇指范围内。
  - 条目很少的挑选页，包括一条的剪贴板、扫码、Steam 或 Riot 导入，会按内容收紧高度，底部控件上方不会留出大块空白。条目很多时面板最高长到 `640.dp` 再滚动。
  - 输入搜索词后会锁住筛选前的高度，面板不会跟着跳动，筛出的条目仍贴在胶囊、取消 / 确认和搜索框正上方，导出二级页筛到一条时也一样。
  - 确认后按原始输入顺序返回所选条目。传输请求在面板打开时立刻消费，已处理的导入 Intent 也会清掉，因此用返回关掉面板后再切换语言，不会重新弹出上一次的挑选页。
- **应用内导入导航栈**：
  - **从剪贴板导入**、**扫码导入**、**从文件导入** 和 **Root 导入** 会留在已打开的导入面板里，并以与导出二级页相同的 `prism_ui` 横向滑动、下层变暗和高度过渡，推入嵌套的 **导入确认** 页。
  - 圆形返回按钮、取消和嵌套预测性返回会回到刚才那一级导入页（**添加**、文件格式或应用导入方式页），再按返回会继续逐级退回 **从应用导入**、**添加**，然后关闭面板。
  - 离开 TOTPull 去打开外部 Xposed 应用或 **新建条目** 时，仍会先关掉导入面板，这样验证码列表上的等待横幅不会被挡住。
  - Xposed 探测带回条目后，TOTPull 会在同一条导入栈上重新打开嵌套的 **导入确认**：Steam、Riot 和 Google Authenticator 按返回会走 **导入确认 → 从应用导入 → 添加**；Aegis 或 Microsoft Authenticator 的模块直读则走 **导入确认 → 应用导入方式页 → 从应用导入 → 添加**。
  - 导入面板已关闭、也没有待恢复的 Xposed 返回时，外部深链或分享 Intent 仍会用弹簧上滑打开独立的传输面板。
  - 打开导入、进入 **从应用导入** 和提取方式页，再用预测性返回逐级退出时，面板使用自身的高度过渡，外层不再叠加尺寸动画。

### 验证码页悬浮坞、触感反馈与拖拽动效

验证码页的悬浮坞贴近手势导航小白条。开启震动反馈后，点按验证码或设置、在坞上拖过中线、甩动切到另一页，以及点按 **+**，都会触发一次短促的硬件震动。长按拖动手柄时，卡片会以弹簧动画放大并抬起阴影，底部坞条下沉，**+** 按钮在原位缩小隐藏。松手后，悬浮卡片飞回槽位，先略微缩小再回弹到原尺寸。手指抬起以及落位期间，坞条和 **+** 按钮都保持隐藏；卡片落回槽位后，坞条回来，**+** 按钮再以缩放和淡入回到原位。

## TOTPull 私有备份与本地自动备份

### 私有备份格式（`.totpull` / `.totpull.json`）

- **加密 `.totpull`**：JSON 外壳，字段为 `format: "totpull-backup"`、`version: 1`、`encrypted: true`。内部文档用 scrypt（`N=32768`、`r=8`、`p=1`、32 字节盐、32 字节密钥）派生，再用 AES-256-GCM 加密（12 字节 IV、128 位标签）。
- **明文 `.totpull.json`**：同一份文档，`encrypted: false`。

明文文档按自定义保险库顺序完整保留：

- 每条记录的全部字段：`id`、`name`、`issuer`、`group`、`note`、`secret`、`type`、`algorithm`、`digits`、`period`、`counter`、`pin`、`usageCount`、`lastUsedAt`、`pinned`、`iconKey`、`sourcePackage`、`sourceLabel`。
- 分组方式（`groupMode`：`source`、`folder` 或 `none`）。
- 排序方式（`sortMode`：`custom`、`name`、`account`、`recent`、`usage`、`group`）以及排序方向（`sortDescending`）。
- 已折叠的分组（`collapsedSections`）。
- 显示与行为偏好：主题、动态取色、AMOLED 深色、隐藏验证码、下一码预览、安全屏幕、触感反馈。

导入时，确认要加入的行之后，TOTPull 会询问是 **恢复布局和顺序**，还是 **仅导入条目**。恢复布局会应用分组、排序、折叠状态和偏好。保险库原本为空时，自定义顺序会按备份 1:1 还原；若是合并，则按备份中的顺序把导入行追加到现有列表后面。

新建加密导出或自动备份口令时，TOTPull 会实时显示强度提示；解密已有备份时不显示该提示，也不会因此被拦住。

### 本地自动备份

**设置 → 数据与备份** 提供精简的三行 **本地自动备份** 分组：**自动备份设置**、**立即备份** 与 **还原点**：

- **自动备份设置**：打开 `prism_ui` 底栏面板，可在其中选择周期（**关闭**、**每天**、**每 3 天**或**每周**）、设置/更改/清除备份口令、配置保留份数（**保留备份数**：**3**、**5** 或 **10** 份，默认 **5**），以及管理存储文件夹。尚未保存口令时打开 **自动备份设置**，会通过 `AutoBackupPolicy.settingsEntryAction` / `UiBridge.Host.onSetAutoBackupPassphraseThen` 先弹出带实时强度提示的口令设置对话框；仅在成功保存有效口令后自动进入设置面板（取消则停留在原界面），在面板内确认清除口令后会立即关闭该面板。文件默认写入应用托管的备份目录（`getExternalFilesDir("backups")`，外部存储不可用时回退到 `filesDir/backups`），不必先通过存储访问框架选文件夹；仍可用 **选择自定义文件夹** 指向 SAF 目录，并用 **恢复默认文件夹** 回到应用托管目录。
- **定时执行**：定时任务走可持久化、且不要求网络的 `JobScheduler`；`AutoBackupJobService` 会在后台线程执行每次到期检查。
- **立即备份**：通过 `AutoBackupManager` 立刻写出加密 `.totpull`，跳过周期等待，并写入完整保险库布局（`groupMode`、`sortMode`、`sortDescending`、`collapsedSections`）及显示与行为偏好，同时在摘要中报告最近一次成功、跳过或错误（包括 Keystore 失效和 SAF 权限被撤销）。
- **还原点**：打开 `prism_ui` 底栏面板，按时间倒序列出已保存的 `.totpull` 快照及其时间戳与文件大小；点按快照会优先用已保存的口令自动解密并进入还原确认（未保存口令或口令不匹配时转为手动输入密码弹窗），也可在面板中逐条删除旧快照。

## 标准与第三方格式

### 导出格式（整个保险库，或某一个来源分组）

- TOTPull 加密备份（`.totpull`）
- TOTPull 明文备份（`.totpull.json`）
- 加密的 Aegis JSON
- 明文 Aegis JSON — 可由 Aegis 自己导入
- **2FAS 加密与明文 `.2fas` 备份**（`ExportFormats.TWOFAS_ENCRYPTED` / `ExportFormats.TWOFAS_PLAIN`）— 由 `TwoFasVault.exportEncrypted` 与 `TwoFasVault.exportPlain` 按 schema v4（`schemaVersion: 4`）生成，支持 TOTP、HOTP 与 Steam（`tokenType`），并将 `entry.group` 确定性映射为 2FAS 的 `groups` / `groupId`。加密 `.2fas` 使用 PBKDF2-HMAC-SHA256（10,000 次迭代）派生 256 位密钥，并通过 AES-256-GCM（128 位标签）加密 `servicesEncrypted` / `groupsEncrypted`，加密完成后会清零明文 JSON 字节缓冲与派生密钥。
- `otpauth://` 文本 — 每行一条 URI
- 深链 — 通过系统应用选择器发送 `otpauth-migration://offline?data=…`。Google 的迁移 protobuf 每条链接最多十条，因此会先分批，再让你选择一批。字段编号遵循 Google 官方结构：`1 secret, 2 name, 3 issuer, 4 algorithm, 5 digits(SIX=1/EIGHT=2), 6 type(HOTP=1/TOTP=2), 7 counter`。几乎没有验证器为迁移协议注册处理程序；Google Authenticator 和 Aegis 只把它当二维码读取，TOTPull 自己会出现在列表中，便于往返。Steam 令牌没有迁移表示，因此不会进入这一模式。
- **Google 验证器二维码** — 同一套迁移载荷画成二维码，每页十条。
- 单条 **发送到验证器**（条目菜单）— 把一条 `otpauth://` 深链交给你选择的验证器。从未注册该协议的验证器（尤其是 Google Authenticator）不会出现，这类应用请改用二维码导出。

### 无特权导入格式（无需 root，无需模块）

- 加密或明文的 Aegis JSON
- `otpauth://` 文本，包括嵌在 JSON、XML 或 HTML 里的 URI
- Google 迁移深链与二维码，包括多页批次
- 应用内相机扫描单条 `otpauth://` 和 Google 迁移二维码
- 2FAS 明文 `.2fas` JSON，以及带密码的 `.2fas`（`servicesEncrypted`，可选 `groupsEncrypted`；PBKDF2-HMAC-SHA256、10000 次迭代、AES-256-GCM）
- Stratum / Authenticator Pro JSON（`Authenticators[]`）
- Proton Authenticator JSON（`entries[].content.uri`）
- FreeOTP / FreeOTP+ JSON（`tokens[]`）
- Bitwarden JSON（`items[].login.totp`）和 CSV（`login_totp`）
- andOTP JSON
- Steam `.maFile`（`shared_secret` 为 base64）
- Ente Auth 明文 `.txt`（`otpauth://` 行）和 `.json`（`rawData` / `codes`）
- KeePass / KeePassXC / KeePassDX 的 XML（`<KeePassFile>`）与 CSV
- 带 OTP 列的通用 CSV / TSV（KeePassXC、1Password、表格）
- 单独的 base32、hex 或 base64 秘密

已加密的 Ente Auth 导出会被识别，并以本地化提示要求改用明文 `.txt` 或 `.json` 导出。TOTPull 不会弹出 Ente 导出密码输入框。

**从文件导入**会在 `prism_ui` 面板中列出这些格式，搜索框固定在底部。

### Steam 条目与 deeplink 方言

Steam 的 5 位验证码没有标准 `otpauth` 表示，各验证器说法不一：

- `otpauth://steam/...` — TOTPull 导出的格式；Stratum（Authenticator Pro）和 TOTPull 自己能识别。Bitwarden 的解析器忽略这个 host，因此它不会出现在选择器里。
- `otpauth://totp/Steam:...&issuer=Steam` — 常见约定（Aegis 按此导出），但 Bitwarden 会导入**错误**：生成的是数字码，而不是 Steam 的 5 位字母数字集合（截至 2026-06 仍未修复，steamguard-cli#468）。KeePassXC / gopass 还额外要求 Bitwarden 会忽略的 `encoder=steam` 参数。
- `steam://SECRET` — Bitwarden 唯一的 Steam 格式。**Bitwarden Authenticator** 应用能读取它（密码管理器本身已去掉手输字段），因此对 Bitwarden，条目菜单提供 **复制 Bitwarden Authenticator 密钥**：把 `steam://<secret>` 放到剪贴板，供那边粘贴或导入。深链项对 Stratum 一类验证器仍然可用。
- **扫码导入** — 应用内相机可读取单条 `otpauth://` 二维码和 Google 迁移二维码（含每页十条的批次），这样可以从任何把条目导出为图片的验证器拉进来，不必再走文件或剪贴板。

## 保险库存储与安全

- **加密保险库与回收站文件（`vault.bin`、`trash.bin`）**：保险库条目以单个 AES-256-GCM 密文（`vault.bin`）写在应用私有目录；软删除条目由 `TrashStore` 通过 Android Keystore 别名 `totpull_trash_key_v1`（AES-256-GCM 与临时文件原子写入）单独持久化到 `trash.bin`。密钥存放在 Android keystore，把文件拷出设备后无法解密；更改包名会改变 uid 进而改变密钥，改名后的构建会从空状态开始。
- **内存清零**：保险库读写结束后，`TotpStore` 会清零明文缓冲；`TrashStore` 在读写 `trash.bin` 后同样会清零解密与序列化明文缓冲。`TotpullBackup` 在加密 `.totpull` 的编码和解码后会清零明文文档和派生密钥，`TwoFasVault.exportEncrypted` / `decrypt` 会清零明文 JSON 缓冲与派生密钥，`AutoBackupPasswordCipher` 在封装或打开自动备份口令后会清零包装与解包缓冲。
- **云备份与迁移排除**：清单设置了 `allowBackup="false"`，并在 Android 12+ 通过 `dataExtractionRules` 与 `fullBackupContent` 排除全部域，因此云备份和设备间迁移都无法拷走保险库或偏好文件。
- **损坏处理**：如果 `vault.bin` 或 `trash.bin` 变得无法读取，`TotpStore` 与 `TrashStore` 会置位读取失败标志并拒绝用空列表覆盖文件。内容无法从 TOTPull 恢复，但在系统设置中清除本应用数据会去掉损坏的文件和密钥，之后可以重新导入；若曾经用提取方式导入，原始源应用里仍保有副本。
- **启动 Base32 规范化**：启动时保险库会规范化一次：旧版本被二次编码的秘密会改写成规范 base32，这样导出和去重使用的值与生成验证码时一致。

## 隐私、应用锁与保险库操作

### 应用锁与生物识别

- **PIN 与持久化锁定**：**应用锁**位于 **设置 → 隐私与显示**。开启时需要设置 4 到 8 位 PIN，仅以加盐的 PBKDF2-HMAC-SHA256 哈希保存。PIN 校验在主线程之外执行。失败次数会跨进程重启保留：连续失败 5 到 7 次冷却 30 秒，8 到 9 次冷却 2 分钟，10 次及以上冷却 5 分钟。若系统时间被回拨，剩余锁定时间会被钳制在这 5 分钟上限内。
- **锁屏页与无障碍隔离**：冷启动后，或超过可配置的自动锁定时间（**立即**、30 秒后、1 分钟后或 5 分钟后）后，TOTPull 会显示全屏 `prism_ui` 锁定页。锁定页显示期间，验证码列表、设置、底栏面板和对话框都会卸载，因此 TalkBack 和无障碍转储只能看到锁定页。
- **生物识别**：设备已录入生物识别时，可选指纹/面容解锁走 `BiometricPrompt`；API 30+ 要求 `BIOMETRIC_STRONG`。首次开启应用锁并确认新 PIN 后（无论从设置还是首次引导进入，仅更改现有 PIN 时不触发），`AppLockBiometricPromptPolicy.shouldOfferAfterPinSetup` 会检查生物识别可用性，并通过 `HostDialogOverlay` 中的 `prism_ui` `FlAlertDialog` 询问是否同时开启生物识别解锁。无论从该弹窗还是设置开关开启生物识别解锁，都必须先完成一次实时生物识别验证（`enableAppLockBiometricWithVerification`）；取消或失败则保持关闭。开启生物识别解锁后，锁定页与再次验证面板都会在打开时自动优先弹出一次生物识别提示（同时保留 PIN 回退）。
- **“立即”自动锁定的单次防误锁抑制**：将 **自动锁定** 设为 **立即** 时，由 Xposed 源应用导入、相机扫码、条目/分组编辑或文件/文件夹选择器引起的短暂离屏返回，会通过带 3 分钟上限的单次抑制窗口避免误锁；而按 Home 键、切换最近任务或息屏等正常退到后台仍会立即锁定。配置变更（`isChangingConfigurations()`）以及切换语言引发的显式 `recreate()` 在 `onStop()` 中不会记录后台时间（也不会留下单次抑制窗口），因此切换语言后保持解锁，而紧接着按 Home 键仍会立即锁定。结束 `MainActivity`（例如从验证码列表按返回键回到桌面）会清除残留的单次抑制，因此下次启动会立即锁定。切换主题或语言导致的界面重建不会清除该窗口。
- **敏感操作再验证与二级界面**：开启应用锁后，**导出全部** / 备份导出、分组导出（`EditGroupActivity.EXTRA_EXPORT_GROUP`）、**立即备份**、**清空回收站** 和 **清除保险库** 都需要用 PIN 或强生物识别再次验证。若保险库处于锁定状态，编辑条目、编辑分组和扫码界面会回到该锁定页，冷启动直接打开这些界面时也一样。

### 截屏屏蔽、剪贴板、回收站、保险库体检与保险库操作

- **禁止截屏**：按 `secure_screen` 偏好，在验证码列表、设置、锁定页、Compose 条目编辑、分组编辑和扫码界面统一加上 `FLAG_SECURE`。
- **剪贴板与撤销**：点按卡片会复制当前验证码并提示 **已复制验证码**，Toast 不会回显明文 OTP 数字。**设置 → 隐私与显示 → 清除已复制的验证码**可在 **30 秒后**、**60 秒后**清除该剪贴板内容，或选择 **关闭**；若你之后复制了其他内容则不会覆盖。保险库写入失败时，内存中的列表会回滚到先前快照。删除条目，以及因复制而推进 HOTP 计数器时，会显示 `prism_ui` 撤销横幅，五秒内可恢复先前状态。
- **回收站（`TrashEntry`、`TrashStore`、`TrashSheet`）**：删除条目（单条、多选或分组删除）时会将副本连同 `deletedAt` 时间戳写入 `trash.bin`。条目保留 30 天（`TrashEntry.RETENTION_DAYS = 30`），并在启动和后续回收站操作时自动清除过期项。点按 5 秒删除横幅上的 **撤销** 会调用 `removeUndoIdsFromTrash` 从回收站同步移除已恢复的条目 ID，避免回收站残留。**设置 → 数据与备份 → 回收站** 会打开 `TrashSheet`（按删除时间倒序展示并显示剩余天数徽章），支持单条 **恢复**（若 `TotpStore.save` 失败会回滚放回回收站）、单条永久 **删除**，以及 **清空回收站**（需二次确认并经过应用锁再验证，随后删除 `trash.bin` 并清除 Keystore 密钥 `totpull_trash_key_v1`）。
- **离线保险库体检（`VaultHealthPolicy`、`VaultHealthSheet`）**：**设置 → 数据与备份 → 保险库体检** 在内存中执行纯离线检查，不触碰网络或磁盘，输出总体状态（`HEALTHY`、`ATTENTION` 或 `ACTION_NEEDED`）与问题计数，覆盖重复规范秘密（`TotpGenerator.canonicalSecret`）、弱/短密钥（解码不足 10 字节 / `< 80` 位）、缺少发行方、未分组条目，以及安全检查项（应用锁、30 天内近期加密 `.totpull` 备份、本地自动备份），并提供直接跳转到 **去重**、**打开应用锁** 或 **立即备份** 的快捷操作。
- **备份提醒**：保险库有条目且尚未保存加密 `.totpull` 备份，或上次加密备份已超过 30 天时，验证码列表会显示备份提醒，**数据与备份**会显示 **上次加密备份**。
- **分享二维码清理**：分享二维码图片时会写入缓存文件、授予临时读取 URI，并在 `EXTRA_TEXT` 中放入简短说明，而不是原始 `otpauth://` URI。临时二维码文件随后会被清理。
- **Compose 对话框（`HostDialogs`）与列表操作**：密码、进度、恢复布局和重命名分组提示使用 `prism_ui` Compose 对话框（`HostDialogs`），不再使用旧版 Material 警告框。多选可以置顶或取消置顶所选行。去重确认会列出将保留的条目。TalkBack 标签覆盖验证码列表操作。来源分组可从原应用重新同步。

### 多包 Aegis 图标系统

- 验证码卡片默认使用字母徽章。**设置 → 外观与语言 → 图标包** 会打开全屏 `prism_ui` **图标包** 子页面（`IconPackManagerPage` / `AppearanceL3Page.ICON_PACKS`，带圆形返回按钮与跟手预测性返回），支持同时安装并管理多个共存的 Aegis 图标包，并可通过存储访问框架执行 **导入本地 ZIP**。
- **多包存储与旧版迁移（`IconPackRegistry`、`IconPackManager`）**：已安装的图标包分别存放在应用私有目录 `filesDir/icon_packs/<packId>/`（包含 `meta.json` 与解压后的图标文件），优先级顺序以原子写入方式持久化在 `filesDir/icon_packs/registry.json`。首次访问时，系统会自动将旧版单包目录 `filesDir/icon_pack/` 无损迁移至多包结构。
- **4 个精选在线预设源**：`IconPackRegistry.PRESET_SOURCES` 内置来自 `beemdevelopment/aegis#icon-packs` 的 4 个社区图标包：`aegis-icons`（`aegis-icons/aegis-icons`）、`delta-aegis-icons`（`Delta-Icons/aegis`）、`aegis-simple-icons`（`alexbakker/aegis-simple-icons`）与 `aegis-simple-icons-outlined`（`michaelschattgen/aegis-simple-icons-outlined`）。`IconPackManager.downloadPresetPack` 与 `checkPresetPackUpdate` 通过 GitHub Releases API 解析带版本号的发行 ZIP 资产（`selectReleaseAsset`）及 SHA-256 摘要（`compareVersions`），若已安装包已与最新版本一致则跳过重复下载。
- **优先级拖拽调序、前台预检更新与“添加图标包”面板（`IconPackManagerPage`、`IconPackManagerOverlays`）**：已安装包按 `#1`、`#2`……序号徽章展示，每行右侧提供单个 `≡`（`ic_menu`）手柄（`InstalledPackCard`）：点按整张卡片任意位置（含右侧 `≡` 手柄）均会打开锚定于该 `≡` 手柄的 `FlClashPopoverMenu`（`FlPopoverMenu`，传入 `anchorIconRes = R.drawable.ic_menu`），长按拖动右侧 `≡` 手柄则调整优先级（`IconPackInstalledReorderList` 与 `IconPackDragOverlay`），完整复用 `CodesScreen` 的 `animateItem` 落位弹簧（`Spring.DampingRatioNoBouncy`、`Spring.StiffnessMediumLow`）、`LongPress` / `TextHandleMove` 触感反馈与悬浮 `DragOverlay` 物理动效（弹簧抬起放大至 `1.045f` 并升起 `22f` 阴影，松手后对齐 `withFrameNanos` 执行弹簧飞回、`0.955f` → `1.00f` 微缩回弹与阴影消退后再提交 `reorderPacks`）。打开 **图标包**、**添加图标包** 或某个在线预设包的菜单时，会在前台自动执行一次会话级缓存的更新预检（`ensureOnlineChecked` / `openMenu`，结果缓存在 `packCheckResults`）：**添加图标包** 面板的 `PresetSourceRow` 在已是最新时仍保留置灰的 **已是最新** 胶囊按钮，而已安装包的弹出菜单仅在 `checkResult?.state == UpdateCheckState.UPDATE_AVAILABLE` 时显示 **更新** 项（已是最新、检查中或未检查时隐藏该项，仅显示 **检查更新** 与 **移除图标包**）。顶部工具栏提供覆盖全部已安装在线预设包的手动 **检查全部更新**（`checkAllOnline`）和 `+` **添加图标包** 按钮，打开托管 4 个 Aegis 预设在线源（下载期间展示含百分比与字节数的 `IconPackProgressCard` 实时进度条以及解压状态指示，并通过 `actionsEnabled` 锁定并发操作）与 **导入本地 ZIP**（`importFromUri`）的 `AddIconPackSheetContent` 底栏面板。
- **多包优先级解析、8 MB `LruCache`、首帧同步读取与后台预加载**：`IconPackRegistry.resolvePackIcon`（及 `IconPackManager.resolvePackIcon`）会优先按带包名限定的 `iconKey`（`packId::filename`，通过 `encodeIconKey` / `parseIconKey` 编解码）精确定位对应图标包；若为旧版未限定文件名，则按优先级顺序依次查找已安装包；未指定或未命中时按优先级顺序对发行方执行自动匹配（`AegisIconPack.matchIssuer`，忽略大小写并支持 `github.com` 等域名主干），首个命中的图标包生效。SVG 图标由 AndroidSVG 渲染并写入按 `packId::filename@sizePx`（`buildBitmapCacheKey`、`loadIconBitmapForPack`）索引的 8 MB `LruCache<String, Bitmap>`，配合无锁 `@Volatile` `loadedPacksSnapshot`（`peekLoadedPacks` 及快照内 `ConcurrentHashMap`）避免跨包文件名冲突。零磁盘 I/O、无锁同步的 `peekCachedIconBitmap` 与 `peekCachedIconBitmapForPack` 可在首帧直接为 `IssuerBadge`（`CodesScreen`，`38.dp`）、`EditIconSelectorRow`（`EditScreens`，`36.dp`）和 `IconPickerPreview`（`IconPickerSheet`，`40.dp`）提供已解码位图；同时 `CodesPage` 在条目或图标包版本变化时于 `Dispatchers.IO` 调用 `IconPackManager.preloadVaultIcons` 预解码 `36.dp` / `38.dp` / `40.dp` 图标，消除页面切换、编辑条目及 `IconPickerSheet` 打开时的图标闪烁。
- **多包自定义图标选择器（`TotpEntry.iconKey`、`IconPickerSheet`）**：每个条目可保存可选的 `iconKey`，并持久化到 `vault.bin` 与 `.totpull` / `.totpull.json` 备份中。在 `EditEntryActivity` 中点按 **图标** 行会打开 `IconPickerSheet`，以虚拟化 4 列 `LazyVerticalGrid`（`ICON_PICKER_GRID_COLUMNS = 4`）展示图标，顶部为通栏 **自动（按发行方匹配）** 卡片（`IconPickerAutoCard`，用于清除 `iconKey`），底部配有可横向滚动的图标包筛选胶囊（安装 2 个及以上图标包时显示 **全部图标包** 与各包名）以及底部固定的 `ImportSearchBar` 搜索栏，通过 `filterIconPickerItems` / `IconPackRegistry.searchPackIcons` 按图标名称、发行方、分类、文件名或所属图标包名称实时检索。
- 页面关闭时 TOTPull 绝不会在后台自动检查或下载图标包；`INTERNET` 权限仅在打开 **图标包**、**添加图标包** 或某个图标包菜单时于前台执行会话缓存预检，以及在你手动点按 **下载**、**更新**、**检查更新** 或 **检查全部更新** 时使用。

### 首次引导、小组件、磁贴与编辑页

- **首次启动引导（`FirstLaunchOnboardingScreen`）与重新查看**：会在全新安装、保险库为空且尚未完成初始引导时以全屏 5 步交互式 `prism_ui` 设置向导（`OnboardingPolicy.ONBOARDING_STEP_COUNT = 5`）出现（`OnboardingPolicy.shouldShowFirstLaunchGuide`：`!guideDone && !vaultHasEntries && !setupDone`；已有条目或已完成设置的老用户升级后不会被打断）。向导基于带视差动效的 `HorizontalPager`（`onboardingParallax`，在第 4 步拖拽调序时通过 `userScrollEnabled = !iconPackState.isDragging` 锁定横向翻页），顶部提供步骤计数、弹簧进度条与 **跳过** 胶囊，并完整接入 `strings.xml` 本地化。底栏在 5 个步骤切换时使用弹簧 `animateContentSize`（`dampingRatio = 0.85f`、`stiffness = 420f`），**上一步**（`expandHorizontally` / `shrinkHorizontally` + 淡入淡出）与 **进入保险库**（`expandVertically` / `shrinkVertically` + 淡入淡出）均通过 `AnimatedVisibility` 平滑展开与收起，主按钮文案通过 `AnimatedContent` 淡入淡出交叉切换 **下一步** 与 **开始导入**，依次涵盖以下 5 个步骤：
  - **第 1 步 — 欢迎与外观 / 语言（`WelcomeAppearanceStep`）**：顶部展示实时模拟 TOTP 卡片（`LiveMockTotpCard`，含 30 秒倒计时圆环），下方提供 **语言** 与 **主题** 分段切换以及 **动态取色**、**AMOLED 纯黑** 开关。切换语言导致 `recreate()` 时，通过 `UiBridge.onboardingActive`、`UiBridge.onboardingPageIndex`（经 `OnboardingPolicy.clampOnboardingPage` 钳制）与 `UiBridge.onboardingReplayActive` 保持在当前引导步骤不丢失，且 `MainActivity.onSelectLanguage` 通过 `OnboardingPolicy.shouldRestoreSettingsAfterLocaleChange` 避免跳转回设置页。
  - **第 2 步 — 设备环境与权限引导（`EnvironmentCheckStep`）**：实时检测当前模式（**完整模式**、**Xposed 模式**、**Root 模式** 或 **权限受限**）、Xposed 就绪状态与 API 级别、Root 授权状态以及已安装/已勾选作用域的支持应用数量。当缺少 Root 或 Xposed 时，状态胶囊会明确标记 **缺少 Root** / **缺少 Xposed**（两者均未授予时主卡片切换为 **权限受限** 警告样式），并在下方展示引导卡片：缺少 Root 时提供 **申请 Root 权限**（调用 `UiBridge.host?.onRedetectRoot()`，引导在 Magisk、KernelSU 或 APatch 中授权）；模块未激活时展示 **Xposed 模块未激活** 引导（说明 LSPosed 作用域勾选或 LSPatch 修补）与 **重新检查权限** 按钮（调用 `HookStatus.isActive()`、`Capabilities.hasRoot` 与 `UiBridge.refreshInfo()` 并弹出实时结果提示）；当模块已激活且存在未加入作用域的已安装支持应用时，提供一键 **申请 Xposed 作用域** 按钮（`UiBridge.host?.onRequestModuleScope()`）。
  - **第 3 步 — 隐私与应用锁（`PrivacySetupStep`）**：结合实时状态卡片提供 **应用锁（PIN 与生物识别）** 快捷配置（`UiBridge.requestAppLockSheet`）、**禁止截屏**（`FLAG_SECURE`）开关以及 **清除已复制的验证码**（**关闭** / **30 秒** / **60 秒**）分段选择。
  - **第 4 步 — 本地自动备份与多包图标管理（`BackupAndIconsStep`）**：支持直接打开 **自动备份设置** 面板（`CodesSheet.AUTO_BACKUP_SETTINGS`，未设置口令时强制先完成口令创建），并完整复用 `IconPackManagerState`、`IconPackInstalledReorderList` 与根级 `IconPackManagerOverlays` 提供多包图标管理。区块标题栏与空状态/底部操作按钮会打开 `AddIconPackSheetContent`（涵盖全部 4 个 Aegis 在线预设源与 **导入本地 ZIP**；绝不在后台自动下载），并支持前台 **检查全部更新**（`checkAllOnline`）与会话缓存预检（`ensureOnlineChecked`）；已安装的图标包支持 `#1` / `#2` 优先级徽章、长按右侧 `≡` 手柄拖拽调序，以及点按整张卡片打开锚定在 `≡` 手柄的 `FlClashPopoverMenu`（`FlPopoverMenu`）。
  - **第 5 步 — 准备就绪概览（`ReadySummaryStep`）**：汇总展示语言与主题、提取模式、应用锁、本地自动备份和图标包的实时配置清单，并提供 **开始导入** 与 **进入保险库** 操作按钮。任何用户也可随时在 **设置 → 重新查看使用引导** 中重新打开该向导（`onReplayOnboarding`）。
- **桌面小组件与快捷磁贴**：`TotpWidgetProvider` 与 `TotpTileService` 在开启应用锁或隐藏验证码时不会显示明文验证码，只显示锁定或已隐藏占位。
- **手动添加与分组编辑**：使用 `prism_ui` Compose 的 `EditEntryActivity` 与 `EditGroupActivity`。编辑页的名称字段保留内边距，文字不会被圆角卡片裁切。

## 预测性返回、透明系统栏与设置页架构

### 预测性返回与透明系统栏

- **ColorOS 17 预测性返回适配**：在 ColorOS 17 上，冷启动后首页的预测性返回仍可播放系统回到桌面的动画，但应用内菜单、嵌套子菜单、底栏面板、对话框和编辑页会停在手势起点，直到窗口属性被再次提交。TOTPull 会在这些界面附着到窗口时重新提交当前窗口属性，从而恢复跟手进度，不必再靠开关 **禁止截屏** 来恢复。
- **透明系统栏**：状态栏和导航栏保持透明，预测性返回过程中也一样，手势小白条会落在页面或壁纸上，而不会垫着一条不透明底栏。

### 设置中心与二级页结构

- **一级入口**：当前模式卡片、**外观与语言**、**隐私与显示**、**Root**、**Xposed**、**数据与备份**、**重新查看使用引导**、**版本** 和 **项目地址**（`https://github.com/blockman3063/TOTPull`）。点按项目地址会用浏览器打开该链接；若没有应用能处理该意图，TOTPull 会复制链接并弹出提示。
- **二级页与箭头规则**：更细的选项放在 `prism_ui` 二级页，带圆形返回按钮，并支持跟手预测性返回。右侧箭头只出现在会打开二级页或底栏面板的行上：**外观与语言**、**隐私与显示**、**Xposed**、**数据与备份**、**导出全部**、**管理分组**、**回收站** 和 **保险库体检**。**语言**、**一键申请作用域**、**一键重启作用域应用**、**热重载**、**查找并清理重复项**、**清除保险库**、**重新查看使用引导** 和 **项目地址** 这类直接操作不带右侧箭头。
- **外观与语言**：
  - **语言** 会打开紧凑的 `prism_ui` 底栏面板，可选 **跟随系统**、**简体中文** 和 **English**，底部固定搜索框，可按本地化名称、原文名称和常用关键词筛选。选项行保持紧凑，筛选结果贴在搜索框正上方，中间没有空白。
  - 切换主题会在当前页做颜色渐变，切换语言会重建界面并做短暂截图渐变；两种操作都会留在 **外观与语言** 二级页。
  - 该页的 **图标包** 显示 **无** 或当前最高优先级包摘要（单包显示 `名称 · 数量`，多包显示 `主包名 +N · 总数`），并推入全屏 **图标包** 三级子页面（`IconPackManagerPage`），由根级 `IconPackManagerOverlays` 托管行内弹出菜单与 `+` **添加图标包** 面板。
- **Xposed 页**：展示框架状态、API 级别和已勾选/已安装数量，并提供批量申请作用域、重启作用域应用、快速通道、热重载，以及按与 **从应用导入** 相同的分类再按名称排序并带作用域状态标记的支持应用列表；模块激活时，每个已安装应用行还会在右侧通过 `XposedService` API 102 提供 **申请**（未在作用域时）或 **取消**（已在作用域时）单项作用域按钮。
- **隐私与显示页**：包含 **禁止截屏**、隐藏验证码、预览下一码、触感反馈、**清除已复制的验证码**（30 秒后 / 60 秒后 / 关闭）与 **应用锁** 设置。
- **数据与备份页**：显示 **导出全部**、**上次加密备份**、**查找并清理重复项**、**管理分组**、**回收站**（含未过期条目计数）、**保险库体检** 与三行 **本地自动备份** 分组（**自动备份设置** 面板、**立即备份** 与 **还原点** 面板）。
- **悬浮坞联动**：底部悬浮坞跟随二级页的实时进度：二级页滑回或跟手预测性返回时，坞会立刻随一级页一起回来；只有二级页仍盖住一级入口时，坞的点击才会被拦住。

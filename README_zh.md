# TOTPull

[English](README.md) | [简体中文](README_zh.md)

TOTPull 是一个 Android 保险库，用来从其他应用的私有存储中取出 TOTP（以及兼容的 HOTP / Steam）种子，这样在换机或卸载原客户端之后，仍可自行生成二次验证码。若源应用用绑定自身 uid 的密钥加密秘密，提取需要在该进程内通过 Xposed 模块完成。磁盘上本来就是明文的应用，也可以用 root 直接读取。文件、剪贴板、二维码和备份导入则不需要 root，也不需要模块。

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
| 2FAS Auth<br>`com.twofasapp` | ❌ | ✅ | ✅ `.2fas` | — | — | — |
| Authy 27.7.2<br>`com.authy.authy` | ❌ | ✅ | ⚠️ 转储 | — | — | — |
| andOTP<br>`org.shadowice.flocke.andotp` | ❌ | ✅ 解锁 | ✅ JSON | — | — | — |
| Proton Authenticator<br>`proton.android.authenticator` | — | — | ✅ JSON | — | — | — |

图例：

- `✅` 该路径已完整适配。
- `⚠️` 可用但需注意：Bitwarden 导入 Steam deeplink 会得到错误类型的验证码（steamguard-cli#468）；Authy 只能取出已经带有 `decryptedSecret` 的条目；FreeOTP 2.x 需要模块——通过 `Token.parse` / `Adapter.add` 捕获新加令牌，并在观察到 `MasterKey#decrypt(password)` 返回的软件 AES 密钥后解密已 provision 的 `tokenBackup.xml`（AndroidKeyStore 的 `masterKey` 仅为 `PURPOSE_ENCRYPT`）——早已以 `PURPOSE_SIGN` 硬件密钥封存、从未写入备份的令牌仍无法导出；开启 root 后，Xposed 导入可在首次模块读取成功后走 `.totp_snapshot` 快速通道。
- `❌` 受目标应用自身限制：keystore 密文离开所属进程无法解密，或客户端没有导入 / 导出通道。
- `—` 本软件尚未实现该路径（机内提取，或向该应用的专用导出）。

对 Riot、Steam、Google Authenticator、FreeOTP、2FAS Auth、andOTP、Authy、Stratum 和 Bitwarden 验证器，root（在启用快速通道时）只是模块已经解密并写下 `.totp_snapshot` 之后的快速传输。单靠 root 无法解开这些绑定 keystore 或 SQLCipher 的存储。独立 root 导入（无需模块）提供 Microsoft Authenticator、Aegis（需保险库密码）、FreeOTP+ 3.8（`otp-token-db`）、Stratum（无数据库密码时的 `authenticator.db3`）以及 Bitwarden 验证器（明文 `authenticator_database`）。root 检测使用 **libsu**。按应用的 Xposed 作用域通过 `XposedService.getScope()` 检测。

在 **导入 -> 从应用导入** 以及 **设置 -> Xposed -> 支持的应用与作用域** 中，应用列表会先按可用状态分组（可直接提取 -> 已安装但受限 -> 未安装），再按分类标签排序，同一分类内按显示名称字母序：

1. **本身不是 OTP 码管理器的应用**：Riot Mobile、Steam。
2. **闭源或导出受限的验证器**：Authy、FreeOTP、Google Authenticator、Microsoft Authenticator。
3. **本身具备原生导出能力的验证器**：2FAS、Aegis、andOTP、Bitwarden、Bitwarden 验证器、FreeOTP+、Stratum。

## 环境要求

- Android 8.0+（API 26）
- 机内提取时，对应源应用已安装并登录
- 进程内提取需要兼容 Xposed 的加载器：
  - **LSPosed**（需 root）
  - **LSPatch**（无 root）——给每一个要导入的源应用打补丁

作用域只勾选 `app/src/main/resources/META-INF/xposed/scope.list` 中的源应用包名：

- `com.riotgames.mobile.leagueconnect`
- `com.valvesoftware.android.steam.community`
- `com.google.android.apps.authenticator2`
- `com.beemdevelopment.aegis`
- `com.azure.authenticator`
- `org.fedorahosted.freeotp`
- `org.liberty.android.freeotpplus`
- `com.twofasapp`
- `com.authy.authy`
- `org.shadowice.flocke.andotp`
- `com.stratumauth.app`
- `com.bitwarden.authenticator`
- `com.x8bit.bitwarden`

root 检测与文件读取走 **libsu**，并启用 mount-master，这样 shell 才能看到各个应用的私有文件。按应用的 Xposed 作用域来自 `XposedService.getScope()`。独立 root 导入提供 Microsoft Authenticator、FreeOTP+（`otp-token-db`）、Stratum 与 Bitwarden 验证器（明文数据库），以及需密码的 Aegis 保险库；其他已勾选作用域的应用在启用快速通道时，仍可用 root 读取模块写下的 `.totp_snapshot`。

## 提取原理

Riot、Steam 和 Google Authenticator 用 Android keystore 中绑定各自 uid 的密钥加密秘密。root shell 可以复制密文文件，但无法解密。明文只存在于该应用自己的进程里，这就是本项目做成 Xposed 模块的原因。

进程内提取已模块化：`HookCore` 会把每个已勾选作用域的包名分发给 `io.blockman.totpull.extract.*` 下的处理器。

模块成功读取之后，若干源应用还会在自己的私有 `files/` 目录留下 `.totp_snapshot`。开启 root 且启用快速通道时，TOTPull 可以拷走这份快照，不必唤醒源应用。没有 root 时，提取通过定向广播发问，并启动源应用，好让模块作答。

每一轮探测都会发布新的 `round_token`。结果、同步、就绪和热重载广播只有在令牌与当前轮次匹配时才会被接受，因此伪造的定向 Intent 无法注入条目。root 拷贝的源数据库会落到 TOTPull 私有目录并执行 `chmod 600`，解析结束后在 `finally` 中删除临时文件。超过 10 分钟的快照，以及超过 5 分钟的密封传入 OTP 缓冲，都会被忽略。root 读取会按用户解析 `/data/user/<userId>/`，以支持次要用户和工作资料，而不会假定只有 `/data/data`。

**Riot Mobile** 把种子放在 `androidx.security` 的 EncryptedSharedPreferences（`totp_seed_store`）里。模块记住已解密的包装对象，并按 Riot 的参数（SHA-256、6 位、30 秒）返回 `otpauth://totp/` URI。

**Steam** 把令牌数据放在 `shared_prefs/SecureStore.xml`，格式为 `{ct, iv, tlen, keystoreAlias}`。模块在进程内用该应用自己的 keystore 条目解开它，别名中含有类似 `key_v1` 的前缀（`AES/GCM/NoPadding:key_v1:…`）。Steam 的 shared secret 是 base64，因此会先转成 base32，再保存为 `otpauth://steam/…`。

**Google Authenticator** v7.2+ 为每个已登录账号使用 `files/accounts/<id>/otp_database.db`；旧的全局 `databases/databases` 可能是空的。`secret` 列是对 AES/GCM 密文（12 字节 IV + 密文）做的 base64，密钥绑定当前 uid。解开后的明文本身就是 base32 字符串，有时带 `=` 填充；必须直接使用，不能再做一次 base32 编码。

**Aegis** 提供两条路径：

- **模块直读** — 模块从 Aegis 进程读取已解锁的保险库。不需要密码，但导入当下 Aegis 必须已解锁（保险库已在内存中解密），且模块必须在 Aegis 的 Xposed 作用域内。
- **Root 读文件** — TOTPull 通过 libsu 复制加密的 `files/aegis.json`，再用你输入的保险库密码解密。不需要 Xposed 作用域。仅绑定生物识别的备份无法用这种方式打开，请在 Aegis 里改用密码重新导出。

**Microsoft Authenticator** 把 OATH 种子放在 `databases/PhoneFactor`，值为普通 Base64，没有 keystore 包装。**从应用导入**时提供两种通道：

- **模块直读** — 模块进入作用域后，注入进程直接打开 `PhoneFactor`，再通过广播回复。不需要 root，LSPatch 下也可以。
- **Root 读数据库** — TOTPull 通过 libsu 复制数据库以及 WAL/SHM，再读取 `accounts.oath_secret_key`。

两条路径都会把原始密钥从 base64 解码后再编码为 base32，并导入 8 位 SHA-1 的 TOTP 验证码。

**FreeOTP+ 3.8** 把令牌放在 Room 数据库 `databases/otp-token-db` 的 `otp_tokens` 表。默认认证模式下 `secret` 以未加密 Base32 保存（`encryptionType=PLAIN_TEXT`）。root 通过 libsu 连同 WAL/SHM 复制该数据库；模块则在进程内打开同一数据库。若仍存在旧版 `tokens.xml`，也会继续读取。JSON 备份导入接受 FreeOTP 的带符号字节秘密。

**FreeOTP 2.0.6** 日常启动显示 OTP 时不会再次要求备份密码：`Adapter.getCode` 从 `tokenStore` 读取元数据，再由 `Token.getCode` 对每条令牌的 `PURPOSE_SIGN` 硬件密钥调用 `Mac.init(KeyStore.getKey(uuid))` 做 HMAC——原始秘密字节不会离开 Keystore。首次运行时在 `PasswordActivity` 设置的密码只用于 `TokenPersistence.provision`；`MasterKey#decrypt(password)` 解密 `tokenBackup.xml` 只出现在恢复/迁移流程，不在日常显示路径中。FreeOTP 2.x 把每条令牌的 HMAC 密钥封存在 Android Keystore（`PURPOSE_SIGN`）里，`shared_prefs/tokenStore.xml` 只保留元数据，因此单靠 root 无法从磁盘取回秘密。模块进入作用域后，TOTPull 会 hook `Token.parse` / `Adapter.add` 在密钥仍可读出时捕获，并 hook `MasterKey#decrypt` 等路径，在你用备份密码解锁 FreeOTP 时保留 PBKDF2 派生的软件 AES 密钥，再写入 `.totp_snapshot`。AndroidKeyStore 的 `masterKey` 别名仅为 `PURPOSE_ENCRYPT`；`shared_prefs/tokenBackup.xml` 里的备份 `EncryptedKey` 虽用该句柄包装，但应用内解密用的是捕获到的软件 AES 字节——对 Keystore 密钥使用 `Cipher.DECRYPT_MODE` 会抛出 `InvalidKeyException`。早已以 `PURPOSE_SIGN` 硬件密钥封存、且从未写入备份的令牌仍不可导出。JSON 备份导入仍然可用。

**2FAS Auth 6.1** 把机内保险库存放在 Room 数据库 `databases/database-2fas`（`local_services` 表，另有 `groups` 表）。6.1 上该文件使用 SQLCipher 加密，因此平台 SQLite 无法打开复制出来的机内数据库，也不提供独立 root 导入。模块进入作用域后，TOTPull 会 hook `GetDatabaseMasterKey.execute`、`SupportOpenHelperFactory` 以及应用自带的 SQLCipher `SQLiteDatabase`，在进程内读取实时数据库并写入 `.totp_snapshot`。明文以及带密码的 `.2fas` 备份导入均已完整验证。

**Authy 27.7.2** 把验证器令牌放在 `shared_prefs/com.authy.storage.tokens.authenticator.xml`，键 `com.authy.storage.tokens.authenticator.key` 的值是 JSON 数组。Authy 已经解开的令牌会带有作为 Base32 种子的 `decryptedSecret`。只含 `encryptedSecret` 的令牌会被跳过；如果全部仍处于加密状态，导入会失败。在已 root 且启用快速通道时，模块首次读取成功后也会留下 `.totp_snapshot`，便于之后用 root 拷贝而无需再次唤醒 Authy。

**andOTP 0.9** 把机内保险库存为加密的 `files/secrets.dat`，Keystore 材料在 `files/otp.key`；加密存储没有独立 root 导入。andOTP 已解锁且模块在作用域内时，TOTPull 会在进程内 hook `EncryptionHelper.decrypt` 捕获解密后的保险库，并写入 `.totp_snapshot`。明文 JSON 备份导入已完整验证。

**Stratum / Authenticator Pro** 在未设置数据库密码时，把令牌存在明文 SQLite `databases/authenticator.db3`。模块在作用域内时会在 `PROBE` 时于进程内打开该库并写入 `.totp_snapshot`。root 可直接复制同一数据库（独立导入），或在模块读取成功后走快照快速通道。

**Bitwarden 验证器** 把令牌存在明文 Room SQLite `databases/authenticator_database`。模块与独立 root 导入路径与 Stratum 类似（含 TOTP、HOTP 与 Steam）。仍可从 JSON 备份导入，无需 root 或模块。

**Bitwarden**（密码管理器）不会在磁盘上暴露 TOTP 种子，root 无法从机内存储导入。模块在作用域内且保险库已解锁时，TOTPull 会在每条登录项构造同步的 `com.bitwarden.vault.CipherView` 上 hook，捕获 `login.totp` 并写入 `.totp_snapshot`。仍可从导出的保险库 JSON 或 CSV 导入，无需 root 或模块。

**Proton Authenticator** 仅从 JSON 文件导入，不是 Xposed 机内提取目标。

## 导入与导出

文件、剪贴板、分享文本、`otpauth://` / `otpauth-migration://` 深链以及相机扫码，都会进入同一套解析器。在格式允许时，结构化导入也接受有效的短 Base32 秘密；无法识别的 JSON 会遍历嵌套秘密字段，CSV/TSV 会识别更多 OTP 列名，并在解开常见 JSON/XML 转义后扫描内嵌的 `otpauth://` URI。重复的秘密会保留；去重是单独的保险库工具。

**导出全部** 会打开 prism_ui 底栏面板，入口包括设置 → 数据与备份、验证码溢出菜单、保险库工具、多选底栏，以及分组导出。面板把 **导出全部** 和候选条目数量固定在顶部，突出的 **TOTPull 加密备份** 卡片以及带格式胶囊和简短说明的备份文件、迁移分组在下方滚动。右侧箭头只出现在会打开子菜单的行上：**从应用导入** 保留箭头；该列表里只有可提取且支持 root 的应用，才会在进入三级导入方式页前显示箭头。文件格式行和 Xposed/Root 导入方式行会直接开始对应操作。点按导出格式后仍留在同一张面板里，并以 prism_ui 横向滑动、下层变暗和高度过渡推入二级传输挑选页；圆形返回按钮和嵌套预测性返回会回到格式列表。若所选模式没有可导出条目，TOTPull 会提示没有可导出的条目，并留在格式列表。

选定导出格式之后，以及每一条导入路径上，TOTPull 都会打开 prism_ui 传输面板来挑选要移动的条目。面板按字母顺序展示，底部固定实时多词搜索框，弱化显示不支持的行，并带已在保险库标记，以及至少勾选一条后才可点的取消 / 确认一行按钮。每一项都是紧凑的两行：发行方或名称旁边是行内类型胶囊，下一行是账号与来源。标题和摘要留在顶部，条目列表在中间，**全选 / 反转 / 仅新增** 胶囊放在底部控制区，紧挨取消 / 确认和搜索框上方，所有可点控件都在拇指范围内。条目很少的挑选页，包括一条的剪贴板、扫码、Steam 或 Riot 导入，会按内容收紧高度，底部控件上方不会留出大块空白。条目很多时面板最高长到 640.dp 再滚动。输入搜索词后会锁住筛选前的高度，面板不会跟着跳动，筛出的条目仍贴在胶囊、取消 / 确认和搜索框正上方，导出二级页筛到一条时也一样。确认后按原始输入顺序返回所选条目。传输请求在面板打开时立刻消费，已处理的导入 Intent 也会清掉，因此用返回关掉面板后再切换语言，不会重新弹出上一次的挑选页。

应用内导入会留在已打开的导入面板里：**从剪贴板导入**、**扫码导入**、**从文件导入** 和 **Root 导入**。这些操作会以与导出二级页相同的 prism_ui 横向滑动、下层变暗和高度过渡，推入嵌套的 **导入确认** 页。圆形返回按钮、取消和嵌套预测性返回会回到刚才那一级导入页（**添加**、文件格式或应用导入方式页），再按返回会继续逐级退回 **从应用导入**、**添加**，然后关闭面板。离开 TOTPull 去打开外部 Xposed 应用或 **新建条目** 时，仍会先关掉导入面板，这样验证码列表上的等待横幅不会被挡住。Xposed 探测带回条目后，TOTPull 会在同一条导入栈上重新打开嵌套的 **导入确认**：Steam、Riot 和 Google Authenticator 按返回会走 **导入确认 → 从应用导入 → 添加**；Aegis 或 Microsoft Authenticator 的模块直读则走 **导入确认 → 应用导入方式页 → 从应用导入 → 添加**。导入面板已关闭、也没有待恢复的 Xposed 返回时，外部深链或分享 Intent 仍会用弹簧上滑打开独立的传输面板。打开导入、进入 **从应用导入** 和提取方式页，再用预测性返回逐级退出时，面板使用自身的高度过渡，外层不再叠加尺寸动画。

验证码页的悬浮坞贴近手势导航小白条。开启震动反馈后，点按验证码或设置、在坞上拖过中线、甩动切到另一页，以及点按 **+**，都会触发一次短促的硬件震动。长按拖动手柄时，卡片会以弹簧动画放大并抬起阴影，底部坞条下沉，**+** 按钮在原位缩小隐藏。松手后，悬浮卡片飞回槽位，先略微缩小再回弹到原尺寸。手指抬起以及落位期间，坞条和 **+** 按钮都保持隐藏；卡片落回槽位后，坞条回来，**+** 按钮再以缩放和淡入回到原位。

### TOTPull 私有备份

TOTPull 可以为当前选中的条目写出无损私有备份：

- **加密** `.totpull` — JSON 外壳，字段为 `format: "totpull-backup"`、`version: 1`、`encrypted: true`。内部文档用 scrypt（`N=32768`、`r=8`、`p=1`、32 字节盐、32 字节密钥）派生，再用 AES-256-GCM 加密（12 字节 IV、128 位标签）。
- **明文** `.totpull.json` — 同一份文档，`encrypted: false`。

**设置 → 数据与备份**还提供精简的三行 **本地自动备份** 分组：**自动备份设置**、**立即备份** 与 **还原点**。点开 **自动备份设置** 会打开 prism_ui 底栏面板，可在其中选择周期（**关闭**、**每天**、**每 3 天**或**每周**）、设置/更改/清除备份口令、配置保留份数（**保留备份数**：**3**、**5** 或 **10** 份，默认 **5**），以及管理存储文件夹。文件默认写入应用托管的备份目录（`getExternalFilesDir("backups")`，外部存储不可用时回退到 `filesDir/backups`），不必先通过存储访问框架选文件夹；仍可用 **选择自定义文件夹** 指向 SAF 目录，并用 **恢复默认文件夹** 回到应用托管目录。定时任务走可持久化、且不要求网络的 `JobScheduler`；`AutoBackupJobService` 会在后台线程执行每次到期检查。**立即备份**会通过 `AutoBackupManager` 立刻写出加密 `.totpull`，跳过周期等待，并写入完整保险库布局（`groupMode`、`sortMode`、`sortDescending`、`collapsedSections`）及显示与行为偏好，同时在摘要中报告最近一次成功、跳过或错误（包括 Keystore 失效和 SAF 权限被撤销）。**还原点**会打开 prism_ui 底栏面板，按时间倒序列出已保存的 `.totpull` 快照及其时间戳与文件大小；点按快照会优先用已保存的口令自动解密并进入还原确认（未保存口令或口令不匹配时转为手动输入密码弹窗），也可在面板中逐条删除旧快照。新建加密导出或自动备份口令时，TOTPull 会实时显示强度提示；解密已有备份时不显示该提示，也不会因此被拦住。

明文文档按自定义保险库顺序完整保留：

- 每条记录的全部字段：`id`、`name`、`issuer`、`group`、`note`、`secret`、`type`、`algorithm`、`digits`、`period`、`counter`、`pin`、`usageCount`、`lastUsedAt`、`pinned`、`sourcePackage`、`sourceLabel`
- 分组方式（`groupMode`：`source`、`folder` 或 `none`）
- 排序方式（`sortMode`：`custom`、`name`、`account`、`recent`、`usage`、`group`）以及排序方向（`sortDescending`）
- 已折叠的分组（`collapsedSections`）
- 显示与行为偏好：主题、动态取色、AMOLED 深色、隐藏验证码、下一码预览、安全屏幕、触感反馈

导入时，确认要加入的行之后，TOTPull 会询问是 **恢复布局和顺序**，还是 **仅导入条目**。恢复布局会应用分组、排序、折叠状态和偏好。保险库原本为空时，自定义顺序会按备份 1:1 还原；若是合并，则按备份中的顺序把导入行追加到现有列表后面。

### 标准与第三方格式

**导出**（整个保险库，或某一个来源分组）：

- TOTPull 加密备份（`.totpull`）
- TOTPull 明文备份（`.totpull.json`）
- 加密的 Aegis JSON
- 明文 Aegis JSON — 可由 Aegis 自己导入
- `otpauth://` 文本 — 每行一条 URI
- 深链 — 通过系统应用选择器发送 `otpauth-migration://offline?data=…`。Google 的迁移 protobuf 每条链接最多十条，因此会先分批，再让你选择一批。字段编号遵循 Google 官方结构：`1 secret, 2 name, 3 issuer, 4 algorithm, 5 digits(SIX=1/EIGHT=2), 6 type(HOTP=1/TOTP=2), 7 counter`。几乎没有验证器为迁移协议注册处理程序；Google Authenticator 和 Aegis 只把它当二维码读取，TOTPull 自己会出现在列表中，便于往返。Steam 令牌没有迁移表示，因此不会进入这一模式。
- **Google 验证器二维码** — 同一套迁移载荷画成二维码，每页十条
- 单条 **发送到验证器**（条目菜单）— 把一条 `otpauth://` 深链交给你选择的验证器。从未注册该协议的验证器（尤其是 Google Authenticator）不会出现，这类应用请改用二维码导出。

**无特权导入**（无需 root，无需模块）：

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

**从文件导入**会在 prism_ui 面板中列出这些格式，搜索框固定在底部。

### Steam 条目与 deeplink 乱象

Steam 的 5 位验证码没有标准 otpauth 表示，各验证器说法不一：

- `otpauth://steam/...` — TOTPull 导出的格式；Stratum（Authenticator Pro）和 TOTPull 自己能识别。Bitwarden 的解析器忽略这个 host，因此它不会出现在选择器里。
- `otpauth://totp/Steam:...&issuer=Steam` — 常见约定（Aegis 按此导出），但 Bitwarden 会导入**错误**：生成的是数字码，而不是 Steam 的 5 位字母数字集合（截至 2026-06 仍未修复，steamguard-cli#468）。KeePassXC / gopass 还额外要求 Bitwarden 会忽略的 `encoder=steam` 参数。
- `steam://SECRET` — Bitwarden 唯一的 Steam 格式。**Bitwarden Authenticator** 应用能读取它（密码管理器本身已去掉手输字段），因此对 Bitwarden，条目菜单提供 **复制 Bitwarden Authenticator 密钥**：把 `steam://<secret>` 放到剪贴板，供那边粘贴或导入。深链项对 Stratum 一类验证器仍然可用。
- **扫码导入** — 应用内相机可读取单条 `otpauth://` 二维码和 Google 迁移二维码（含每页十条的批次），这样可以从任何把条目导出为图片的验证器拉进来，不必再走文件或剪贴板。

## 存储

条目以单个 AES/GCM 密文（`vault.bin`）写在应用私有目录。密钥存放在 Android keystore，因此把文件拷出设备后无法使用。更改包名会改变 uid，进而改变密钥；改名后的构建会从空保险库开始。保险库读写结束后，`TotpStore` 会清零明文缓冲。`TotpullBackup` 在加密 `.totpull` 的编码和解码后会清零明文文档和派生密钥，`AutoBackupPasswordCipher` 在封装或打开自动备份口令后会清零包装与解包缓冲。清单设置了 `allowBackup="false"`，并在 Android 12+ 通过 `dataExtractionRules` 与 `fullBackupContent` 排除全部域，因此云备份和设备间迁移都无法拷走保险库或偏好文件。

如果保险库变得无法读取，写入会被拒绝，而不会用空列表覆盖它。内容无法从 TOTPull 恢复，但在系统设置中清除本应用数据会去掉损坏的文件和密钥，之后可以重新导入。若曾经用提取方式导入，原始源应用里仍保有副本。

启动时保险库会规范化一次：旧版本被二次编码的秘密会改写成规范 base32，这样导出和去重使用的值与生成验证码时一致。

## 隐私、应用锁与保险库操作

**应用锁**位于 **设置 → 隐私与显示**。开启时需要设置 4 到 8 位 PIN，仅以加盐的 PBKDF2-HMAC-SHA256 哈希保存。PIN 校验在主线程之外执行。失败次数会跨进程重启保留：连续失败 5 到 7 次冷却 30 秒，8 到 9 次冷却 2 分钟，10 次及以上冷却 5 分钟。若系统时间被回拨，剩余锁定时间会被钳制在这 5 分钟上限内。冷启动后，或超过可配置的自动锁定时间（**立即**、30 秒后、1 分钟后或 5 分钟后）后，TOTPull 会显示全屏 prism_ui 锁定页。锁定页显示期间，验证码列表、设置、底栏面板和对话框都会卸载，因此 TalkBack 和无障碍转储只能看到锁定页。设备已录入生物识别时，可选指纹/面容解锁走 `BiometricPrompt`；API 30+ 要求 `BIOMETRIC_STRONG`。开启生物识别解锁前必须先完成一次实时生物识别验证；取消或失败则保持关闭。开启生物识别解锁后，锁定页与再次验证面板都会在打开时自动优先弹出一次生物识别提示（同时保留 PIN 回退）。将 **自动锁定** 设为 **立即** 时，由 Xposed 源应用导入、相机扫码、条目/分组编辑或文件/文件夹选择器引起的短暂离屏返回，会通过带 3 分钟上限的单次抑制窗口避免误锁；而按 Home 键、切换最近任务或息屏等正常退到后台仍会立即锁定。结束 `MainActivity`（例如从验证码列表按返回键回到桌面）会清除残留的单次抑制，因此下次启动会立即锁定。切换主题或语言导致的界面重建不会清除该窗口。开启应用锁后，**导出全部** / 备份导出、**立即备份** 和 **清除保险库** 都需要用 PIN 或强生物识别再次验证。若保险库处于锁定状态，编辑条目、编辑分组和扫码界面会回到该锁定页，冷启动直接打开这些界面时也一样。

**禁止截屏**会按 `secure_screen` 偏好，在验证码列表、设置、锁定页、Compose 条目编辑、分组编辑和扫码界面统一加上 `FLAG_SECURE`。

点按卡片会复制当前验证码并提示 **已复制验证码**，Toast 不会回显明文 OTP 数字。**设置 → 隐私与显示 → 清除已复制的验证码**可在 **30 秒后**、**60 秒后**清除该剪贴板内容，或选择 **关闭**；若你之后复制了其他内容则不会覆盖。保险库写入失败时，内存中的列表会回滚到先前快照。删除条目，以及因复制而推进 HOTP 计数器时，会显示 prism_ui 撤销横幅，五秒内可恢复先前状态。保险库有条目且尚未保存加密 `.totpull` 备份，或上次加密备份已超过 30 天时，验证码列表会显示备份提醒，**数据与备份**会显示 **上次加密备份**。导入时若跳过 Yandex 或 mOTP 行，会明确提示跳过数量。

分享二维码图片时会写入缓存文件、授予临时读取 URI，并在 `EXTRA_TEXT` 中放入简短说明，而不是原始 `otpauth://` URI。临时二维码文件随后会被清理。

密码、进度、恢复布局和重命名分组提示使用 prism_ui Compose 对话框（`HostDialogs`），不再使用旧版 Material 警告框。验证码卡片默认使用字母徽章。**设置 → 外观与语言 → 图标包**可选择安装标准 Aegis 图标包 ZIP：点按 **一键下载 Aegis 图标包** 拉取官方 `aegis-icons` 发行包（下载过程中显示实时进度条、百分比及已传输/总大小，解压时显示解压状态，并禁用并发操作），或通过存储访问框架 **导入本地 Aegis 图标包 ZIP**。图标包及其 SHA-256 与发行标签元数据一起保存在应用私有目录 `filesDir/icon_pack/`。已安装图标包时，面板会提供由用户触发的 **检查更新** 操作（按 SHA-256 或发行标签/版本判断当前已是最新版本还是有新版可更新）；若已安装包与最新发布版本一致，点按 **一键下载 Aegis 图标包** 也会跳过重复下载。匹配按发行方名称忽略大小写，并支持 `github.com` 这类域名主干。SVG 图标由 AndroidSVG 渲染；未匹配的发行方仍显示字母徽章。**移除图标包**会立即删除已安装的包。TOTPull 绝不会在后台自动检查或下载图标包；`INTERNET` 权限仅在你手动点按下载或检查更新时使用。多选可以置顶或取消置顶所选行。去重确认会列出将保留的条目。TalkBack 标签覆盖验证码列表操作。来源分组可从原应用重新同步。首次启动引导（`FirstLaunchOnboardingScreen`）会在全新安装、保险库为空且尚未完成初始引导时以全屏 3 页 prism_ui 界面出现，依次介绍离线保险库与多应用提取、自动加密 `.totpull` 备份与还原点，以及隐私与应用锁（提供 **跳过**、**开始导入** 与 **直接进入**；已有条目或已完成设置的老用户升级后不会被打断）。

桌面小组件（`TotpWidgetProvider`）和快捷设置磁贴（`TotpTileService`）在开启应用锁或隐藏验证码时不会显示明文验证码，只显示锁定或已隐藏占位。

手动添加和分组编辑使用 prism_ui Compose 的 `EditEntryActivity` 与 `EditGroupActivity`。编辑页的名称字段保留内边距，文字不会被圆角卡片裁切。

## 导入浮层与预测性返回

通过 Xposed 导入并唤醒已进入作用域的源应用时，该应用会在模块读取期间显示 TOTPull 状态浮窗。浮窗由独立的 `WindowManager` 窗口承载（宿主允许悬浮窗时用 `TYPE_APPLICATION_OVERLAY`，否则用 `TYPE_APPLICATION_ABOVE_SUB_PANEL`），因此会跨 Activity 切换和解锁界面保持置顶，外观也与保险库的 prism_ui 卡片一致，并会跟随 TOTPull 的应用内语言设置（即使与系统语言不同）。若源应用还需要先解锁或完成其他操作，卡片会切到 **等待操作** 并写明下一步，而不会只显示笼统的读取失败；重试探测也不会把这张卡片闪回 **正在读取**。这一等待状态也会作为实时同步发回 TOTPull，而不会被记成导入失败：验证码列表会保留待处理横幅并显示同一条解锁提示，点按横幅可回到源应用；源应用仍在前台时的心跳会让本轮保持打开。保险库真正读出后，成功结果会同时附在返回 Intent 和结果广播上，两份副本共用同一个 `round_id`，这样 ColorOS 不会用过期的等待报告盖掉真实条目，也不会把同一批数据导入两次。保险库收下结果、用户取消这次等待，或本轮超时之后，TOTPull 会发出本轮结束信号。浮层随即关闭，下次再打开源应用也不会重新出现，迟到的重试探测也不会再次触发兜底退出。在目标应用内，展开后的状态卡片提供 **取消** 按钮与 **折叠** 按钮（收起为紧凑的 `TOTPull · <状态>` 悬浮胶囊，点按可重新展开）。点按 **取消** 后，浮层会切到正在取消状态（`TOTPull · 正在取消`），停止心跳并执行与读取完成相同的返回 TOTPull + 受限退出兜底流程；浮层会保持显示（并隐藏 **取消** 按钮），直到 TOTPull 确认取消、清除待处理横幅并发出本轮结束（`ROUND_DONE`）信号后才关闭。展开卡片与胶囊均支持按屏幕可见边界与系统栏边距钳制自由拖动，同一轮内保留折叠状态与拖动坐标，新轮次自动重置。

在 ColorOS 17 上，冷启动后首页的预测性返回仍可播放系统回到桌面的动画，但应用内菜单、嵌套子菜单、底栏面板、对话框和编辑页会停在手势起点，直到窗口属性被再次提交。TOTPull 会在这些界面附着到窗口时重新提交当前窗口属性，从而恢复跟手进度，不必再靠开关 **禁止截屏** 来恢复。

状态栏和导航栏保持透明，预测性返回过程中也一样，手势小白条会落在页面或壁纸上，而不会垫着一条不透明底栏。

## 设置

设置页是简洁的一级入口：当前模式卡片、**外观与语言**、**隐私与显示**、**Root**、**Xposed**、**数据与备份**、**版本** 和 **项目地址**（`https://github.com/blockman3063/TOTPull`）。点按项目地址会用浏览器打开该链接；若没有应用能处理该意图，TOTPull 会复制链接并弹出提示。更细的选项放在 prism_ui 二级页，带圆形返回按钮，并支持跟手预测性返回。右侧箭头只出现在会打开二级页或底栏面板的行上：**外观与语言**、**隐私与显示**、**Xposed**、**数据与备份**、**导出全部** 和 **管理分组**。**语言**、**一键申请作用域**、**一键重启作用域应用**、**热重载**、**查找并清理重复项**、**清除保险库** 和 **项目地址** 这类直接操作不带右侧箭头。**语言** 会打开紧凑的 prism_ui 底栏面板，可选 **跟随系统**、**简体中文** 和 **English**，底部固定搜索框，可按本地化名称、原文名称和常用关键词筛选。选项行保持紧凑，筛选结果贴在搜索框正上方，中间没有空白。切换主题会在当前页做颜色渐变，切换语言会重建界面并做短暂截图渐变；两种操作都会留在 **外观与语言** 二级页。该页的 **图标包** 显示 **无** 或已安装的包名、版本、图标数量与简短 SHA-256，并打开 prism_ui 底栏面板，用于用户触发的检查更新、可选下载（带实时下载与解压进度，并在版本一致时跳过重复下载）、本地 ZIP 导入或移除。**Xposed** 页展示框架状态、API 级别和已勾选/已安装数量，并提供批量申请作用域、重启作用域应用、快速通道、热重载，以及按与 **从应用导入** 相同的分类再按名称排序并带作用域状态标记的支持应用列表；模块激活时，每个已安装应用行还会在右侧通过 `XposedService` API 102 提供 **申请**（未在作用域时）或 **取消**（已在作用域时）单项作用域按钮。**隐私与显示** 包含 **禁止截屏**、隐藏验证码、预览下一码、触感反馈、**清除已复制的验证码**（30 秒后 / 60 秒后 / 关闭），以及带 PIN、可选 `BIOMETRIC_STRONG` 生物识别（打开时自动弹出一次且可回退到 PIN）、自动锁定时间（设为 **立即** 时对应用内跳转提供带 3 分钟上限的防误锁抑制）、持久 PIN 锁定，以及导出、备份和清除保险库前再次验证的 **应用锁**。**数据与备份** 会显示 **上次加密备份** 与三行 **本地自动备份** 分组（**自动备份设置** 面板、**立即备份** 与 **还原点** 面板）。底部悬浮坞跟随二级页的实时进度：二级页滑回或跟手预测性返回时，坞会立刻随一级页一起回来；只有二级页仍盖住一级入口时，坞的点击才会被拦住。

## 构建

```
./gradlew :app:assembleDebug
```

产物：`app/build/outputs/apk/debug/app-debug.apk`。

单元测试：

```
./gradlew :app:testDebugUnitTest
```

GitHub Actions 会在每次推送时同时运行 `testDebugUnitTest` 和 `assembleDebug`。`keystore/` 中的调试密钥库是标准的公开 Android 调试密钥（`android` / `android`）。它只是为了让新克隆的仓库无需额外配置就能编译。切勿用于正式发布。正式签名会在设置了 `TOTPULL_KEYSTORE_PATH`、`TOTPULL_KEYSTORE_PASSWORD`、`TOTPULL_KEY_ALIAS` 和 `TOTPULL_KEY_PASSWORD` 这些环境变量时读取它们。

## 法律声明

本工具从你安装的应用、在你拥有的设备上、为你控制的账户提取秘密。请仅用于自己的账户。

Riot 与 Valve 的服务条款可能不允许修改其客户端。这一风险需要你自行评估。

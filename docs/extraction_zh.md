# 提取原理与细节

[English](extraction.md) | [简体中文](extraction_zh.md) | [返回 README](../README_zh.md)

本文档记录 TOTPull 的 Xposed 作用域配置、root 与进程内 Xposed 提取传输机制、应用排序规则、14 款受支持应用的逐项技术细节，以及目标应用内注入浮层的工作机制。

## Xposed 作用域列表

作用域只勾选 `app/src/main/resources/META-INF/xposed/scope.list` 中列出的源应用包名：

- `com.riotgames.mobile.leagueconnect`（Riot Mobile）
- `com.valvesoftware.android.steam.community`（Steam）
- `com.google.android.apps.authenticator2`（Google Authenticator）
- `com.beemdevelopment.aegis`（Aegis）
- `com.azure.authenticator`（Microsoft Authenticator）
- `org.fedorahosted.freeotp`（FreeOTP）
- `org.liberty.android.freeotpplus`（FreeOTP+）
- `com.twofasapp`（2FAS Auth）
- `com.authy.authy`（Authy）
- `org.shadowice.flocke.andotp`（andOTP）
- `com.stratumauth.app`（Stratum / Authenticator Pro）
- `com.bitwarden.authenticator`（Bitwarden 验证器）
- `com.x8bit.bitwarden`（Bitwarden）

Proton Authenticator（`proton.android.authenticator`）仅支持从 JSON 文件导入，不是 Xposed 机内提取目标。

## Root 与 Xposed 传输机制

Riot、Steam、Google Authenticator 等绑定 Android Keystore 或 SQLCipher 的应用，会用绑定各自 `uid` 的密钥加密秘密。root shell 可以复制密文文件，但无法解密——明文只存在于该应用自己的进程里，这就是本软件做成 Xposed 模块的原因。

### 进程内 Xposed 提取

- **模块化分发**：`HookCore` 会把每个已勾选作用域的包名分发给 `io.blockman.totpull.extract.*` 下的专用处理器。
- **作用域检测**：按应用的 Xposed 作用域通过 `XposedService.getScope()`（libxposed API 102）检测。
- **唤醒与应答**：没有 root（或快照快速通道不可用/未启用）时，提取会通过定向广播发问并启动源应用，让模块在目标进程内作答。
- **轮次防伪**：每一轮探测都会发布新的 `round_token`。结果、同步、就绪和热重载广播只有在令牌与当前轮次匹配时才会被接受，因此伪造的定向 Intent 无法注入条目。
- **传入缓冲有效期**：超过 5 分钟的密封传入 OTP 缓冲会被忽略。

### Root 读取与 `.totp_snapshot` 快速通道

- **libsu mount-master**：root 检测与文件读取走 **libsu** 并启用 mount-master，使 shell 能看到各个应用的私有文件。
- **多用户与工作资料**：root 读取会按用户解析 `/data/user/<userId>/`，以支持次要用户和工作资料，而不会假定只有 `/data/data`。
- **临时文件清理**：root 拷贝的源数据库会落到 TOTPull 私有目录并执行 `chmod 600`，解析结束后在 `finally` 块中删除临时文件。
- **独立 root 导入（无需模块）**：提供 Microsoft Authenticator、Aegis（需保险库密码）、FreeOTP+ 3.8（`otp-token-db`）、Stratum（无数据库密码时的 `authenticator.db3`）以及 Bitwarden 验证器（明文 `authenticator_database`）。
- **快照快速通道**：模块成功读取之后，Riot、Steam、Google Authenticator、FreeOTP、2FAS Auth、andOTP、Authy、Stratum 和 Bitwarden 验证器会在各自私有 `files/` 目录留下 `.totp_snapshot`。开启 root 且启用快速通道时，TOTPull 可以直接拷走这份快照，不必唤醒源应用；但单靠 root 无法解开绑定 keystore 或 SQLCipher 的存储。超过 10 分钟的快照会被忽略。

## 应用排序规则

在 **导入 → 从应用导入** 以及 **设置 → Xposed → 支持的应用与作用域** 中，应用列表会先按可用状态分组（可直接提取 → 已安装但受限 → 未安装），再按分类标签排序，同一分类内按显示名称字母序排列：

1. **本身不是 OTP 码管理器的应用**：Riot Mobile、Steam。
2. **闭源或导出受限的验证器**：Authy、FreeOTP、Google Authenticator、Microsoft Authenticator。
3. **本身具备原生导出能力的验证器**：2FAS、Aegis、andOTP、Bitwarden、Bitwarden 验证器、FreeOTP+、Stratum。

在 **导入 → 从应用导入** 列表中，右侧箭头只出现在同时支持独立 root 导入的可提取应用行上（点按进入三级导入方式页）；单一提取路径的应用会直接开始对应操作。

## 各应用提取技术细节

### Riot Mobile（`com.riotgames.mobile.leagueconnect`）

把种子放在 `androidx.security` 的 EncryptedSharedPreferences（`totp_seed_store`）里。模块记住已解密的包装对象，并按 Riot 的参数（SHA-256、6 位、30 秒）返回 `otpauth://totp/` URI。

### Steam（`com.valvesoftware.android.steam.community`）

把令牌数据放在 `shared_prefs/SecureStore.xml`，格式为 `{ct, iv, tlen, keystoreAlias}`。模块在进程内用该应用自己的 keystore 条目解开它，别名中含有类似 `key_v1` 的前缀（`AES/GCM/NoPadding:key_v1:…`）。Steam 的 shared secret 是 base64，因此会先转成 base32，再保存为 `otpauth://steam/…`。

### Google Authenticator（`com.google.android.apps.authenticator2`）

v7.2+ 为每个已登录账号使用 `files/accounts/<id>/otp_database.db`；旧的全局 `databases/databases` 可能是空的。`secret` 列是对 AES/GCM 密文（12 字节 IV + 密文）做的 base64，密钥绑定当前 uid。解开后的明文本身就是 base32 字符串，有时带 `=` 填充；必须直接使用，不能再做一次 base32 编码。

### Aegis（`com.beemdevelopment.aegis`）

提供两条路径：

- **模块直读**：模块从 Aegis 进程读取已解锁的保险库。不需要密码，但导入当下 Aegis 必须已解锁（保险库已在内存中解密），且模块必须在 Aegis 的 Xposed 作用域内。
- **Root 读文件**：TOTPull 通过 libsu 复制加密的 `files/aegis.json`，再用你输入的保险库密码解密。不需要 Xposed 作用域。仅绑定生物识别的备份无法用这种方式打开，请在 Aegis 里改用密码重新导出。

### Microsoft Authenticator（`com.azure.authenticator`）

把 OATH 种子放在 `databases/PhoneFactor`，值为普通 Base64，没有 keystore 包装。**从应用导入**时提供两种通道：

- **模块直读**：模块进入作用域后，注入进程直接打开 `PhoneFactor`，再通过广播回复。不需要 root，LSPatch 下也可以。
- **Root 读数据库**：TOTPull 通过 libsu 复制数据库以及 WAL/SHM，再读取 `accounts.oath_secret_key`。

两条路径都会把原始密钥从 base64 解码后再编码为 base32，并导入 8 位 SHA-1 的 TOTP 验证码。

### FreeOTP+ 3.8（`org.liberty.android.freeotpplus`）

把令牌放在 Room 数据库 `databases/otp-token-db` 的 `otp_tokens` 表。默认认证模式下 `secret` 以未加密 Base32 保存（`encryptionType=PLAIN_TEXT`）。root 通过 libsu 连同 WAL/SHM 复制该数据库；模块则在进程内打开同一数据库。若仍存在旧版 `tokens.xml`，也会继续读取。JSON 备份导入接受 FreeOTP 的带符号字节秘密。

### FreeOTP 2.0.6（`org.fedorahosted.freeotp`）

日常启动显示 OTP 时不会再次要求备份密码：`Adapter.getCode` 从 `tokenStore` 读取元数据，再由 `Token.getCode` 对每条令牌的 `PURPOSE_SIGN` 硬件密钥调用 `Mac.init(KeyStore.getKey(uuid))` 做 HMAC——原始秘密字节不会离开 Keystore。首次运行时在 `PasswordActivity` 设置的密码只用于 `TokenPersistence.provision`；`MasterKey#decrypt(password)` 解密 `tokenBackup.xml` 只出现在恢复/迁移流程，不在日常显示路径中。FreeOTP 2.x 的 `shared_prefs/tokenStore.xml` 只保留元数据，因此单靠 root 无法从磁盘取回秘密。

模块进入作用域后，TOTPull 会：

- Hook `Token.parse` / `Adapter.add`，在密钥仍可读出时于内存中捕获。
- Hook `MasterKey#decrypt` 等路径，在你用备份密码解锁 FreeOTP 时保留 PBKDF2 派生的软件 AES 密钥。
- 写入 `.totp_snapshot`。

AndroidKeyStore 的 `masterKey` 别名仅为 `PURPOSE_ENCRYPT`；`shared_prefs/tokenBackup.xml` 里的备份 `EncryptedKey` 虽用该句柄包装，但应用内解密用的是捕获到的软件 AES 字节——对 Keystore 密钥使用 `Cipher.DECRYPT_MODE` 会抛出 `InvalidKeyException`。早已以 `PURPOSE_SIGN` 硬件密钥封存、且从未写入备份的令牌仍不可导出。JSON 备份导入仍然可用。

### 2FAS Auth 6.1（`com.twofasapp`）

把机内保险库存放在 Room 数据库 `databases/database-2fas`（`local_services` 表，另有 `groups` 表）。6.1 上该文件使用 SQLCipher 加密，因此平台 SQLite 无法打开复制出来的机内数据库，也不提供独立 root 导入。模块进入作用域后，TOTPull 会 hook `GetDatabaseMasterKey.execute`、`SupportOpenHelperFactory` 以及应用自带的 SQLCipher `SQLiteDatabase`，在进程内读取实时数据库并写入 `.totp_snapshot`。明文以及带密码的 `.2fas` 备份导入均已完整验证。

### Authy 27.7.2（`com.authy.authy`）

把验证器令牌放在 `shared_prefs/com.authy.storage.tokens.authenticator.xml`，键 `com.authy.storage.tokens.authenticator.key` 的值是 JSON 数组。Authy 已经解开的令牌会带有作为 Base32 种子的 `decryptedSecret`。只含 `encryptedSecret` 的令牌会被跳过；如果全部仍处于加密状态，导入会失败。在已 root 且启用快速通道时，模块首次读取成功后也会留下 `.totp_snapshot`，便于之后用 root 拷贝而无需再次唤醒 Authy。

### andOTP 0.9（`org.shadowice.flocke.andotp`）

把机内保险库存为加密的 `files/secrets.dat`，Keystore 材料在 `files/otp.key`；加密存储没有独立 root 导入。andOTP 已解锁且模块在作用域内时，TOTPull 会在进程内 hook `EncryptionHelper.decrypt` 捕获解密后的保险库，并写入 `.totp_snapshot`。明文 JSON 备份导入已完整验证。

### Stratum / Authenticator Pro（`com.stratumauth.app`）

在未设置数据库密码时，把令牌存在明文 SQLite `databases/authenticator.db3`。模块在作用域内时会在 `PROBE` 时于进程内打开该库并写入 `.totp_snapshot`。root 可直接复制同一数据库（独立导入），或在模块读取成功后走快照快速通道。

### Bitwarden 验证器（`com.bitwarden.authenticator`）

把令牌存在明文 Room SQLite `databases/authenticator_database`。模块与独立 root 导入路径与 Stratum 类似（含 TOTP、HOTP 与 Steam）。仍可从 JSON 备份导入，无需 root 或模块。

### Bitwarden（`com.x8bit.bitwarden`）

不会在磁盘上暴露 TOTP 种子，root 无法从机内存储导入。模块在作用域内且保险库已解锁时，TOTPull 会在每条登录项构造同步的 `com.bitwarden.vault.CipherView` 上 hook，捕获 `login.totp` 并写入 `.totp_snapshot`。仍可从导出的保险库 JSON 或 CSV 导入，无需 root 或模块。

### Proton Authenticator（`proton.android.authenticator`）

仅支持从 JSON 文件导入，不是 Xposed 机内提取目标。

## 目标应用内注入浮层

通过 Xposed 导入并唤醒已进入作用域的源应用时，该应用会在模块读取期间显示 TOTPull 状态浮窗：

- **窗口承载与视觉样式**：浮窗由独立的 `WindowManager` 窗口承载（宿主允许悬浮窗时用 `TYPE_APPLICATION_OVERLAY`，否则用 `TYPE_APPLICATION_ABOVE_SUB_PANEL`），因此会跨 Activity 切换和解锁界面保持置顶；外观采用纯 Android Framework Views 实现并对齐保险库的 `prism_ui` 卡片语言，且会跟随 TOTPull 的应用内语言设置（即使与设备系统语言不同）。
- **等待操作与实时同步**：若源应用还需要先解锁或完成其他操作，卡片会切到 **等待操作** 并写明下一步，而不会只显示笼统的读取失败；重试探测也不会把卡片闪回 **正在读取**。这一等待状态也会作为实时同步发回 TOTPull，而不会被记成导入失败：验证码列表会保留待处理横幅并显示同一条解锁提示，点按横幅可回到源应用；源应用仍在前台时的心跳会让本轮保持打开。
- **轮次关联（`round_id`）**：保险库真正读出后，成功结果会同时附在返回 Intent 和结果广播上，两份副本共用同一个 `round_id`，这样 ColorOS 不会用过期的等待报告盖掉真实条目，也不会把同一批数据导入两次。
- **轮次结束（`ROUND_DONE`）**：保险库收下结果、用户取消这次等待，或本轮超时之后，TOTPull 会发出 `ROUND_DONE` 信号。浮层随即关闭，下次再打开源应用也不会重新出现，迟到的重试探测也不会再次触发兜底退出。
- **折叠、取消与拖动**：
  - 展开后的状态卡片提供 **取消** 按钮与 **折叠** 按钮（收起为紧凑的 `TOTPull · <状态>` 悬浮胶囊，点按可重新展开）。
  - 点按 **取消** 后，浮层会切到 `TOTPull · 正在取消`，停止心跳并执行与读取完成相同的返回 TOTPull + 受限退出兜底流程；浮层会保持显示（并隐藏 **取消** 按钮），直到 TOTPull 确认取消、清除待处理横幅并发出 `ROUND_DONE` 信号后才关闭。
  - 展开卡片与胶囊均支持按屏幕可见边界与系统栏边距钳制自由拖动，同一轮内保留折叠状态与拖动坐标，新轮次自动重置。

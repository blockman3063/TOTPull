# TOTPull

[English](README.md) | [简体中文](README_zh.md)

TOTPull is an Android vault that pulls TOTP (and compatible HOTP / Steam) seeds out of other apps' private storage so you can keep generating your own two-factor codes after switching devices or uninstalling the original client. When a source encrypts secrets with keys bound to its own uid, extraction runs through an Xposed module inside that process. Apps whose on-disk files are plaintext can also be read with root. File, clipboard, QR, and backup import work without root or a module.

## Supported apps and compatibility

| App & Package Name | Root Import | Xposed Import | Unprivileged Import | Root Export | Xposed Export | Unprivileged Export |
| --- | :-: | :-: | :-: | :-: | :-: | :-: |
| Riot Mobile<br>`com.riotgames.mobile.leagueconnect` | ❌ | ✅ | ❌ | ❌ | ❌ | ❌ |
| Steam<br>`com.valvesoftware.android.steam.community` | ❌ | ✅ | ✅ `.maFile` | ❌ | ❌ | ❌ |
| Google Authenticator<br>`com.google.android.apps.authenticator2` | ❌ | ✅ | ✅ QR | — | — | ✅ QR |
| Aegis<br>`com.beemdevelopment.aegis` | ✅ password | ✅ unlocked | ✅ JSON | — | — | ✅ JSON |
| Microsoft Authenticator<br>`com.azure.authenticator` | ✅ | ✅ | ❌ | — | — | ❌ |
| Bitwarden Authenticator<br>`com.bitwarden.authenticator` | ✅ | ✅ | ✅ JSON | — | — | — |
| Bitwarden<br>`com.x8bit.bitwarden` | ❌ | ✅ unlocked | ✅ | — | — | ⚠️ |
| Stratum<br>`com.stratumauth.app` | ✅ | ✅ | ✅ JSON | — | — | ✅ otpauth / Steam |
| FreeOTP<br>`org.fedorahosted.freeotp` | ❌ | ⚠️ 2.x | ✅ JSON | — | — | — |
| FreeOTP+<br>`org.liberty.android.freeotpplus` | ✅ | ✅ | ✅ JSON | — | — | — |
| 2FAS Auth<br>`com.twofasapp` | ❌ | ✅ | ✅ `.2fas` | — | — | — |
| Authy 27.7.2<br>`com.authy.authy` | ❌ | ✅ | ⚠️ dump | — | — | — |
| andOTP<br>`org.shadowice.flocke.andotp` | ❌ | ✅ unlocked | ✅ JSON | — | — | — |
| Proton Authenticator<br>`proton.android.authenticator` | — | — | ✅ JSON | — | — | — |

Legend:

- `✅` Fully supported for that path.
- `⚠️` Works with a caveat: Bitwarden imports Steam deeplinks as the wrong code type (steamguard-cli#468); Authy only yields tokens that already carry `decryptedSecret`; FreeOTP 2.x needs the module—it captures newly added tokens via `Token.parse` / `Adapter.add`, decrypts provisioned `tokenBackup.xml` after the software AES from `MasterKey#decrypt(password)` is observed (AndroidKeyStore `masterKey` is `PURPOSE_ENCRYPT`-only)—tokens already stored as hardware-sealed `PURPOSE_SIGN` keys stay non-exportable; with root enabled, Xposed import can use the `.totp_snapshot` fast path after the first successful module read.
- `❌` Blocked by the target app: keystore ciphertext cannot be decrypted outside the owning process, or the client has no import or export path.
- `—` TOTPull has not implemented that path (on-device extraction, or a dedicated export into that app).

Root on Riot, Steam, Google Authenticator, FreeOTP, 2FAS Auth, andOTP, Authy, Stratum, and Bitwarden Authenticator is only a fast transport after the module has already decrypted and written a `.totp_snapshot` (when the fast-path setting is on). Root alone cannot unwrap those keystore- or SQLCipher-bound stores. Standalone root import (no module) is offered for Microsoft Authenticator, Aegis (with the vault password), FreeOTP+ 3.8 (`otp-token-db`), Stratum (`authenticator.db3` when not password-protected), and Bitwarden Authenticator (plaintext `authenticator_database`). Root detection uses **libsu**. Per-app Xposed scope is detected with `XposedService.getScope()`.

In **Import -> From an app** and **Settings -> Xposed -> Supported apps & scope**, apps are ordered first by availability (extractable -> installed but blocked -> not installed), then by category tag, then alphabetically by label within each category:

1. **Non-OTP-manager apps**: Riot Mobile, Steam.
2. **Proprietary / limited-export authenticators**: Authy, FreeOTP, Google Authenticator, Microsoft Authenticator.
3. **Authenticators with native export capability**: 2FAS, Aegis, andOTP, Bitwarden, Bitwarden Authenticator, FreeOTP+, Stratum.

## Requirements

- Android 8.0+ (API 26)
- Any of the source apps installed and signed in when extracting on device
- For in-process extraction, an Xposed-compatible loader:
  - **LSPosed** (root)
  - **LSPatch** (no root) — patch each source app you want to import from

Scope only the source packages listed in `app/src/main/resources/META-INF/xposed/scope.list`:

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

Root detection and file reads go through **libsu** with the mount-master flag so the shell sees every app's private files. Per-app Xposed scope is read from `XposedService.getScope()`. Standalone root import is limited to Microsoft Authenticator, FreeOTP+ (`otp-token-db`), Stratum and Bitwarden Authenticator (plaintext databases), and the encrypted Aegis vault (with your password); other scoped apps can still use root only to read a module-written `.totp_snapshot` when the fast path is enabled.

## How extraction works

Riot, Steam, and Google Authenticator encrypt their secrets with keys in the Android keystore, bound to each app's uid. A root shell can copy the ciphertext files but cannot decrypt them. The plaintext exists only inside the app's own process, which is why TOTPull ships as an Xposed module.

In-process extraction is modular: `HookCore` dispatches each scoped package to a handler under `io.blockman.totpull.extract.*`.

After a successful module read, several sources also leave a `.totp_snapshot` in their private `files/` directory. With root and the fast path enabled, TOTPull can copy that snapshot without waking the source app. Without root, extraction asks over a package-targeted broadcast and launches the source app so the module can answer.

Each probe round publishes a fresh `round_token`. Result, sync, ready, and hot-reload broadcasts are accepted only when that token matches the armed round, so a spoofed package-targeted Intent cannot inject entries. Root copies of source databases land in TOTPull's private directory with `chmod 600`, and the temporary files are deleted in a `finally` block after parsing. Snapshot files older than 10 minutes and the sealed incoming OTP buffer older than 5 minutes are ignored. Root reads resolve `/data/user/<userId>/` for secondary users and work profiles instead of assuming `/data/data`.

**Riot Mobile** keeps its seed in `androidx.security` EncryptedSharedPreferences (`totp_seed_store`). The module remembers the decrypted wrapper and returns an `otpauth://totp/` URI using Riot's parameters (SHA-256, 6 digits, 30 seconds).

**Steam** keeps its guard blob in `shared_prefs/SecureStore.xml` as `{ct, iv, tlen, keystoreAlias}`. The module unwraps it in-process with the app's own keystore entry, whose alias contains a prefix such as `key_v1` (`AES/GCM/NoPadding:key_v1:…`). Steam's shared secret is base64, so it is converted to base32 before being saved as `otpauth://steam/…`.

**Google Authenticator** v7.2+ stores each signed-in account in `files/accounts/<id>/otp_database.db`; the older global `databases/databases` may be empty. The `secret` column is base64 over an AES/GCM blob (12-byte IV + ciphertext) whose key is bound to this uid. The decrypted plaintext is itself a base32 string, sometimes padded with `=`; it must be used directly and must not be base32-encoded a second time.

**Aegis** offers two transports:

- **Module read** — the module reads the unlocked vault from the Aegis process. No password is needed, but Aegis must be unlocked (vault decrypted in memory) at the moment of import, and the module must be in Aegis's Xposed scope.
- **Root file read** — TOTPull copies the encrypted `files/aegis.json` through libsu and decrypts it with the vault password you type in. No Xposed scope is needed. Biometric-only backups cannot be opened this way; re-export from Aegis with a password.

**Microsoft Authenticator** stores OATH seeds in `databases/PhoneFactor` as a plain Base64 blob, with no keystore wrapping. Two transports are offered in **From an app**:

- **Module read** — with the module in scope, the injected process opens `PhoneFactor` directly and replies over the broadcast. No root is required, including under LSPatch.
- **Root database read** — TOTPull copies the database plus WAL/SHM through libsu and reads `accounts.oath_secret_key`.

Both paths decode the raw key from base64, re-encode it to base32, and import 8-digit SHA-1 TOTP codes.

**FreeOTP+ 3.8** keeps tokens in the Room database `databases/otp-token-db`, table `otp_tokens`. Default authentication stores `secret` as unencrypted Base32 (`encryptionType=PLAIN_TEXT`). Root copies the database with WAL/SHM through libsu; the module opens the same database in-process. Legacy `tokens.xml` is still read when present. JSON backup import accepts FreeOTP's signed-byte secrets.

**FreeOTP 2.0.6** normal launch displays OTPs without re-entering the backup password: `Adapter.getCode` loads token metadata from `tokenStore`, then `Token.getCode` signs with `Mac.init(KeyStore.getKey(uuid))` on the per-token `PURPOSE_SIGN` hardware key—raw HMAC bytes never leave the keystore. The first-run password in `PasswordActivity` only calls `TokenPersistence.provision`; `tokenBackup.xml` decryption via `MasterKey#decrypt(password)` runs for restore/migration, not for everyday code display. FreeOTP 2.x keeps only metadata in `shared_prefs/tokenStore.xml`, so root cannot recover secrets from disk. With the module in scope, TOTPull hooks `Token.parse` / `Adapter.add` to capture keys while they are still available in memory, hooks `MasterKey#decrypt` (and related paths) to retain the PBKDF2-derived software AES key when you unlock FreeOTP's backup password, and writes `.totp_snapshot`. The AndroidKeyStore `masterKey` alias is `PURPOSE_ENCRYPT`-only; backup `EncryptedKey` blobs in `shared_prefs/tokenBackup.xml` are wrapped with that handle but decrypted in-app with the captured software AES bytes—using the Keystore key in `Cipher.DECRYPT_MODE` throws `InvalidKeyException`. Tokens that were already on disk as hardware-sealed `PURPOSE_SIGN` keys and never written to backup remain non-exportable. JSON backup import still works.

**2FAS Auth 6.1** stores the live vault in the Room database `databases/database-2fas` (`local_services`, plus a `groups` table). On 6.1 that file is SQLCipher-encrypted, so platform SQLite cannot open a copied on-device database and there is no standalone root import. With the module in scope, TOTPull hooks `GetDatabaseMasterKey.execute`, `SupportOpenHelperFactory`, and the app's SQLCipher `SQLiteDatabase` to read the live database in-process and writes `.totp_snapshot`. Plaintext and password-encrypted `.2fas` backup import are fully supported.

**Authy 27.7.2** keeps authenticator tokens in `shared_prefs/com.authy.storage.tokens.authenticator.xml`, under the key `com.authy.storage.tokens.authenticator.key` as a JSON array. When Authy has already unwrapped a token, `decryptedSecret` is the Base32 seed. Tokens that only carry `encryptedSecret` are skipped; if every token is still encrypted, import fails. On a rooted device with the fast path enabled, a successful module read also leaves `.totp_snapshot` for a later root copy without waking Authy.

**andOTP 0.9** stores the live vault as encrypted `files/secrets.dat` with Keystore material in `files/otp.key`; there is no standalone root import for the encrypted store. With the module in scope and andOTP unlocked, TOTPull hooks `EncryptionHelper.decrypt` in-process to capture the decrypted vault, then writes `.totp_snapshot`. Plaintext JSON backup import is fully supported.

**Stratum / Authenticator Pro** stores tokens in plaintext SQLite `databases/authenticator.db3` when no database password is set. With the module in scope, TOTPull opens that database in-process on `PROBE` and writes `.totp_snapshot`. Root can copy the same database directly (standalone import) or, after a module read, use the snapshot fast path.

**Bitwarden Authenticator** keeps tokens in plaintext Room SQLite `databases/authenticator_database`. The module and standalone root import mirror the Stratum path (TOTP, HOTP, and Steam entries). JSON backup import remains available without root or a module.

**Bitwarden** (password manager) does not expose TOTP seeds on disk; root cannot import from live storage. With the module in scope and the vault unlocked, TOTPull hooks `com.bitwarden.vault.CipherView` as each decrypted login is constructed, captures `login.totp` values, and writes `.totp_snapshot`. Import still works from exported vault JSON or CSV without root or a module.

**Proton Authenticator** is import-from-file only (JSON). It is not an Xposed extraction target.

## Import and export

Imports from file, clipboard, shared text, `otpauth://` / `otpauth-migration://` deeplinks, and the camera scanner all go through the same parser. Valid short Base32 secrets are accepted inside structured imports where the format allows. Unrecognized JSON is walked for nested secret fields; CSV/TSV handling recognizes a broader set of OTP column headers; and exports are scanned for embedded `otpauth://` URIs after unescaping common JSON/XML encodings. Duplicate secrets are kept; de-duplication is a separate vault tool.

**Export all** opens a prism_ui bottom sheet from Settings → Data & backup, the Codes overflow menu, Vault Tools, the multi-select bar, and group export. The sheet keeps **Export all** and the candidate count pinned at the top while the featured **TOTPull Encrypted Backup** card and the grouped backup-file and migration rows scroll beneath. Trailing right chevrons appear only on rows that open a submenu: **From an app** keeps its chevron, and inside that list only extractable apps that also support root show a chevron before the Level-3 route page. File-format rows and Xposed/Root route rows start the action directly. Tapping an export format stays in the same sheet and pushes a Level-2 transfer picker with the prism_ui horizontal slide, covered-page dim, and height morph; the circular back button and nested predictive back return to the format list. If the chosen mode has no exportable entries, TOTPull shows the empty-export toast and stays on the format list.

After a format is chosen, and on every import path, TOTPull opens a prism_ui transfer sheet to pick which entries move. The sheet keeps alphabetical display order, live multi-token search in a bottom-anchored search bar, muted unsupported rows, already-in-vault badges, and a compact Cancel / Confirm row that stays disabled until at least one entry is ticked. Each entry is a compact two-line row: issuer or name with an inline type pill, then a single secondary line of account and source. The header and summary stay at the top; the entry list sits in the middle; and the **All / Invert / New only** chips sit in the bottom control cluster directly above Cancel / Confirm and the search bar, so every interactive control stays within thumb reach. A short picker, including a 1-entry clipboard, QR, Steam, or Riot import, wraps to its natural height with no empty gap above those bottom controls. A long list grows up to 640.dp and then scrolls. Typing a search query locks that unfiltered height so the sheet does not jump, while the filtered rows stay anchored directly above the chips, Cancel / Confirm, and the search bar, including when Export Level-2 is filtered down to one row. Confirming returns the selected entries in the original input order. The transfer request is consumed as soon as the sheet opens, and a handled import intent is cleared, so dismissing with back and later switching language cannot reopen the previous picker.

In-app import paths stay inside the open Import sheet: **Paste from clipboard**, **Scan QR code**, **Import from file**, and **Root import**. Those actions push a nested **Import confirmation** page with the same prism_ui horizontal slide, covered-page dim, and height morph used by Export Level-2. The circular back button, Cancel, and nested predictive back return to the exact previous Import page (**Add**, file formats, or the app route page), and from there Back continues stepping back through **From an app** to **Add** and then closes the sheet. Leaving TOTPull for an external Xposed app or **Manual entry** still dismisses Import first so the pending-probe banner stays visible on the codes list. When that Xposed probe returns with entries, TOTPull reopens the nested **Import confirmation** on the same Import stack: Back goes **Import confirmation → From an app → Add** for Steam, Riot, and Google Authenticator, and **Import confirmation → the app route page → From an app → Add** for Aegis or Microsoft Authenticator module reads. External deeplinks and share intents that arrive with Import closed and no pending Xposed return still open a standalone transfer sheet with the spring slide-up. Opening Import, pushing **From an app** and an extract route, then predictive-back popping each level, uses the sheet's own height morph without an outer size animation.

On the Codes page, the floating dock sits close to the gesture navigation pill. With haptic feedback enabled, tapping Codes or Settings, dragging across the dock, flicking to the other tab, and tapping **+** each produce a short hardware tick. Long-pressing a drag handle lifts the card with a spring scale and shadow, sinks the bottom dock pill, and scales the **+** button out in place. On release the floating card flies back, shrinks slightly past rest, then rebounds to full size. The dock pill and the **+** button stay hidden through finger-up and that settle, then the dock returns and the **+** button scales and fades back in after the card has landed in its slot.

### TOTPull private backup

TOTPull can write a lossless private backup of the current selection:

- **Encrypted** `.totpull` — JSON envelope with `format: "totpull-backup"`, `version: 1`, `encrypted: true`. The inner document is derived with scrypt (`N=32768`, `r=8`, `p=1`, 32-byte salt, 32-byte key) and encrypted with AES-256-GCM (12-byte IV, 128-bit tag).
- **Plaintext** `.totpull.json` — the same document with `encrypted: false`.

**Settings → Data & backup** also offers a streamlined 3-row **Local auto-backup** section: **Auto-backup settings**, **Back up now**, and **Restore points**. Opening **Auto-backup settings** presents a prism_ui sheet where you pick a schedule (**Off**, **Daily**, **Every 3 days**, or **Weekly**), set, change, or clear the backup passphrase, choose retention (**Keep backups**: **3**, **5**, or **10** copies; default **5**), and manage the storage folder. Files go to a default app-managed backups folder (`getExternalFilesDir("backups")`, or `filesDir/backups` when external storage is unavailable), so no Storage Access Framework folder is required; **Choose custom folder** can still point auto-backup at a SAF tree, and **Reset to default folder** returns to the app-managed directory. Scheduled runs use a persisted `JobScheduler` job with no network requirement; `AutoBackupJobService` executes each due check on a background thread. **Back up now** writes an immediate encrypted `.totpull` backup through `AutoBackupManager`, bypassing the periodic interval wait, and stores the full vault layout (`groupMode`, `sortMode`, `sortDescending`, `collapsedSections`) together with display and behavior preferences while reporting the latest success, skip, or error (including Keystore invalidation and revoked SAF permission). **Restore points** opens a prism_ui sheet listing saved `.totpull` snapshots newest-first with timestamps and file sizes; tapping a snapshot restores it using the saved passphrase (or falls back to a manual password prompt if no passphrase is saved or it does not match), and individual snapshots can be deleted from the sheet. When you create a new backup passphrase for encrypted export or auto-backup, TOTPull shows a real-time strength hint; decrypting an existing backup does not show that hint and is never blocked by it.

The plaintext document preserves, in exact custom vault order:

- every entry field: `id`, `name`, `issuer`, `group`, `note`, `secret`, `type`, `algorithm`, `digits`, `period`, `counter`, `pin`, `usageCount`, `lastUsedAt`, `pinned`, `sourcePackage`, `sourceLabel`
- grouping mode (`groupMode`: `source`, `folder`, or `none`)
- sort mode (`sortMode`: `custom`, `name`, `account`, `recent`, `usage`, `group`) and sort direction (`sortDescending`)
- collapsed sections (`collapsedSections`)
- display and behavior preferences: theme mode, dynamic color, AMOLED dark, hide codes, next-code preview, secure screen, haptic feedback

On import, after you confirm which rows to add, TOTPull asks whether to **Restore layout and order** or keep **Entries only**. Restoring layout applies grouping, sorting, collapsed sections, and preferences. Custom vault order is restored as a 1:1 list when the vault was empty; a merge appends the imported rows in the backup's order.

### Standard and third-party formats

**Export** (whole vault or one source group):

- TOTPull encrypted backup (`.totpull`)
- TOTPull plaintext backup (`.totpull.json`)
- Encrypted Aegis JSON
- Plaintext Aegis JSON — importable by Aegis itself
- `otpauth://` text — one URI per line
- Deep link — sends `otpauth-migration://offline?data=…` intents through the system chooser. Google's migration protobuf carries at most ten entries per link, so the vault is batched and you pick a batch first. Field numbering follows Google's schema: `1 secret, 2 name, 3 issuer, 4 algorithm, 5 digits (SIX=1 / EIGHT=2), 6 type (HOTP=1 / TOTP=2), 7 counter`. Almost no validator registers a handler for the migration scheme; Google Authenticator and Aegis read it as QR codes, and TOTPull itself is listed as a round-trip target. Steam tokens have no migration representation and are left out of this mode.
- **Google Authenticator QR** — the same migration payloads rendered as QR codes, ten entries per page
- Single-entry **Send to authenticator** (entry menu) — one `otpauth://` deep link handed to the validator of your choice. Validators that never registered the scheme (notably Google Authenticator) will not appear; use a QR export for those.

**Unprivileged import** (no root, no module):

- Encrypted or plaintext Aegis JSON
- `otpauth://` text, including URIs embedded in JSON, XML, or HTML
- Google Migration deep link and QR, including multi-page batches
- In-app camera scanner for single `otpauth://` codes and Google migration QR codes
- 2FAS plain `.2fas` JSON and password-encrypted `.2fas` (`servicesEncrypted` / optional `groupsEncrypted`; PBKDF2-HMAC-SHA256, 10,000 iterations, AES-256-GCM)
- Stratum / Authenticator Pro JSON (`Authenticators[]`)
- Proton Authenticator JSON (`entries[].content.uri`)
- FreeOTP / FreeOTP+ JSON (`tokens[]`)
- Bitwarden JSON (`items[].login.totp`) and CSV (`login_totp`)
- andOTP JSON
- Steam `.maFile` (`shared_secret` is base64)
- Ente Auth plaintext `.txt` (`otpauth://` lines) and `.json` (`rawData` / `codes`)
- KeePass / KeePassXC / KeePassDX XML (`<KeePassFile>`) and CSV
- Generic CSV / TSV with an OTP column (KeePassXC, 1Password, spreadsheets)
- A bare base32, hex, or base64 secret

Encrypted Ente Auth exports are recognized and rejected with a localized message that asks for a plaintext `.txt` or `.json` export. TOTPull does not prompt for the Ente export password.

**Import from file** lists these formats in a prism_ui sheet with a bottom-anchored search bar.

### Steam entries and the deeplink mess

Steam's 5-character code type has no standard otpauth representation, and every validator speaks a different dialect:

- `otpauth://steam/...` — what TOTPull exports; understood by Stratum (Authenticator Pro) and TOTPull itself. Bitwarden's parser ignores this host, so it never appears in the chooser.
- `otpauth://totp/Steam:...&issuer=Steam` — the common convention (Aegis exports this), but Bitwarden imports it **wrong**: the generated code comes out numeric instead of Steam's alphanumeric 5-character set (unfixed as of 2026-06, steamguard-cli#468). KeePassXC / gopass additionally want an `encoder=steam` parameter Bitwarden ignores.
- `steam://SECRET` — Bitwarden's only Steam format. The **Bitwarden Authenticator** app reads it (the password-manager app itself dropped the hand-typed field), so for Bitwarden the entry menu offers **Copy Bitwarden Authenticator secret**: it puts `steam://<secret>` on the clipboard for pasting or importing there. The deep-link item still works for Stratum-style validators.
- **Scan QR code** — the in-app camera scanner reads single `otpauth://` QR codes and Google migration QR codes (ten-entry batches included), so you can pull entries in from any validator that exports them as images without file or clipboard round-trips.

## Storage

Entries are written as a single AES/GCM blob (`vault.bin`) in the app's private directory. The key lives in the Android keystore, so the file is useless when copied off the device. Changing the package name changes the uid and therefore the key; a renamed build starts with an empty vault. After a vault read or write, `TotpStore` zeros the plaintext buffer. Encrypted `.totpull` encode and decode in `TotpullBackup` zero the plaintext document and derived key, and `AutoBackupPasswordCipher` zeros wrap and unwrap buffers after the auto-backup passphrase is sealed or opened. The manifest sets `allowBackup="false"` and, on Android 12+, `dataExtractionRules` plus `fullBackupContent` exclude every domain so cloud backup and device-to-device transfer cannot copy vault or preference files.

If the vault ever becomes unreadable, writing is refused rather than overwriting it with an empty list. The contents cannot be recovered from TOTPull, but clearing this app's data from system settings removes the broken file and key and lets you import again. The original source apps still hold their copies when extraction was used.

On startup the vault is normalised once: secrets that an older build double-encoded are rewritten to canonical base32 so exports and de-duplication use the same value as code generation.

## Privacy, App Lock, and vault actions

**App Lock** lives under **Settings → Privacy & display**. Enabling it asks for a 4-to-8 digit PIN, stored only as a salted PBKDF2-HMAC-SHA256 hash. PIN verification runs off the main thread. Failed PIN attempts persist across process restarts: 5–7 failures start a 30-second cooldown, 8–9 failures 2 minutes, and 10 or more 5 minutes. If the wall clock jumps backward, remaining lockout is clamped to that 5-minute maximum. After a cold start, or after the configurable auto-lock timeout (**Immediately**, 30 seconds, 1 minute, or 5 minutes), TOTPull shows a full-screen prism_ui lock gate. While that gate is showing, the codes list, Settings, sheets, and dialogs are unmounted so TalkBack and accessibility dumps see only the lock screen. Optional biometric unlock uses `BiometricPrompt` when the device has enrolled biometrics; on API 30+ TOTPull requires `BIOMETRIC_STRONG`. Turning biometric unlock on first runs a live biometric check; canceling or failing that check leaves the option off. When biometric unlock is enabled, both the lock screen and the re-authentication sheet automatically prompt biometrics first (once on open, with PIN fallback). Setting **Auto-lock** to **Immediately** temporarily suppresses false locks during Xposed target-app imports, camera/QR scanning, entry/group editors, and file/folder pickers via a bounded 3-minute one-shot window, while normal backgrounding (Home, app switcher, or screen off) still locks immediately. Finishing `MainActivity` (for example pressing Back from the codes list to Home) clears any leftover one-shot suppression so the next launch locks immediately. Theme or language recreation does not clear that window. When App Lock is enabled, **Export all** / backup export, **Back up now**, and **Clear vault** require PIN or strong-biometric re-authentication. Edit, group-edit, and QR-scan activities return to that lock gate if the vault is locked, including a cold launch of those screens.

**Block screenshots** applies `FLAG_SECURE` on the codes list, settings, lock gate, Compose entry editor, group editor, and scanner, matching the `secure_screen` preference.

Tapping a card copies the current code and shows **Code copied**. The toast does not echo the plaintext OTP digits. **Settings → Privacy & display → Clear copied codes** can wipe that clipboard value after **30 seconds**, **60 seconds**, or leave it (**Off**), unless you copied something else in the meantime. If a vault write fails, the in-memory list rolls back to the previous snapshot. Deleting entries, and advancing an HOTP counter by copying, shows a prism_ui Undo banner for five seconds so the previous vault state can be restored. When the vault has entries and no encrypted `.totpull` backup has been saved, or the last encrypted backup is older than 30 days, the codes list shows a backup reminder and **Data & backup** reports **Last encrypted backup**. Imports that skip Yandex or mOTP rows show an explicit skipped-count warning.

Sharing a QR image writes a cache file, grants a temporary read URI, and puts a short caption in `EXTRA_TEXT` rather than the raw `otpauth://` URI. Temporary QR files are cleaned up afterwards.

Password, progress, restore-layout, and folder-rename prompts use prism_ui Compose dialogs (`HostDialogs`) instead of legacy Material alert dialogs. Codes cards use letter badges by default. **Settings → Appearance & language → Icon pack** can optionally install a standard Aegis icon pack ZIP: tap **Download Aegis icon pack** to fetch the official `aegis-icons` release (displaying a live progress bar with percentage and byte size during download and an extraction indicator while unpacking, with concurrent sheet actions disabled), or **Import local ZIP** through the Storage Access Framework. The pack is stored privately under `filesDir/icon_pack/` together with its SHA-256 and release-tag metadata. When a pack is installed, the sheet offers a user-triggered **Check for updates** action (reporting whether the pack is already up to date by SHA-256 or release tag/version, or whether a newer release is available), and **Download Aegis icon pack** skips redundant downloads when the installed pack already matches the latest release. Matching is case-insensitive against issuer names, including domain stems such as `github.com`. SVG icons are rendered with AndroidSVG; unmatched issuers keep the letter badge. **Remove icon pack** deletes the pack immediately. TOTPull never checks for or downloads an icon pack in the background; the `INTERNET` permission is used only when you manually tap Download or Check for updates. Multi-select can pin or unpin the chosen rows. Deduplicate confirmation names the keeper entries that will stay. TalkBack labels cover the codes list actions. A source group can be re-synced from its original app. First-run onboarding (`FirstLaunchOnboardingScreen`) runs as a full-screen 3-page prism_ui guide on brand-new installs with an empty vault and unfinished setup, covering offline vault & multi-app extraction, automatic encrypted `.totpull` backups & restore points, and privacy/app lock (with **Skip**, **Start Importing**, and **Enter Vault**; upgrading users with existing entries or completed setup are not interrupted).

The home-screen widget (`TotpWidgetProvider`) and Quick Settings tile (`TotpTileService`) never show plaintext codes while App Lock or Hide Codes is on; they show a locked or hidden placeholder instead.

Manual entry and group editing use prism_ui Compose `EditEntryActivity` and `EditGroupActivity`. The editor Name field keeps inner padding so text is not clipped by the rounded card corners.

## Import overlay and predictive back

When an Xposed import wakes a scoped source app, that app shows a TOTPull status window while the module reads. The window is hosted as its own `WindowManager` surface (`TYPE_APPLICATION_OVERLAY` when the host can draw overlays, otherwise `TYPE_APPLICATION_ABOVE_SUB_PANEL`) so it stays on top across Activity changes and unlock screens, uses the same prism_ui card language as the vault, and follows TOTPull's per-app language setting even when the device system locale differs. If the source app still needs an unlock or another user action, the card switches to **Action needed** with the next step instead of a generic read failure, and retry probes do not flicker that card back to **Reading**. That waiting state is also sent back to TOTPull as a live status, not as a failed import: the codes list keeps a pending banner with the same unlock hint, tapping the banner returns to the source app, and heartbeats while the source app stays in the foreground keep the round open. When the vault is finally read, the success payload rides back on the return Intent as well as the result broadcast, and both copies share one `round_id` so ColorOS cannot drop the real entries behind a stale waiting report or import the same batch twice. After the vault consumes the result, the pending import is cancelled, or the round times out, TOTPull sends a round-done signal. The overlay is then dismissed and does not come back the next time the source app is opened, and a late retry probe cannot start a new fallback exit. Inside the target app, the expanded status card provides a **Cancel** button and a **Collapse** toggle that shrinks it into a compact `TOTPull · <status>` floating pill (tap to expand again). Tapping **Cancel** switches the overlay to a cancelling state (`TOTPull · Cancelling`), stops the heartbeat, and runs the same return-to-TOTPull + restricted exit-fallback flow, staying visible (with **Cancel** hidden) until TOTPull acknowledges the cancel, clears the pending-probe banner, and sends the round-end (`ROUND_DONE`) signal to dismiss it. Both the card and pill can be dragged anywhere within screen-clamped bounds (respecting system bar insets and horizontal margins), keeping collapsed state and dragged coordinates within the same round and resetting on a new round.

On ColorOS 17, home-screen predictive back can still play the system return-to-home animation after a cold start, while in-app menus, nested submenus, sheets, dialogs, and editors freeze at the start of the gesture until the window attributes are pushed again. TOTPull re-applies the current window attributes when those activities attach, which restores follow-the-finger progress without toggling **Block screenshots**.

The status and navigation bars stay transparent, including during predictive-back animations, so the gesture pill sits on the page or wallpaper instead of an opaque bar.

## Settings

Settings is a short Level-1 hub: the current-mode card, **Appearance & language**, **Privacy & display**, **Root**, **Xposed**, **Data & backup**, **Version**, and **Project repository** (`https://github.com/blockman3063/TOTPull`). Tapping the repository row opens that URL in the browser; if no browser handles the intent, TOTPull copies the URL and shows a toast. Detailed controls live on prism_ui Level-2 pages with a circular back button and follow-the-finger predictive back. Trailing right chevrons appear only on rows that open a Level-2 page or a sheet: **Appearance & language**, **Privacy & display**, **Xposed**, **Data & backup**, **Export all**, and **Manage folders**. Direct actions such as **Language**, **Request scope**, **Restart scoped apps**, **Hot reload**, **Deduplicate vault**, **Clear vault**, and **Project repository** have no trailing chevron. **Language** opens a compact prism_ui bottom sheet with **System default**, **Simplified Chinese**, and **English**, plus a bottom-anchored search bar that filters those options by localized label, native name, and common keywords. The option rows stay dense, and filtered results sit directly above the search bar with no empty gap. Switching theme crossfades colors in place, and switching language recreates the activity with a short snapshot crossfade; both stay on the **Appearance & language** Level-2 page. **Icon pack** on that page shows **None** or the installed pack name, version, icon count, and short SHA-256, and opens a prism_ui sheet for user-triggered update checks, optional download (with live download/extraction progress and duplicate-download skip), local ZIP import, or removal. The **Xposed** page shows framework status, API level, and scoped-versus-installed counts, plus bulk scope request, restart scoped apps, fast path, hot reload, and the supported-apps list with scope badges in the same category-then-label order as **From an app**; when the module is active, each installed app row also places a right-aligned **Request** (when unscoped) or **Remove** (when scoped) scope button via `XposedService` API 102. **Privacy & display** holds **Block screenshots**, hide codes, next-code preview, haptic feedback, **Clear copied codes** (30 seconds / 60 seconds / Off), and **App lock** with PIN, optional `BIOMETRIC_STRONG` biometrics (auto-prompted once on open with PIN fallback), auto-lock timeout (with bounded 3-minute suppression for in-app launches when set to **Immediately**), persistent PIN lockout, and re-authentication for export, backup, and vault clear. **Data & backup** shows **Last encrypted backup** and the 3-row **Local auto-backup** section (**Auto-backup settings** sheet, **Back up now**, and **Restore points** sheet). The floating dock follows live Level-2 progress, so it glides back in with Level-1 as soon as the page slides back or during interactive predictive back, and dock taps stay blocked only while Level-2 is still covering the hub.

## Build

```
./gradlew :app:assembleDebug
```

Output: `app/build/outputs/apk/debug/app-debug.apk`.

Unit tests:

```
./gradlew :app:testDebugUnitTest
```

GitHub Actions runs `testDebugUnitTest` together with `assembleDebug` on every push. The debug keystore in `keystore/` is the standard public Android debug key (`android` / `android`). It exists so a fresh clone builds without setup. Never use it for a release build. Release signing reads `TOTPULL_KEYSTORE_PATH`, `TOTPULL_KEYSTORE_PASSWORD`, `TOTPULL_KEY_ALIAS`, and `TOTPULL_KEY_PASSWORD` when those environment variables are set.

## Legal

This tool extracts a secret from an app you installed, on a device you own, for an account you control. Use it on your own accounts only.

Riot's and Valve's terms of service may not permit modifying their clients. That risk is yours to evaluate.

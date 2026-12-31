# Extraction Details

[English](extraction.md) | [简体中文](extraction_zh.md) | [README](../README.md)

This document covers TOTPull's Xposed scope configuration, root and in-process Xposed extraction transports, app ordering rules, per-app technical details for all 14 supported apps, and the injected target-app status overlay.

## Xposed Scope List

Scope only the source packages listed in `app/src/main/resources/META-INF/xposed/scope.list`:

- `com.riotgames.mobile.leagueconnect` (Riot Mobile)
- `com.valvesoftware.android.steam.community` (Steam)
- `com.google.android.apps.authenticator2` (Google Authenticator)
- `com.beemdevelopment.aegis` (Aegis)
- `com.azure.authenticator` (Microsoft Authenticator)
- `org.fedorahosted.freeotp` (FreeOTP)
- `org.liberty.android.freeotpplus` (FreeOTP+)
- `com.twofasapp` (2FAS Auth)
- `com.authy.authy` (Authy)
- `org.shadowice.flocke.andotp` (andOTP)
- `com.stratumauth.app` (Stratum / Authenticator Pro)
- `com.bitwarden.authenticator` (Bitwarden Authenticator)
- `com.x8bit.bitwarden` (Bitwarden)

Proton Authenticator (`proton.android.authenticator`) is import-from-file only (JSON) and is not an Xposed extraction target.

## Root and Xposed Transports

Riot, Steam, Google Authenticator, and other keystore- or SQLCipher-bound apps encrypt their secrets with keys bound to each app's own `uid`. A root shell can copy the ciphertext files, but cannot decrypt them—the plaintext exists only inside the owning app's process, which is why TOTPull ships as an Xposed module.

### In-process Xposed extraction

- **Modular dispatch**: `HookCore` dispatches each scoped package to a dedicated handler under `io.blockman.totpull.extract.*`.
- **Scope detection**: Per-app Xposed scope is detected via `XposedService.getScope()` (libxposed API 102).
- **Waking & answering**: Without root (or when the snapshot fast path is unavailable/disabled), extraction sends a package-targeted broadcast and launches the source app so the module can answer.
- **Probe round security**: Each probe round publishes a fresh `round_token`. Result, sync, ready, and hot-reload broadcasts are accepted only when that token matches the armed round, preventing a spoofed package-targeted Intent from injecting entries.
- **Sealed buffer TTL**: The sealed incoming OTP buffer is ignored if older than 5 minutes.

### Root reads and `.totp_snapshot` fast path

- **libsu mount-master**: Root detection and privileged file reads go through **libsu** with the mount-master flag so the shell sees every app's private files.
- **Multi-user & work profiles**: Root reads resolve `/data/user/<userId>/` for secondary users and work profiles instead of assuming `/data/data`.
- **Temporary file hygiene**: Root copies of source databases land in TOTPull's private directory with `chmod 600`, and temporary files are deleted in a `finally` block after parsing.
- **Standalone root import (no module)**: Offered for Microsoft Authenticator, Aegis (with the vault password), FreeOTP+ 3.8 (`otp-token-db`), Stratum (`authenticator.db3` when not password-protected), and Bitwarden Authenticator (plaintext `authenticator_database`).
- **Snapshot fast path**: After a successful module read, Riot, Steam, Google Authenticator, FreeOTP, 2FAS Auth, andOTP, Authy, Stratum, and Bitwarden Authenticator leave a `.totp_snapshot` in their private `files/` directory. With root and the fast-path setting enabled, TOTPull can copy that snapshot without waking the source app. Root alone cannot unwrap keystore- or SQLCipher-bound stores. Snapshot files older than 10 minutes are ignored.

## App Ordering Rules

In **Import → From an app** and **Settings → Xposed → Supported apps & scope**, apps are ordered first by availability (`extractable` → `installed but blocked` → `not installed`), then by category tag, then alphabetically by label within each category:

1. **Non-OTP-manager apps**: Riot Mobile, Steam.
2. **Proprietary / limited-export authenticators**: Authy, FreeOTP, Google Authenticator, Microsoft Authenticator.
3. **Authenticators with native export capability**: 2FAS, Aegis, andOTP, Bitwarden, Bitwarden Authenticator, FreeOTP+, Stratum.

Inside **Import → From an app**, trailing right chevrons appear only on extractable apps that also support standalone root import (leading to the Level-3 route page); single-route apps start the extraction action directly.

## Per-App Technical Notes

### Riot Mobile (`com.riotgames.mobile.leagueconnect`)

Keeps its seed in `androidx.security` EncryptedSharedPreferences (`totp_seed_store`). The module remembers the decrypted wrapper and returns an `otpauth://totp/` URI using Riot's parameters (SHA-256, 6 digits, 30 seconds).

### Steam (`com.valvesoftware.android.steam.community`)

Keeps its guard blob in `shared_prefs/SecureStore.xml` as `{ct, iv, tlen, keystoreAlias}`. The module unwraps it in-process with the app's own keystore entry, whose alias contains a prefix such as `key_v1` (`AES/GCM/NoPadding:key_v1:…`). Steam's shared secret is base64, so it is converted to base32 before being saved as `otpauth://steam/…`.

### Google Authenticator (`com.google.android.apps.authenticator2`)

v7.2+ stores each signed-in account in `files/accounts/<id>/otp_database.db`; the older global `databases/databases` may be empty. The `secret` column is base64 over an AES/GCM blob (12-byte IV + ciphertext) whose key is bound to this uid. The decrypted plaintext is itself a base32 string, sometimes padded with `=`; it must be used directly and must not be base32-encoded a second time.

### Aegis (`com.beemdevelopment.aegis`)

Offers two transports:

- **Module read**: The module reads the unlocked vault from the Aegis process. No password is needed, but Aegis must be unlocked (vault decrypted in memory) at the moment of import, and the module must be in Aegis's Xposed scope.
- **Root file read**: TOTPull copies the encrypted `files/aegis.json` through libsu and decrypts it with the vault password you type in. No Xposed scope is needed. Biometric-only backups cannot be opened this way; re-export from Aegis with a password.

### Microsoft Authenticator (`com.azure.authenticator`)

Stores OATH seeds in `databases/PhoneFactor` as a plain Base64 blob, with no keystore wrapping. Two transports are offered in **From an app**:

- **Module read**: With the module in scope, the injected process opens `PhoneFactor` directly and replies over the broadcast. No root is required, including under LSPatch.
- **Root database read**: TOTPull copies the database plus WAL/SHM through libsu and reads `accounts.oath_secret_key`.

Both paths decode the raw key from base64, re-encode it to base32, and import 8-digit SHA-1 TOTP codes.

### FreeOTP+ 3.8 (`org.liberty.android.freeotpplus`)

Keeps tokens in the Room database `databases/otp-token-db`, table `otp_tokens`. Default authentication stores `secret` as unencrypted Base32 (`encryptionType=PLAIN_TEXT`). Root copies the database with WAL/SHM through libsu; the module opens the same database in-process. Legacy `tokens.xml` is still read when present. JSON backup import accepts FreeOTP's signed-byte secrets.

### FreeOTP 2.0.6 (`org.fedorahosted.freeotp`)

Normal launch displays OTPs without re-entering the backup password: `Adapter.getCode` loads token metadata from `tokenStore`, then `Token.getCode` signs with `Mac.init(KeyStore.getKey(uuid))` on the per-token `PURPOSE_SIGN` hardware key—raw HMAC bytes never leave the keystore. The first-run password in `PasswordActivity` only calls `TokenPersistence.provision`; `tokenBackup.xml` decryption via `MasterKey#decrypt(password)` runs for restore/migration, not for everyday code display. FreeOTP 2.x keeps only metadata in `shared_prefs/tokenStore.xml`, so root cannot recover secrets from disk.

With the module in scope, TOTPull:

- Hooks `Token.parse` / `Adapter.add` to capture keys while they are still available in memory.
- Hooks `MasterKey#decrypt` (and related paths) to retain the PBKDF2-derived software AES key when you unlock FreeOTP's backup password.
- Writes `.totp_snapshot`.

The AndroidKeyStore `masterKey` alias is `PURPOSE_ENCRYPT`-only; backup `EncryptedKey` blobs in `shared_prefs/tokenBackup.xml` are wrapped with that handle but decrypted in-app with the captured software AES bytes—using the Keystore key in `Cipher.DECRYPT_MODE` throws `InvalidKeyException`. Tokens that were already on disk as hardware-sealed `PURPOSE_SIGN` keys and never written to backup remain non-exportable. JSON backup import still works.

### 2FAS Auth 6.1 (`com.twofasapp`)

Stores the live vault in the Room database `databases/database-2fas` (`local_services`, plus a `groups` table). On 6.1 that file is SQLCipher-encrypted, so platform SQLite cannot open a copied on-device database and there is no standalone root import. With the module in scope, TOTPull hooks `GetDatabaseMasterKey.execute`, `SupportOpenHelperFactory`, and the app's SQLCipher `SQLiteDatabase` to read the live database in-process and writes `.totp_snapshot`. Plaintext and password-encrypted `.2fas` backup import are fully supported.

### Authy 27.7.2 (`com.authy.authy`)

Keeps authenticator tokens in `shared_prefs/com.authy.storage.tokens.authenticator.xml`, under the key `com.authy.storage.tokens.authenticator.key` as a JSON array. When Authy has already unwrapped a token, `decryptedSecret` is the Base32 seed. Tokens that only carry `encryptedSecret` are skipped; if every token is still encrypted, import fails. On a rooted device with the fast path enabled, a successful module read also leaves `.totp_snapshot` for a later root copy without waking Authy.

### andOTP 0.9 (`org.shadowice.flocke.andotp`)

Stores the live vault as encrypted `files/secrets.dat` with Keystore material in `files/otp.key`; there is no standalone root import for the encrypted store. With the module in scope and andOTP unlocked, TOTPull hooks `EncryptionHelper.decrypt` in-process to capture the decrypted vault, then writes `.totp_snapshot`. Plaintext JSON backup import is fully supported.

### Stratum / Authenticator Pro (`com.stratumauth.app`)

Stores tokens in plaintext SQLite `databases/authenticator.db3` when no database password is set. With the module in scope, TOTPull opens that database in-process on `PROBE` and writes `.totp_snapshot`. Root can copy the same database directly (standalone import) or, after a module read, use the snapshot fast path.

### Bitwarden Authenticator (`com.bitwarden.authenticator`)

Keeps tokens in plaintext Room SQLite `databases/authenticator_database`. The module and standalone root import mirror the Stratum path (TOTP, HOTP, and Steam entries). JSON backup import remains available without root or a module.

### Bitwarden (`com.x8bit.bitwarden`)

Does not expose TOTP seeds on disk; root cannot import from live storage. With the module in scope and the vault unlocked, TOTPull hooks `com.bitwarden.vault.CipherView` as each decrypted login is constructed, captures `login.totp` values, and writes `.totp_snapshot`. Import still works from exported vault JSON or CSV without root or a module.

### Proton Authenticator (`proton.android.authenticator`)

Import-from-file only (JSON). It is not an Xposed extraction target.

## Injected Target-App Import Overlay

When an Xposed import wakes a scoped source app, that app displays a TOTPull status window while the module reads:

- **Window hosting & styling**: Hosted as an independent `WindowManager` surface (`TYPE_APPLICATION_OVERLAY` when the host can draw overlays, otherwise `TYPE_APPLICATION_ABOVE_SUB_PANEL`) so it stays on top across Activity transitions and unlock screens. It mirrors TOTPull's `prism_ui` card language using pure Android Framework Views and follows TOTPull's per-app language setting even when the device system locale differs.
- **Action needed & live waiting state**: If the source app still requires an unlock or another user action, the card switches to **Action needed** with the next step instead of a generic read failure, and retry probes do not flicker the card back to **Reading**. This waiting state is reported to TOTPull as a live status rather than a failed import: the codes list keeps a pending banner with the same unlock hint, tapping the banner returns to the source app, and heartbeats while the source app stays in the foreground keep the round open.
- **Round correlation (`round_id`)**: When the vault is finally read, the success payload rides back on both the return Intent and the result broadcast, sharing one `round_id` so ColorOS cannot drop the real entries behind a stale waiting report or import the same batch twice.
- **Round completion (`ROUND_DONE`)**: After the vault consumes the result, the pending import is cancelled, or the round times out, TOTPull sends a `ROUND_DONE` signal. The overlay is dismissed and does not reappear the next time the source app is opened, and a late retry probe cannot trigger a new fallback exit.
- **Collapse, Cancel & Dragging**:
  - The expanded status card provides a **Cancel** button and a **Collapse** toggle that shrinks it into a compact `TOTPull · <status>` floating pill (tap to expand again).
  - Tapping **Cancel** switches the overlay to `TOTPull · Cancelling`, stops the heartbeat, and runs the same return-to-TOTPull + restricted exit-fallback flow, staying visible (with **Cancel** hidden) until TOTPull acknowledges the cancel, clears the pending-probe banner, and sends `ROUND_DONE` to dismiss it.
  - Both the card and pill can be dragged anywhere within screen-clamped bounds (respecting system bar insets and horizontal margins), keeping collapsed state and dragged coordinates within the same round and resetting on a new round.

# Architecture & Internals

[English](architecture.md) | [简体中文](architecture_zh.md) | [README](../README.md)

This document covers TOTPull's import/export pipeline, `prism_ui` transfer sheets and motion, `.totpull` private backup and local auto-backup, supported third-party formats, Steam deeplink dialects, vault storage security, App Lock and privacy controls, predictive back handling, and the Settings architecture.

## Import and Export Internals

### Unified parser

Imports from file, clipboard, shared text, `otpauth://` / `otpauth-migration://` deeplinks, and the camera scanner all go through the same parser:

- Valid short Base32 secrets are accepted inside structured imports where the format allows.
- Unrecognized JSON is walked recursively for nested secret fields.
- CSV/TSV handling recognizes a broad set of OTP column headers.
- Exports are scanned for embedded `otpauth://` URIs after unescaping common JSON/XML encodings.
- Duplicate secrets are kept; de-duplication is a separate vault tool.
- Imports that skip Yandex or mOTP rows show an explicit skipped-count warning.

### Export sheet, transfer picker, and navigation stack

- **Export all sheet**: Opens a `prism_ui` bottom sheet from Settings → Data & backup, the Codes overflow menu, Vault Tools, the multi-select bar, and group export. The sheet keeps **Export all** and the candidate count pinned at the top while the featured **TOTPull Encrypted Backup** card and the grouped backup-file and migration rows (with format pills and short descriptions) scroll beneath.
- **Trailing chevron rules**: Trailing right chevrons appear only on rows that open a submenu: **From an app** keeps its chevron, and inside that list only extractable apps that also support root show a chevron before the Level-3 route page. File-format rows and Xposed/Root route rows start the action directly.
- **Export Level-2 transition**: Tapping an export format stays in the same sheet and pushes a Level-2 transfer picker with the `prism_ui` horizontal slide, covered-page dim, and height morph; the circular back button and nested predictive back return to the format list. If the chosen mode has no exportable entries, TOTPull shows the empty-export toast and stays on the format list.
- **Transfer picker layout & sizing**:
  - Displays entries in alphabetical order with live multi-token search in a bottom-anchored search bar, muted unsupported rows, already-in-vault badges, and a compact Cancel / Confirm row that stays disabled until at least one entry is ticked.
  - Each entry is a compact two-line row: issuer or name with an inline type pill, then a single secondary line of account and source.
  - The header and summary stay at the top; the entry list sits in the middle; and the **All / Invert / New only** chips sit in the bottom control cluster directly above Cancel / Confirm and the search bar, so every interactive control stays within thumb reach.
  - A short picker, including a 1-entry clipboard, QR, Steam, or Riot import, wraps to its natural height with no empty gap above those bottom controls. A long list grows up to `640.dp` and then scrolls.
  - Typing a search query locks that unfiltered height so the sheet does not jump, while the filtered rows stay anchored directly above the chips, Cancel / Confirm, and the search bar, including when Export Level-2 is filtered down to one row.
  - Confirming returns the selected entries in the original input order. The transfer request is consumed as soon as the sheet opens, and a handled import intent is cleared, so dismissing with back and later switching language cannot reopen the previous picker.
- **In-app import navigation stack**:
  - **Paste from clipboard**, **Scan QR code**, **Import from file**, and **Root import** stay inside the open Import sheet and push a nested **Import confirmation** page with the same `prism_ui` horizontal slide, covered-page dim, and height morph used by Export Level-2.
  - The circular back button, Cancel, and nested predictive back return to the exact previous Import page (**Add**, file formats, or the app route page), and from there Back continues stepping back through **From an app** to **Add** and then closes the sheet.
  - Leaving TOTPull for an external Xposed app or **Manual entry** still dismisses Import first so the pending-probe banner stays visible on the codes list.
  - When that Xposed probe returns with entries, TOTPull reopens the nested **Import confirmation** on the same Import stack: Back goes **Import confirmation → From an app → Add** for Steam, Riot, and Google Authenticator, and **Import confirmation → the app route page → From an app → Add** for Aegis or Microsoft Authenticator module reads.
  - External deeplinks and share intents that arrive with Import closed and no pending Xposed return still open a standalone transfer sheet with the spring slide-up.
  - Opening Import, pushing **From an app** and an extract route, then predictive-back popping each level, uses the sheet's own height morph without an outer size animation.

### Codes page dock, haptics, and drag-and-drop motion

On the Codes page, the floating dock sits close to the gesture navigation pill. With haptic feedback enabled, tapping Codes or Settings, dragging across the dock, flicking to the other tab, and tapping **+** each produce a short hardware tick. Long-pressing a drag handle lifts the card with a spring scale and shadow, sinks the bottom dock pill, and scales the **+** button out in place. On release the floating card flies back, shrinks slightly past rest, then rebounds to full size. The dock pill and the **+** button stay hidden through finger-up and that settle, then the dock returns and the **+** button scales and fades back in after the card has landed in its slot.

## TOTPull Private Backup and Local Auto-Backup

### Private backup format (`.totpull` / `.totpull.json`)

- **Encrypted `.totpull`**: JSON envelope with `format: "totpull-backup"`, `version: 1`, `encrypted: true`. The inner document is derived with scrypt (`N=32768`, `r=8`, `p=1`, 32-byte salt, 32-byte key) and encrypted with AES-256-GCM (12-byte IV, 128-bit tag).
- **Plaintext `.totpull.json`**: The same document with `encrypted: false`.

The plaintext document preserves, in exact custom vault order:

- Every entry field: `id`, `name`, `issuer`, `group`, `note`, `secret`, `type`, `algorithm`, `digits`, `period`, `counter`, `pin`, `usageCount`, `lastUsedAt`, `pinned`, `iconKey`, `sourcePackage`, `sourceLabel`.
- Grouping mode (`groupMode`: `source`, `folder`, or `none`).
- Sort mode (`sortMode`: `custom`, `name`, `account`, `recent`, `usage`, `group`) and sort direction (`sortDescending`).
- Collapsed sections (`collapsedSections`).
- Display and behavior preferences: theme mode, dynamic color, AMOLED dark, hide codes, next-code preview, secure screen, haptic feedback.

On import, after confirming which rows to add, TOTPull asks whether to **Restore layout and order** or keep **Entries only**. Restoring layout applies grouping, sorting, collapsed sections, and preferences. Custom vault order is restored as a 1:1 list when the vault was empty; a merge appends the imported rows in the backup's order.

When creating a new backup passphrase for encrypted export or auto-backup, TOTPull shows a real-time strength hint; decrypting an existing backup does not show that hint and is never blocked by it.

### Local auto-backup

**Settings → Data & backup** offers a streamlined 3-row **Local auto-backup** section: **Auto-backup settings**, **Back up now**, and **Restore points**:

- **Auto-backup settings**: Opens a `prism_ui` sheet where you pick a schedule (**Off**, **Daily**, **Every 3 days**, or **Weekly**), set, change, or clear the backup passphrase, choose retention (**Keep backups**: **3**, **5**, or **10** copies; default **5**), and manage the storage folder. Opening **Auto-backup settings** without a saved passphrase first opens the passphrase creation dialog (with real-time strength hint) via `AutoBackupPolicy.settingsEntryAction` / `UiBridge.Host.onSetAutoBackupPassphraseThen`, proceeding into the settings sheet only after a valid passphrase is saved (canceling stays out), and clearing the passphrase from inside the sheet dismisses it immediately. Files go to a default app-managed backups folder (`getExternalFilesDir("backups")`, or `filesDir/backups` when external storage is unavailable), so no Storage Access Framework folder is required; **Choose custom folder** can still point auto-backup at a SAF tree, and **Reset to default folder** returns to the app-managed directory.
- **Scheduled execution**: Scheduled runs use a persisted `JobScheduler` job with no network requirement; `AutoBackupJobService` executes each due check on a background thread.
- **Back up now**: Writes an immediate encrypted `.totpull` backup through `AutoBackupManager`, bypassing the periodic interval wait, and stores the full vault layout (`groupMode`, `sortMode`, `sortDescending`, `collapsedSections`) together with display and behavior preferences while reporting the latest success, skip, or error (including Keystore invalidation and revoked SAF permission).
- **Restore points**: Opens a `prism_ui` sheet listing saved `.totpull` snapshots newest-first with timestamps and file sizes; tapping a snapshot restores it using the saved passphrase (or falls back to a manual password prompt if no passphrase is saved or it does not match), and individual snapshots can be deleted from the sheet.

## Standard and Third-Party Formats

### Export formats (whole vault or one source group)

- TOTPull encrypted backup (`.totpull`)
- TOTPull plaintext backup (`.totpull.json`)
- Encrypted Aegis JSON
- Plaintext Aegis JSON — importable by Aegis itself
- **2FAS encrypted and plaintext `.2fas` backups** (`ExportFormats.TWOFAS_ENCRYPTED` / `ExportFormats.TWOFAS_PLAIN`) — generated by `TwoFasVault.exportEncrypted` and `TwoFasVault.exportPlain` in schema v4 (`schemaVersion: 4`), supporting TOTP, HOTP, and Steam (`tokenType`) and mapping `entry.group` deterministically to 2FAS `groups` / `groupId`. Encrypted `.2fas` derives a 256-bit key with PBKDF2-HMAC-SHA256 (10,000 iterations) and encrypts `servicesEncrypted` / `groupsEncrypted` via AES-256-GCM (128-bit tag), zeroing the plaintext JSON byte buffers and derived key after encryption.
- `otpauth://` text — one URI per line
- Deep link — sends `otpauth-migration://offline?data=…` intents through the system chooser. Google's migration protobuf carries at most ten entries per link, so the vault is batched and you pick a batch first. Field numbering follows Google's schema: `1 secret, 2 name, 3 issuer, 4 algorithm, 5 digits (SIX=1 / EIGHT=2), 6 type (HOTP=1 / TOTP=2), 7 counter`. Almost no validator registers a handler for the migration scheme; Google Authenticator and Aegis read it as QR codes, and TOTPull itself is listed as a round-trip target. Steam tokens have no migration representation and are left out of this mode.
- **Google Authenticator QR** — the same migration payloads rendered as QR codes, ten entries per page.
- Single-entry **Send to authenticator** (entry menu) — one `otpauth://` deep link handed to the validator of your choice. Validators that never registered the scheme (notably Google Authenticator) will not appear; use a QR export for those.

### Unprivileged import formats (no root, no module)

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

**Import from file** lists these formats in a `prism_ui` sheet with a bottom-anchored search bar.

### Steam entries and deeplink dialects

Steam's 5-character code type has no standard `otpauth` representation, and every validator speaks a different dialect:

- `otpauth://steam/...` — What TOTPull exports; understood by Stratum (Authenticator Pro) and TOTPull itself. Bitwarden's parser ignores this host, so it never appears in the chooser.
- `otpauth://totp/Steam:...&issuer=Steam` — The common convention (Aegis exports this), but Bitwarden imports it **wrong**: the generated code comes out numeric instead of Steam's alphanumeric 5-character set (unfixed as of 2026-06, steamguard-cli#468). KeePassXC / gopass additionally want an `encoder=steam` parameter Bitwarden ignores.
- `steam://SECRET` — Bitwarden's only Steam format. The **Bitwarden Authenticator** app reads it (the password-manager app itself dropped the hand-typed field), so for Bitwarden the entry menu offers **Copy Bitwarden Authenticator secret**: it puts `steam://<secret>` on the clipboard for pasting or importing there. The deep-link item still works for Stratum-style validators.
- **Scan QR code** — The in-app camera scanner reads single `otpauth://` QR codes and Google migration QR codes (ten-entry batches included), so you can pull entries in from any validator that exports them as images without file or clipboard round-trips.

## Vault Storage and Security

- **Encrypted vault & trash blobs (`vault.bin`, `trash.bin`)**: Vault entries are written as a single AES-256-GCM blob (`vault.bin`) in the app's private directory, and soft-deleted entries are persisted separately in `trash.bin` by `TrashStore` using Android Keystore alias `totpull_trash_key_v1` (AES-256-GCM with atomic temp-file writes). Because keys live in the Android keystore, neither file can be decrypted off the device; changing the package name changes the uid and key, so a renamed build starts empty.
- **Buffer zeroing**: After a vault read or write, `TotpStore` zeros the plaintext buffer; `TrashStore` similarly zeros decrypted and serialized plaintext buffers around `trash.bin` reads and writes. Encrypted `.totpull` encode and decode in `TotpullBackup` zero the plaintext document and derived key, `TwoFasVault.exportEncrypted` / `decrypt` zero plaintext JSON buffers and derived keys, and `AutoBackupPasswordCipher` zeros wrap and unwrap buffers after the auto-backup passphrase is sealed or opened.
- **Cloud backup & transfer exclusion**: The manifest sets `allowBackup="false"` and, on Android 12+, `dataExtractionRules` plus `fullBackupContent` exclude every domain so cloud backup and device-to-device transfer cannot copy vault or preference files.
- **Corruption handling**: If `vault.bin` or `trash.bin` ever becomes unreadable, `TotpStore` and `TrashStore` set read-failed guards and refuse to overwrite the file with an empty list. Contents cannot be recovered from TOTPull, though clearing app data from system settings removes the broken file and key and lets you import again; original source apps still hold their copies when extraction was used.
- **Startup Base32 normalization**: On startup the vault is normalised once: secrets that an older build double-encoded are rewritten to canonical base32 so exports and de-duplication use the same value as code generation.

## Privacy, App Lock, and Vault Actions

### App Lock and Biometrics

- **PIN & lockout**: **App Lock** lives under **Settings → Privacy & display**. Enabling it asks for a 4-to-8 digit PIN, stored only as a salted PBKDF2-HMAC-SHA256 hash. PIN verification runs off the main thread. Failed PIN attempts persist across process restarts: 5–7 failures start a 30-second cooldown, 8–9 failures 2 minutes, and 10 or more 5 minutes. If the wall clock jumps backward, remaining lockout is clamped to that 5-minute maximum.
- **Lock gate & accessibility isolation**: After a cold start, or after the configurable auto-lock timeout (**Immediately**, 30 seconds, 1 minute, or 5 minutes), TOTPull shows a full-screen `prism_ui` lock gate. While that gate is showing, the codes list, Settings, sheets, and dialogs are unmounted so TalkBack and accessibility dumps see only the lock screen.
- **Biometrics**: Optional biometric unlock uses `BiometricPrompt` when the device has enrolled biometrics; on API 30+ TOTPull requires `BIOMETRIC_STRONG`. Right after confirming a new PIN while enabling App Lock (from Settings or Onboarding, never when merely changing a PIN), `AppLockBiometricPromptPolicy.shouldOfferAfterPinSetup` checks biometric availability and shows a `prism_ui` `FlAlertDialog` in `HostDialogOverlay` offering to enable biometric unlock alongside the PIN. Turning biometric unlock on (from that prompt or the Settings toggle) first runs a live biometric check (`enableAppLockBiometricWithVerification`); canceling or failing that check leaves the option off. When biometric unlock is enabled, both the lock screen and the re-authentication sheet automatically prompt biometrics first (once on open, with PIN fallback).
- **One-shot suppression for `Immediately` auto-lock**: Setting **Auto-lock** to **Immediately** temporarily suppresses false locks during Xposed target-app imports, camera/QR scanning, entry/group editors, and file/folder pickers via a bounded 3-minute one-shot window, while normal backgrounding (Home, app switcher, or screen off) still locks immediately. Configuration changes (`isChangingConfigurations()`) and explicit language-switch `recreate()` calls do not record a background trip in `onStop()` (and do not install a suppression window), so switching language stays unlocked while a subsequent Home press still locks immediately. Finishing `MainActivity` (for example pressing Back from the codes list to Home) clears any leftover one-shot suppression so the next launch locks immediately. Theme or language recreation does not clear that window.
- **Re-authentication & secondary activities**: When App Lock is enabled, **Export all** / backup export, group export (`EditGroupActivity.EXTRA_EXPORT_GROUP`), **Back up now**, **Empty trash**, and **Clear vault** require PIN or strong-biometric re-authentication. Edit, group-edit, and QR-scan activities return to that lock gate if the vault is locked, including a cold launch of those screens.

### Screenshot blocking, clipboard, Trash, Vault health, and vault actions

- **Block screenshots**: Applies `FLAG_SECURE` on the codes list, settings, lock gate, Compose entry editor, group editor, and scanner, matching the `secure_screen` preference.
- **Clipboard & Undo**: Tapping a card copies the current code and shows **Code copied**. The toast does not echo the plaintext OTP digits. **Settings → Privacy & display → Clear copied codes** can wipe that clipboard value after **30 seconds**, **60 seconds**, or leave it (**Off**), unless you copied something else in the meantime. If a vault write fails, the in-memory list rolls back to the previous snapshot. Deleting entries, and advancing an HOTP counter by copying, shows a `prism_ui` Undo banner for five seconds so the previous vault state can be restored.
- **Trash / Recycle Bin (`TrashEntry`, `TrashStore`, `TrashSheet`)**: Deleting entries (single, multi-select, or group delete) moves copies into `trash.bin` stamped with `deletedAt`. Items expire after 30 days (`TrashEntry.RETENTION_DAYS = 30`) and are auto-purged on startup and trash operations. Tapping **Undo** on the 5-second delete banner removes the restored entry IDs from trash (`removeUndoIdsFromTrash`) so restored items do not linger in Trash. **Settings → Data & backup → Trash** opens `TrashSheet` (newest-first with remaining-day badges), supporting per-item **Restore** (rolling the item back into trash if `TotpStore.save` fails), per-item permanent **Delete**, and **Empty trash** (guarded by a confirmation dialog and App Lock re-authentication, wiping `trash.bin` and deleting `totpull_trash_key_v1`).
- **Offline Vault health check (`VaultHealthPolicy`, `VaultHealthSheet`)**: **Settings → Data & backup → Vault health** runs an in-memory offline audit without touching network or disk, reporting overall status (`HEALTHY`, `ATTENTION`, or `ACTION_NEEDED`) and issue counts across duplicate canonical secrets (`TotpGenerator.canonicalSecret`), weak/short secrets (`< 10` decoded bytes / `< 80` bits), missing issuers, ungrouped entries, and a security checklist covering App Lock, recent encrypted `.totpull` backup within 30 days, and local auto-backup, with direct jump actions to **Deduplicate**, **Open App Lock**, or **Back up now**.
- **Backup reminder**: When the vault has entries and no encrypted `.totpull` backup has been saved, or the last encrypted backup is older than 30 days, the codes list shows a backup reminder and **Data & backup** reports **Last encrypted backup**.
- **QR share cleanup**: Sharing a QR image writes a cache file, grants a temporary read URI, and puts a short caption in `EXTRA_TEXT` rather than the raw `otpauth://` URI. Temporary QR files are cleaned up afterwards.
- **Compose dialogs (`HostDialogs`) & list actions**: Password, progress, restore-layout, and folder-rename prompts use `prism_ui` Compose dialogs (`HostDialogs`) instead of legacy Material alert dialogs. Multi-select can pin or unpin the chosen rows. Deduplicate confirmation names the keeper entries that will stay. TalkBack labels cover the codes list actions. A source group can be re-synced from its original app.

### Multi-pack Aegis icon system

- Codes cards use letter badges by default. **Settings → Appearance & language → Icon pack** opens a full-screen `prism_ui` **Icon packs** subpage (`IconPackManagerPage` / `AppearanceL3Page.ICON_PACKS` with a circular back button and follow-the-finger predictive back) supporting multiple coexisting Aegis icon packs alongside **Import local ZIP** through the Storage Access Framework.
- **Storage & legacy migration (`IconPackRegistry`, `IconPackManager`)**: Installed packs are stored privately under `filesDir/icon_packs/<packId>/` (with `meta.json` and extracted pack files), and priority order is persisted atomically in `filesDir/icon_packs/registry.json`. Existing single-pack installs under legacy `filesDir/icon_pack/` are migrated automatically on first access without data loss.
- **4 curated preset online sources**: `IconPackRegistry.PRESET_SOURCES` bundles the 4 community packs from `beemdevelopment/aegis#icon-packs`: `aegis-icons` (`aegis-icons/aegis-icons`), `delta-aegis-icons` (`Delta-Icons/aegis`), `aegis-simple-icons` (`alexbakker/aegis-simple-icons`), and `aegis-simple-icons-outlined` (`michaelschattgen/aegis-simple-icons-outlined`). `IconPackManager.downloadPresetPack` and `checkPresetPackUpdate` query the GitHub Releases API to select versioned release ZIP assets (`selectReleaseAsset`) and read release SHA-256 digests (`compareVersions`), skipping redundant downloads when the installed pack already matches.
- **Priority reordering, foreground update pre-check & Add icon pack sheet (`IconPackManagerPage`, `IconPackManagerOverlays`)**: Installed packs display `#1`, `#2`, ... rank badges and a trailing `≡` (`ic_menu`) handle per row (`InstalledPackCard`): tapping anywhere on the card (including the `≡` handle) opens the `FlClashPopoverMenu` (`FlPopoverMenu`) anchored to the trailing `≡` handle (`anchorIconRes = R.drawable.ic_menu`), while long-press + drag on the right `≡` handle reorders priority (`IconPackInstalledReorderList` and `IconPackDragOverlay`), reusing `CodesScreen`'s `animateItem` placement spring (`Spring.DampingRatioNoBouncy`, `Spring.StiffnessMediumLow`), `LongPress` / `TextHandleMove` haptic feedback, and floating `DragOverlay` physics (spring lift to `1.045f` scale / `22f` shadow, then on release `withFrameNanos`-aligned spring fly-back, `0.955f` → `1.00f` shrink-rebound, and shadow fade-out before committing `reorderPacks`). Opening **Icon packs**, **Add icon pack**, or a preset pack's menu runs a foreground session-cached update pre-check (`ensureOnlineChecked` / `openMenu`, cached in `packCheckResults`): the **Add icon pack** sheet's `PresetSourceRow` keeps the disabled **Up to date** pill when already current, while the installed pack's popover menu omits the **Update** / **Up to date** item unless `checkResult?.state == UpdateCheckState.UPDATE_AVAILABLE` (so up-to-date online packs show only **Check for updates** and **Remove icon pack**). The top toolbar provides manual **Check all updates** (`checkAllOnline`) and `+` **Add icon pack** opening `AddIconPackSheetContent`, which hosts the 4 Aegis preset online sources (with a live `IconPackProgressCard` progress bar showing percentage and byte counts plus an extraction indicator while locking concurrent actions via `actionsEnabled`) alongside **Import local ZIP** (`importFromUri`).
- **Multi-pack resolution, 8 MB `LruCache`, frame-0 peek & background preload**: `IconPackRegistry.resolvePackIcon` (and `IconPackManager.resolvePackIcon`) resolves qualified `iconKey` values (`packId::filename`, via `encodeIconKey` / `parseIconKey`) against that exact pack first, falls back across installed packs in priority order for legacy unqualified filenames, and otherwise runs issuer auto-matching (`AegisIconPack.matchIssuer`, case-insensitive including domain stems such as `github.com`) across packs in priority order so the highest-ranked matching pack wins. SVG icons render via AndroidSVG into an 8 MB `LruCache<String, Bitmap>` keyed by `packId::filename@sizePx` (`buildBitmapCacheKey`, `loadIconBitmapForPack`) backed by a lock-free `@Volatile` `loadedPacksSnapshot` (`peekLoadedPacks` + per-snapshot `ConcurrentHashMap`). Zero-disk-IO, lock-free synchronous `peekCachedIconBitmap` and `peekCachedIconBitmapForPack` supply cached bitmaps on frame 0 across `IssuerBadge` (`CodesScreen`, `38.dp`), `EditIconSelectorRow` (`EditScreens`, `36.dp`), and `IconPickerPreview` (`IconPickerSheet`, `40.dp`), while `CodesPage` runs `IconPackManager.preloadVaultIcons` on `Dispatchers.IO` at `36.dp` / `38.dp` / `40.dp` whenever vault entries or pack versions change to eliminate icon flash across page transitions, Edit Entry, and `IconPickerSheet`.
- **Multi-pack custom icon picker (`TotpEntry.iconKey`, `IconPickerSheet`)**: Each entry stores an optional `iconKey` persisted in `vault.bin` and `.totpull` / `.totpull.json` backups. In `EditEntryActivity`, tapping the **Icon** row opens `IconPickerSheet`, which renders a virtualized 4-column `LazyVerticalGrid` (`ICON_PICKER_GRID_COLUMNS = 4`), a full-width **Auto (match by issuer)** tile (`IconPickerAutoCard` to clear `iconKey`), scrollable pack filter chips (**All packs** plus each installed pack when 2+ packs exist), and a bottom-anchored `ImportSearchBar` filtering via `filterIconPickerItems` / `IconPackRegistry.searchPackIcons` by icon name, issuer, category, filename, or pack name.
- TOTPull never checks for or downloads an icon pack in the background when those pages are closed; the `INTERNET` permission is used only in the foreground for the session-cached pre-check on opening **Icon packs**, **Add icon pack**, or a pack's menu, and when you manually tap **Download**, **Update**, **Check for updates**, or **Check all updates**.

### Onboarding, Widget, Tile, and Editors

- **First-run onboarding (`FirstLaunchOnboardingScreen`) & replay**: Runs as a full-screen 5-step interactive `prism_ui` setup wizard (`OnboardingPolicy.ONBOARDING_STEP_COUNT = 5`) on brand-new installs with an empty vault and unfinished setup (`OnboardingPolicy.shouldShowFirstLaunchGuide`: `!guideDone && !vaultHasEntries && !setupDone`; upgrading users with existing entries or completed setup are not interrupted). Built on a parallax `HorizontalPager` (`onboardingParallax`, with `userScrollEnabled = !iconPackState.isDragging` during Step 4 pack reordering) with a top step counter, animated progress bar, **Skip** pill, and full `strings.xml` localization across all 5 steps. Its bottom navigation bar animates smoothly across all 5 steps using a spring `animateContentSize` (`dampingRatio = 0.85f`, `stiffness = 420f`), `AnimatedVisibility` horizontal expand/shrink for **Back** (`expandHorizontally` / `shrinkHorizontally` + fade) and vertical expand/shrink for **Enter Vault** (`expandVertically` / `shrinkVertically` + fade), and `AnimatedContent` fade crossfading the primary CTA label between **Next** and **Start Importing**:
  - **Step 1 — Welcome & Appearance / Language (`WelcomeAppearanceStep`)**: Displays a live mock TOTP card (`LiveMockTotpCard` with 30-second countdown ring) alongside inline segmented **Language** and **Theme** controls plus **Dynamic color** and **AMOLED black** toggles. Switching language keeps onboarding open on the exact step across `recreate()` via `UiBridge.onboardingActive`, `UiBridge.onboardingPageIndex` (clamped by `OnboardingPolicy.clampOnboardingPage`), and `UiBridge.onboardingReplayActive`, while `MainActivity.onSelectLanguage` checks `OnboardingPolicy.shouldRestoreSettingsAfterLocaleChange` so onboarding does not jump to Settings.
  - **Step 2 — Device Environment & Guided Permissions (`EnvironmentCheckStep`)**: Detects live mode (`Full`, `Xposed`, `Root`, or `Permissions limited`), Xposed readiness and API level, root grant state, and installed/scoped authenticator counts. When Root or Xposed is missing, status badges flag **Root missing** / **Xposed missing** (or a warning **Permissions limited** hero card when neither is granted) and guided cards appear below: **Request Root permission** (`UiBridge.host?.onRedetectRoot()` for Magisk, KernelSU, or APatch), **Xposed module not active** guidance (LSPosed scope or LSPatch patching) with a **Re-check permissions** action (`HookStatus.isActive()`, `Capabilities.hasRoot`, `UiBridge.refreshInfo()`), and a one-tap **Request Xposed scope** button (`UiBridge.host?.onRequestModuleScope()`) when the module is active and unscoped supported apps are installed.
  - **Step 3 — Privacy & App Lock (`PrivacySetupStep`)**: Provides quick **App Lock (PIN & Biometrics)** setup (`UiBridge.requestAppLockSheet`), **Block screenshots** (`FLAG_SECURE`), and **Clear copied codes** (**Off** / **30s** / **60s**) toggles with a live status card.
  - **Step 4 — Local Auto-Backup & Multi-Pack Icon Management (`BackupAndIconsStep`)**: Opens the **Auto-backup settings** sheet (`CodesSheet.AUTO_BACKUP_SETTINGS`, gated by mandatory passphrase setup when none is saved) and embeds full multi-pack icon management reusing `IconPackManagerState`, `IconPackInstalledReorderList`, and root-level `IconPackManagerOverlays`. The section header and empty/footer CTAs open `AddIconPackSheetContent` (providing all 4 Aegis preset online sources plus **Import local ZIP**; nothing downloads automatically) alongside foreground **Check all updates** (`checkAllOnline`) and session-cached pre-checks (`ensureOnlineChecked`), while installed packs support `#1`/`#2` priority long-press drag-to-reorder on the trailing `≡` handle and whole-card tap to open the `FlClashPopoverMenu` (`FlPopoverMenu`).
  - **Step 5 — Ready Summary (`ReadySummaryStep`)**: Shows a live configuration checklist across appearance, extraction mode, App Lock, local auto-backup, and icon packs, with **Start Importing** and **Enter Vault** CTAs. Any user can replay the wizard anytime from **Settings → View onboarding guide** (`onReplayOnboarding`).
- **Home-screen widget & Quick Settings tile**: `TotpWidgetProvider` and `TotpTileService` never show plaintext codes while App Lock or Hide Codes is on; they show a locked or hidden placeholder instead.
- **Entry & group editors**: Manual entry and group editing use `prism_ui` Compose `EditEntryActivity` and `EditGroupActivity`. The editor Name field keeps inner padding so text is not clipped by the rounded card corners.

## Predictive Back, System Bars, and Settings Architecture

### Predictive back and transparent system bars

- **ColorOS 17 predictive back workaround**: On ColorOS 17, home-screen predictive back can still play the system return-to-home animation after a cold start, while in-app menus, nested submenus, sheets, dialogs, and editors freeze at the start of the gesture until the window attributes are pushed again. TOTPull re-applies the current window attributes when those activities attach, which restores follow-the-finger progress without toggling **Block screenshots**.
- **Transparent system bars**: The status and navigation bars stay transparent, including during predictive-back animations, so the gesture pill sits on the page or wallpaper instead of an opaque bar.

### Settings hub and Level-2 pages

- **Level-1 hub**: Short hub with the current-mode card, **Appearance & language**, **Privacy & display**, **Root**, **Xposed**, **Data & backup**, **View onboarding guide**, **Version**, and **Project repository** (`https://github.com/blockman3063/TOTPull`). Tapping the repository row opens that URL in the browser; if no browser handles the intent, TOTPull copies the URL and shows a toast.
- **Level-2 pages & chevrons**: Detailed controls live on `prism_ui` Level-2 pages with a circular back button and follow-the-finger predictive back. Trailing right chevrons appear only on rows that open a Level-2 page or a sheet: **Appearance & language**, **Privacy & display**, **Xposed**, **Data & backup**, **Export all**, **Manage folders**, **Trash**, and **Vault health**. Direct actions such as **Language**, **Request scope**, **Restart scoped apps**, **Hot reload**, **Deduplicate vault**, **Clear vault**, **View onboarding guide**, and **Project repository** have no trailing chevron.
- **Appearance & language**:
  - **Language** opens a compact `prism_ui` bottom sheet with **System default**, **Simplified Chinese**, and **English**, plus a bottom-anchored search bar that filters those options by localized label, native name, and common keywords. The option rows stay dense, and filtered results sit directly above the search bar with no empty gap.
  - Switching theme crossfades colors in place, and switching language recreates the activity with a short snapshot crossfade; both stay on the **Appearance & language** Level-2 page.
  - **Icon pack** on that page shows **None** or the top-priority pack summary (single pack `name · count`, or multi-pack `topName +N · totalCount`), and pushes the full-screen **Icon packs** Level-3 subpage (`IconPackManagerPage`) with root-level `IconPackManagerOverlays` for row popover menus and the `+` **Add icon pack** sheet.
- **Xposed page**: Shows framework status, API level, and scoped-versus-installed counts, plus bulk scope request, restart scoped apps, fast path, hot reload, and the supported-apps list with scope badges in the same category-then-label order as **From an app**; when the module is active, each installed app row also places a right-aligned **Request** (when unscoped) or **Remove** (when scoped) scope button via `XposedService` API 102.
- **Privacy & display page**: Holds **Block screenshots**, hide codes, next-code preview, haptic feedback, **Clear copied codes** (30 seconds / 60 seconds / Off), and **App lock** settings.
- **Data & backup page**: Shows **Export all**, **Last encrypted backup**, **Deduplicate**, **Manage folders**, **Trash** (with unexpired item count), **Vault health**, and the 3-row **Local auto-backup** section (**Auto-backup settings** sheet, **Back up now**, and **Restore points** sheet).
- **Dock synchronization**: The floating dock follows live Level-2 progress, so it glides back in with Level-1 as soon as the page slides back or during interactive predictive back, and dock taps stay blocked only while Level-2 is still covering the hub.

# TOTPull

[English](README.md) | [简体中文](README_zh.md)

TOTPull is an offline Android two-factor authenticator vault that extracts TOTP, HOTP, and Steam seeds from other apps' private storage so you can keep generating your codes across device switches or client uninstalls. When a source app protects secrets with keys bound to its own app identity, TOTPull extracts them in-process via an Xposed module; supported plaintext or password-encrypted stores can also be read with root, while file, QR code, clipboard, and backup imports work without root or a module.

## Highlights

- **Multi-app on-device extraction**: Pull seeds directly from supported authenticators and apps via Xposed (LSPosed / LSPatch) or standalone root reads.
- **Broad import and export**: Import from files, the in-app camera QR scanner, clipboard, shared text, and migration links across Aegis, 2FAS, Stratum, Bitwarden, FreeOTP / FreeOTP+, andOTP, Proton Authenticator, Ente Auth, KeePass, Steam `.maFile`, and generic CSV/TSV; export to encrypted or plaintext backups (including `.2fas`), `otpauth://` URIs, or Google Authenticator QR batches.
- **Encrypted backup and local auto-backup**: Save lossless encrypted `.totpull` (or plaintext `.totpull.json`) backups with entries, folders, sort order, and preferences intact, and schedule automatic local backups with retention limits and one-tap restore points.
- **App Lock, Trash, and Vault health**: Protect the vault with a PIN and optional strong biometrics, configurable auto-lock, screenshot blocking, automatic clipboard clearing, locked/hidden placeholders on the home-screen widget and Quick Settings tile, an encrypted 30-day Recycle Bin (Trash) for deleted codes, and an offline Vault health check.
- **Optional multi-pack Aegis icons**: Keep clean letter badges by default, or install multiple coexisting icon packs with priority ordering—manually downloading from 4 curated Aegis community sources (`aegis-icons`, `delta-aegis-icons`, `aegis-simple-icons`, `aegis-simple-icons-outlined`) with foreground session-cached and manual update checks or importing local ZIPs—alongside priority-based issuer auto-matching, background icon preloading, and per-entry custom icon selection.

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
| 2FAS Auth<br>`com.twofasapp` | ❌ | ✅ | ✅ `.2fas` | — | — | ✅ `.2fas` |
| Authy 27.7.2<br>`com.authy.authy` | ❌ | ✅ | ⚠️ dump | — | — | — |
| andOTP<br>`org.shadowice.flocke.andotp` | ❌ | ✅ unlocked | ✅ JSON | — | — | — |
| Proton Authenticator<br>`proton.android.authenticator` | — | — | ✅ JSON | — | — | — |

Legend:

- `✅` Fully supported for that path.
- `⚠️` Works with a caveat: Bitwarden imports Steam deeplinks with the wrong code type; Authy only yields tokens that are already unwrapped in storage; FreeOTP 2.x requires the Xposed module to capture newly added tokens or tokens unlocked with your backup password, while older hardware-sealed tokens remain non-exportable.
- `❌` Blocked by the target app: secrets cannot be decrypted outside the owning process, or the client provides no import or export path.
- `—` Not implemented in TOTPull (either on-device extraction or a dedicated export into that app).

Standalone root import (no Xposed module required) is available for Microsoft Authenticator, Aegis (with your vault password), FreeOTP+ 3.8, Stratum (when no database password is set), and Bitwarden Authenticator. For other apps that use keystore or encrypted databases, root alone cannot decrypt on-disk files, though enabling the fast-path option lets root reuse a snapshot cached after a successful module read. See [Extraction Details](docs/extraction.md) for per-app notes and technical behavior.

## Requirements

- Android 8.0+ (API 26)
- Any supported source apps installed and signed in (and unlocked if required) when extracting on device
- For in-process extraction, an Xposed-compatible framework:
  - **LSPosed** (root)
  - **LSPatch** (no root) — patch each source app you want to import from

In your Xposed manager, enable **only** the supported source app packages—never system framework or unrelated apps. See [Extraction Details](docs/extraction.md) for the complete scope list and how each extraction path works.

## Documentation

- [Extraction Details](docs/extraction.md) — Complete Xposed scope list, root and Xposed transport mechanics, app ordering rules, per-app technical notes for all 14 apps, and the injected import overlay.
- [Architecture & Internals](docs/architecture.md) — Unified parser, transfer sheets and navigation, `.totpull` backup and local auto-backup internals, supported formats, Steam deeplink dialects, storage security, App Lock, and UI behaviors.

## Build

```sh
./gradlew :app:assembleDebug
```

Output: `app/build/outputs/apk/debug/app-debug.apk`.

Run unit tests:

```sh
./gradlew :app:testDebugUnitTest
```

The debug keystore in `keystore/` uses the standard public Android debug key (`android` / `android`) so fresh clones build without setup—never use it for release builds. Release signing reads `TOTPULL_KEYSTORE_PATH`, `TOTPULL_KEYSTORE_PASSWORD`, `TOTPULL_KEY_ALIAS`, and `TOTPULL_KEY_PASSWORD` when those environment variables are set.

## Legal

This tool extracts a secret from an app you installed, on a device you own, for an account you control. Use it on your own accounts only.

Riot's and Valve's terms of service may not permit modifying their clients. That risk is yours to evaluate.

# Project Development Guidelines & Tech Stack

This document records TOTPull's core tech stack, key libraries, and development/testing conventions.

## 1. Core Tech Stack & Libraries

- **Xposed Framework API & Status Detection (libxposed API 102)**:
  - Documentation: [https://libxposed.github.io/api/index.html](https://libxposed.github.io/api/index.html)
  - `io.github.libxposed:api:102.0.0`: Module entry, hooks, and in-process DEX hot reload (`MainHook`, `ModuleDexReloader`, `ReloadableHookEngine`).
  - `io.github.libxposed:service:102.0.0`: Reliable module activation detection, per-app scope query/request (`getScope()` / `requestScope()`), running-target inspection (`getRunningTargets()`), and cross-process remote preferences (`getRemotePreferences()`) via `XposedService` / `XposedServiceHelper` (`HookStatus`, `ProbeRound`). Never rely on self-hooking to detect module status.
- **Root Detection & Execution (libsu)**:
  - `com.github.topjohnwu.libsu:core:6.0.0` (`Capabilities`): Unified root detection and privileged shell execution across Magisk, KernelSU, and APatch. Never cache root authorization as permanent state; always evaluate against live shell state.
- **UI Design System (prism_ui)**:
  - Unified UI design language based on [prism_ui](https://github.com/chen08209/prism_ui) (`https://github.com/chen08209/prism_ui`).
  - Main app UI uses Jetpack Compose + Miuix following `prism_ui` visuals and motion (`FlTheme`, `FlPopoverMenu`, `CodesScreen`, `SettingsScreen`).
  - Injected target-app floating overlays mirror `prism_ui` visuals using pure Android Framework Views (no AndroidX or Compose host dependencies).
  - **Bottom-Anchored Search & Results (`ImportFromAppPage` standard)**: Every searchable bottom sheet (such as Import from app, File formats, Transfer entry picker, and Language picker) must place the search bar at the bottom (lifting with the IME) and anchor its scrollable result list to the bottom (`verticalArrangement = Arrangement.Bottom`) directly above the bottom action bar/search bar, keeping filtered results within thumb reach with no empty gap above the search bar.

## 2. Build, Injection, Testing & Documentation Conventions

- **Build & R8 Constraints**: `compileSdk 37`, `minSdk 26`, `targetSdk 33`, Java 17. Release builds enable R8 minification (`minifyEnabled true`), so `app/proguard-rules.pro` must keep Xposed entry classes and hot-reload shell classes.
- **Injection Environment Compatibility**: Under Android 11+ package visibility restrictions, target processes may fail to load TOTPull's APK resources. Always classify probe failures/waiting states using structured enums rather than string matching, and provide built-in English/Chinese fallbacks for all module-side messages. Host injected status overlays in an independent `WindowManager` layer rather than attaching to a single Activity's `DecorView`.
- **Real Testing Gate**: Every code change must be verified with real tests (unit tests + real-device verification) rather than static inspection or assumptions.
- **Immediate README Sync**: Immediately after real tests pass, update both `README.md` and `README_zh.md` so English and Chinese documentation stay aligned with actual behavior.

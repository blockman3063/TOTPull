# Xposed loads the entry class by name from META-INF/xposed/java_init.list;
# renaming it would silently disable the whole module.
-keep class io.blockman.totpull.MainHook { *; }
-keep class io.blockman.totpull.ReloadableHookEngine { *; }
-keep class io.blockman.totpull.shell.** { *; }
# Hot-reload rebinds HookCore and per-target extract handlers across DEX generations.
-keep class io.blockman.totpull.HookCore { *; }
-keep class io.blockman.totpull.extract.** { *; }
# JobScheduler binds this service by the manifest class name after R8.
-keep class io.blockman.totpull.backup.AutoBackupJobService { *; }
# AndroidSVG is used only for optional Aegis icon-pack rendering.
-keep class com.caverock.androidsvg.** { *; }
-dontwarn com.caverock.androidsvg.**

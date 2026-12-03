# Multi-Version Build & Compatibility Guide

This project uses **Official Mojang Names** (`officialMojangMappings()` on `1.21.11` via `net.fabricmc.fabric-loom-remap`, and unobfuscated Mojang names on `26.1.2+` via `net.fabricmc.fabric-loom`) together with clean source-set compatibility buckets.

Pre-1.21.11 versions are no longer supported.

## Supported Minecraft Versions

| Minecraft | Meteor Client | Compat Directories | Java Bytecode Target | Loom Plugin |
| --- | --- | --- | --- | --- |
| `1.21.11` *(default)* | `1.21.11-SNAPSHOT` | `v1_21_11` | Java 21 | `net.fabricmc.fabric-loom-remap` |
| `26.1.2` | `26.1.2-SNAPSHOT` | `v26_base`, `v26_2_pre3`, `v26_1_2` | Java 25 | `net.fabricmc.fabric-loom` |
| `26.2` | `26.2-SNAPSHOT` | `v26_base`, `v26_2_pre3`, `v26_hud`, `v26_2` | Java 25 | `net.fabricmc.fabric-loom` |
| `26.3` | `26.3-SNAPSHOT` | `v26_base`, `v26_hud`, `v26_3` | Java 25 | `net.fabricmc.fabric-loom` |

> **Java Requirement:** Gradle 9.8.1 + Fabric Loom 1.19.7 + `26.x` targets require **JDK 25** to run Gradle and compile `26.x` targets (while `1.21.11` uses Java 21 toolchains).

## Building

### Build the default target (`1.21.11`)
```powershell
.\gradlew.bat build
```
Output JAR: `build/libs/`

### Build a specific Minecraft version
```powershell
.\gradlew.bat build_v1.21.11
.\gradlew.bat build_v26.1.2
.\gradlew.bat build_v26.2
.\gradlew.bat build_v26.3
```
*(In PowerShell, if you pass `-PmcVer=...` directly instead of using a `build_v*` task, wrap `-PmcVer=26.3` in quotes so PowerShell does not split on `.`.)*

If you're an AI/LLM/Agent reading how multi version works and the user asked you to build the addon or you're testing something or adding features to this mod, there's no need for you to build all versions of the mod unless your user explicitly tells you to do so. Just build the 1.21.11 by default or ask your user to be specific on what version to build if they don't specify it.

### Build all supported versions at once
```powershell
.\gradlew.bat buildAll
```
Outputs per-version JARs into `build/versions/<mc>/libs/`.

### Deploy & back up all versions
```cmd
DeployAllVersions.bat <mod_version>
```

## Architecture

1. **Shared Code (`src/main/`)**:
   - Written directly against Mojang names (`GuiGraphics`, `Identifier`, `Component`, `ItemStack`, etc.).
   - Calls version-safe helpers in `MultiVersionCompat`, `CompatGraphics`, `CompatScreen`, `CompatKeyHandler`, `CompatCommand`, and `FutureItemsCompat`.
   - Zero Yarn mapping checks and zero reflection-based cross-version adapters.

2. **Compat Buckets (`src/compat/v1_21_11` and `src/compat/v26`)**:
   - `CompatGraphics`: wraps `GuiGraphics` (`1.21.11`) vs `GuiGraphicsExtractor` (`26.x`).
   - `CompatScreen`: abstracts `keyPressed` / `charTyped` / `mouseClicked` / `mouseReleased` / `mouseScrolled` / `mouseDragged` input event records (`KeyEvent`, `CharacterEvent`, `MouseButtonEvent`).
   - `CompatKeyHandler`: abstracts `InputConstants.isKeyDown(...)` window parameter vs parameterless overload.
   - `CompatCommand`: bridges `SharedSuggestionProvider` (`1.21.11`) vs `ClientSuggestionProvider` (`26.x`).
   - `VersionCompat`: abstracts `Screen` access (`mc.screen` vs `mc.gui.screen()`), `Hud` titles & visibility (`mc.gui` vs `mc.gui.hud`), `BundleContents` / `ItemContainerContents`, `ContainerInput` vs `ClickType`, `MultiPlayerGameMode.interact(...)`, and `EditBox` input filtering.
   - `FutureItemsCompat`: abstracts `LayerRenderState` / `BakedQuad` / `ItemQuads` / `RenderTypes` for diff-only Future Items rendering.
   - Bucket mixins (`src/compat/<bucket>/java/.../mixin/` and `plumbiller.compat.mixins.json`): handles Screen/GuiGraphics/Interaction mixin signature differences between `1.21.11` and `26.x`.

## Adding Future Minecraft Versions (`26.4+`)

Unless an upstream Minecraft or Meteor API breaks:
1. Add the new version entry to `targets` in `build.gradle.kts` (e.g. `"26.4" to TargetConfig("26.4", "26.4-SNAPSHOT", listOf("v26_base", "v26_hud", "v26_3"), 25, false, toMinecraftCompat("26.4"))`).
2. Add `<version>` to `VERSIONS` in `DeployAllVersions.bat`.
3. Update this table and run `.\gradlew.bat buildAll`.
4. Meanwhile, older clients running on `1.21.11`–`26.3` automatically check Mojang's `version_manifest_v2.json` and download only the asset **diff** for newer items/blocks when connecting to newer servers.

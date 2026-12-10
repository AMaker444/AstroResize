<div align="center">

# AstroResize

**Control Centre, Liquid Glass 2.0, System Launcher & Lock Screen Customization Module for OxygenOS 15 / ColorOS**

[![Release](https://img.shields.io/github/v/release/AMaker444/AstroResize?include_prereleases&style=flat-square&color=2B76F6)](https://github.com/AMaker444/AstroResize/releases)
[![Android](https://img.shields.io/badge/Android-13%2B%20(API%2033%2B)-3DDC84?style=flat-square&logo=android&logoColor=white)](#requirements)
[![LSPosed](https://img.shields.io/badge/LSPosed-libxposed%20API%20102-7B4BD9?style=flat-square)](#requirements)
[![License](https://img.shields.io/github/license/AMaker444/AstroResize?style=flat-square&color=29A86B)](LICENSE)
[![Telegram](https://img.shields.io/badge/Telegram-ASTRO__CreationOfMods-26A5E4?style=flat-square&logo=telegram&logoColor=white)](https://t.me/ASTRO_CreationOfMods)

</div>

---

## Overview

**AstroResize** is an LSPosed module built for **OxygenOS 15 / ColorOS** that brings a fully unified, freely resizable Control Centre grid, a GPU-accelerated **AGSL SDF Liquid Glass 2.0** rendering engine across System UI and System Launcher, and custom Lock Screen widgets.

> **Pre-Release Notice:** v11 is currently in active pre-release testing. Some visual or layout bugs may occur depending on your exact firmware build. Please report issues with a diagnostics archive from **Settings → Diagnostics → Share bug report**.

---

## Features

### Control Centre & Unified Tile Grid
- **Free Move, Resize & Grouping:** Drag, rearrange, create folders, and freely resize quick settings tiles (`1×1`, `2×1`, `1×2`, `2×2`), brightness/volume sliders, and the media player card.
- **Custom Tile Appearance:** Per-span corner rounding, `1×1` icon scaling, wide tiles inside folders, and adjustable opening cascade speed.
- **Control Centre Extras:** Live slider percentage readout (`0%–100%`), header clock seconds, hide `1×1` tile labels, and toggles to hide Edit, Settings, or More buttons.

### Liquid Glass 2.0 (GPU AGSL SDF Engine)
- **Analytical SDF RuntimeShader (API 33+):** Curved convex lens bevel refraction, physical RGB chromatic dispersion along surface normals, and dual-lobe gravity/tilt-reactive Fresnel specular rims.
- **5 Curated Glass Styles:** *Soft Light*, *Refraction*, *Liquid Glass*, *Clear*, and *Frosted*, plus fine-grained Blur, Refraction, Highlight, and Tint sliders.
- **Light Mode Readability:** Dedicated **Black icons & tile font** mode, circular `1×1` quick tiles, auto-darken on bright backgrounds with adjustable strength, active tint opacity, and top/bottom circular button glass.
- **System Notification, Volume Panel & Fluid Cloud:** Liquid Glass for Notification Cards, Heads-Up banners, Side Volume Panel, and Fluid Cloud capsules — with **Notification Grey Mask Removal** and **iOS Notification Style**.
- **Synced Background Blur & Opacity:** Unified wallpaper blur radius and scrim opacity synced identically across both the Control Centre and Notification Panel.

### System Launcher (`com.android.launcher`)
- **Liquid Glass Surfaces:** AGSL Liquid Glass + hardware blur for Dock, Closed & Open Folders (`1×1`, `2×1`, `2×2`, expanded), App Popups, Glass Icons, and Desktop Cards.
- **Dock & Desktop Tweaks:** iOS vs Custom dock shape (margin & corner radius), unlock `2×2`–`20×20` desktop grids, animation level override, hide icon/widget labels, hide update dots & badges.
- **Folders & Recents:** Free folder resize, auto-close folder after app launch, unlimited folder name length, force RAM info in Recents, hide Clear All button, and disable previous-task auto-focus.

### Lock Screen Widgets
- Add customizable **Photo**, **Photo Collage**, **Custom Text**, **Calendar**, and **App Shortcut** widgets directly into the ColorOS Lock Screen editor (`com.oplus.wallpapers`).

---

## Requirements

- Rooted device running **OxygenOS 15 / ColorOS** (Android 13+ / API 33+, AGSL Liquid Glass requires API 33+).
- **LSPosed** (or compatible fork) supporting **libxposed API 102**.
- Root access (`su`) for one-tap System UI / Launcher restart and diagnostics export.

---

## Installation

1. Download the latest APK from [**Releases**](https://github.com/AMaker444/AstroResize/releases).
2. Install the APK and open **LSPosed Manager**.
3. Enable **AstroResize** and check the required scope packages:
   - `com.android.systemui` *(Control Centre, Notifications, Volume Panel, Fluid Cloud, Lock Screen)*
   - `com.android.launcher` *(System Launcher Dock, Folders, Icons, Cards & Recents)*
   - `com.oplus.wallpapers` *(Lock Screen Widgets editor)*
4. Open **AstroResize**, complete the quick setup, and tap the **Restart** button (or reboot your device).

---

## Building from Source

Requirements: **JDK 17** and **Android SDK Platform 37**.

```bash
git clone https://github.com/AMaker444/AstroResize.git
cd AstroResize
./gradlew :app:assembleDebug
```

On Windows, run `gradlew.bat :app:assembleDebug`. The generated APK will be in `app/build/outputs/apk/debug/`.

---

## Reporting Bugs

1. Open **AstroResize → Settings → Diagnostics → Share bug report** (keep *Include logs and crashes* enabled).
2. Open a new [**Bug Report**](https://github.com/AMaker444/AstroResize/issues/new/choose) and attach the generated archive along with your device model, firmware build, and reproduction steps.

---

## Community & Credits

- **Developer:** [Ashjad (AMaker444)](https://github.com/AMaker444)
- **Telegram Channel:** [@ASTRO_CreationOfMods](https://t.me/ASTRO_CreationOfMods)
- **License:** Distributed under the [MIT License](LICENSE).

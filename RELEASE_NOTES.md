## AstroResize V16.8 (`v1.0.100-oos15-v16.8`)

### Wallpaper-Reactive Lock Screen Glow, Side Shortcut Buttons Contour Glow, Always-On Media Card Rim, Dead-Center App Icon & Refined Previews
- **Lock Screen Side Shortcut Buttons Contour Glow (`LockScreenNotificationStyleHooker.java`):**
  - Expanded shortcut button discovery to scan the full Keyguard `RootView` (`start_button` / `end_button` / bottom-corner `OplusLaunchableImageView`s) and attached `LockShortcutCircleGlassDrawable` directly on **`setForeground`** (so OOS 15 never overwrites the luminous circular contour glow & edge lighting).
- **Wallpaper-Reactive Lock Screen Capsule & Notification Cards (`SystemUiGlassHooker.java`, `LockScreenNotificationStyleHooker.java`, `WallpaperBackdropCache.java`):**
  - Fixed Light Mode Lock Screen cards using a dark charcoal tint — replaced with airy luminous frosted glass + vivid `highlightPercent(82+)` wallpaper-reactive ColorOS 17 contour glow.
  - Added `FLAG_SYSTEM` fallback ID tracking in `WallpaperBackdropCache.getBlurredLockWallpaper()` so changing wallpapers immediately refreshes Lock Screen card & Capsule Material Blur.
- **Control Centre Media Card Music Play Glow Fixed (`CouiMediaMultiLight.java`):**
  - Switched `CouiMediaMultiLight` from `BlendMode.SCREEN` (which washed out to invisible white in Light Mode once `rowAlpha == 1.0f` dropped the saveLayer) to premultiplied **`BlendMode.SRC_OVER`** — the subtle album-art contour glow now stays crisp and visible when Control Centre is 100% open in both Light and Dark Mode.
- **Dead-Center App Icon & Custom Author Avatar (`ic_astroresize_foreground.png`, `ic_author_avatar.webp`, `CustomizerActivity.kt`):**
  - Re-centered the scalloped `"A"` emblem ignoring faint bottom-right drop-shadow pixels so its exact visual center & center of mass sit at `(255.5, 255.5)` in the 512×512 adaptive foreground.
  - Added the custom circular author portrait next to `Ashjad (AMaker444)` in the About tab.
- **Refined Lock Screen & Launcher Previews (`LiquidGlassUi.kt`, `LauncherUi.kt`):**
  - Updated the Lock Screen preview to showcase the real ColorOS 17 tall side clock (with OnePlus Red `1`), top-right date, frosted contour-glow side buttons & Media Capsule.
  - Updated the Launcher preview to match the real ColorOS 17 Home Screen layout (1×3 frosted `Google` folder pill, vibrant app icons, 2×2 frosted folder, and frosted Material Blur Dock).

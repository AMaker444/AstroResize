## AstroResize V14.2 (`v1.0.100-oos15-v14.2`)

### Package Rename (`astro.resize`), Launcher COUI Restore, Active Tile Opacity & Cleanup
- **Package Name Changed to `astro.resize`:**
  - Migrated `namespace`, `applicationId`, `AndroidManifest.xml`, `FileProvider`, `immo/yamada` -> `astro/resize`, widget deep links/intents, and diagnostics filters cleanly to `astro.resize`.
- **System Launcher COUI Glass Restored (`LauncherModule.java`):**
  - Restored `STYLE_COUI_GLASS` in System Launcher to its exact original COUI 17 pipeline (`hardwareBlur` + `COUI17_SHADOW_EDGE_AGSL`), while keeping Liquid Glass and all other styles + Glass App Icons untouched on the CherryPick wallpaper-refraction engine.
- **Active Tile Opacity Slider Restored (`LiquidGlassUi.kt`):**
  - Restored the **Active tile opacity** (`0–100%`) slider with inline reset directly inside **Glass → Glass appearance** right under **Skip glass on white selected items**.
- **Unused Legacy `immo.yamada` Resources Cleaned:**
  - Removed unused `yamada_hero.png` (~700 KB), `ic_yamada_launcher.xml`, `ic_dropdown_chevron.xml`, `c17_complete_page_background.webp`, unused preview icons, and dead `YamadaHero()` code.

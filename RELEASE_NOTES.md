## AstroResize V15.5 (`v1.0.100-oos15-v15.5`)

### Glitch-Free ColorOS 17 Lock Clock, Depth-Safe Handle, Balanced Side Vertical & Smart Lock Screen Notification Auto-Adjust
- **Balanced Side Stacked Vertical Clock (`NativeLockClockResizeHooker.java`):**
  - Tuned `STACKED_MAX_HGHT` from `860` → **`520`** (`0.84x → 0.94x` width) so the side stacked `01 / 38` clock stretches dramatically to ~64% of the screen and stops cleanly above `"Pinch to crop"` and bottom lock screen shortcuts (never overflowing to the bottom edge).
- **Depth-Safe Handle & Outline (`BaseLivecycleViewHolder.b`):**
  - Mounted `EditorHandleOverlay` above the Depth foreground cutout at `translationZ = 96dp` so tall clock digits sit naturally behind Depth subjects while the white outline and 90° curved drag handle stay 100% visible and grabbable.
- **Zero Stuck Box & Zero Compounding Shrink Glitches:**
  - Made `SavedTextViewState` immutable per `TextView` (never nulled across `active` flips), eliminating the compounding `0.86x` shrinking glitch on repeated drags.
  - Upgraded `visibleBox` to measure real live glyph ink bounds (`Paint.getTextBounds` + `getBaseline()`) and added `forceLayout()` on reset so the outline box shrinks cleanly on Frame 1 and never detaches from the clock.
- **Authentic ColorOS 17 Lock Screen Notification Auto-Adjust (`KeyguardBig <-> KeyguardSmall`):**
  - Grounded in ColorOS 16/17 `PersonalityClocks` (`TextFontHeightUtil.c`): when Lock Screen notifications arrive, ALL 3 clock styles smoothly spring-compact to ColorOS 17's stylish compact tall caps (`Center: 0.34`, `Left: 0.24`, `Stacked: 0.44` — staying in `OPPOBigClock06.ttf`, never reverting to tiny stock font!) and report live ink height directly to `KeyguardStyleClockControllerImpl.clockHeight` so notifications sit snugly below with zero empty gap or overlap.

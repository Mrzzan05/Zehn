---
name: compose-persian-ui
description: Design and refactor native Android Jetpack Compose screens for Zehn with Material 3 tonal hierarchy, Persian RTL typography (Vazirmatn), tactile micro-interactions, and high-craft visual polish. Use whenever creating or redesigning any Android UI screen or component.
---

# Android Compose High-Craft Persian UI Skill (Zehn)

## Core Philosophy
Never ship default "engineering prototype" UI. Every screen must feel intentional, calm, tactile, and native to modern Android (Material 3 Expressive / dark-first OLED craft) while honoring Zehn's Reality Model:
- Truth comes strictly from the frozen Reality Engine (never fabricate probabilistic confidence bars or fake conflict engines on Entity Profiles).
- Keep the interface quiet and focused around rapid capture (voice first, text beside it) and effortless provenance exploration.

## 1. Strict Design Token Rules
- **No magic numbers or inline hex colors** in screen or component composables. All colors, typography, shapes, and spacing MUST come from `ui/theme/` (`Color.kt`, `Type.kt`, `Shape.kt`, `Spacing.kt`, `Theme.kt`).
- **Tonal Surface Hierarchy (No wall-of-cards with harsh 1dp borders):** Use Material 3 surface container roles (`surfaceContainerLowest`, `surfaceContainerLow`, `surfaceContainer`, `surfaceContainerHigh`, `surfaceContainerHighest`) to create depth instead of heavy drop shadows or repeating 1dp outlines on every item.
- **8dp Spatial Grid:** Use `ZehnSpacing` tokens (`xs = 4.dp`, `sm = 8.dp`, `md = 12.dp`, `lg = 16.dp`, `screenHorizontal = 20.dp`, `xl = 24.dp`, `xxl = 32.dp`). Give primary content generous breathing room (`20.dp`–`24.dp` horizontal screen padding).

## 2. Persian & Bilingual RTL Excellence
- **Font:** Use the bundled offline `Vazirmatn` font family (`res/font/vazirmatn_*.ttf`: Regular, Medium, SemiBold, Bold) across all `TextStyle` tokens. Never fall back to system default font.
- **Line Height:** Persian script requires generous vertical breathing room for dots and diacritics. Set `lineHeight` to `1.5x–1.65x` of `fontSize` for body text and `1.3x` for headlines, with `TextDirection.Content` so mixed Persian (RTL) and English (LTR) observations render naturally.
- **True RTL-Safe Layout:** Always use `padding(start = ..., end = ...)` instead of `left`/`right`. Wrap Persian `@Preview` composables in `CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl)`.
- **Numerals:** Format user-facing counts and localized timestamps in Persian digits (`۰-۹`) via `toPersianDigits()`, while keeping technical IDs (`#14`), model tags (`gemma3:4b`), URLs, and code/JSON payloads in Latin digits for readability.

## 3. Anti-Generic Visual Checklist
- **Max 1 primary accent action per screen** (e.g., the main voice-capture trigger on Home). Secondary actions use tonal container or ghost styling.
- **Avoid wall-of-cards:** Group related feed items or metadata cleanly inside a single tonal container using hairline dividers (`outlineVariant` at low alpha), chips, and typographic contrast (weight + opacity) rather than wrapping every row in its own bordered card.
- **Interactive Voice & Graph Surfaces:**
  - Voice recorder must provide immediate visual feedback: smooth animated amplitude bars or organic pulsing halo (driven by real RMS audio amplitude in Phase B) + subtle haptic feedback (`LocalHapticFeedback`) on press/start/stop.
  - Graph visualizations must use muted edge opacity, clear node focus states (dimming non-adjacent nodes on selection), and smooth pan/zoom physics.

## 4. Motion & Micro-interactions
- Prefer physics-based springs (`spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow)`) over linear tweens for state transitions.
- Use `animateContentSize()` for expanding cards, attribute histories, or transcripts, and `AnimatedContent` for mode or sub-tab switches.

## 5. Verification Before Finishing Any Screen
1. Provide `@Preview` composables for **both Dark and Light modes** with `locale = "fa"` and realistic Persian Zehn observations (never "Lorem ipsum" or "Test 1").
2. Confirm **zero** hardcoded `Color(0x...)` values inside screen files (`ui/screens/*.kt`).
3. Confirm all primary interactive touch targets are at least `48.dp × 48.dp`.
4. Run `.\gradlew.bat testDebugUnitTest assembleDebug` and verify zero Kotlin warnings and all tests green.

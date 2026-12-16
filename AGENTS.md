# AGENTS.md — Mandatory Instructions for All AI Coding Agents

> **CRITICAL DIRECTIVE — READ `app build.md` AND `backend build.md` FIRST BEFORE MAKING ANY CHANGE.**
>
> Any AI agent working in this repository **MUST**:
> - Read `/app build.md` in full before creating, modifying, or deleting any Android file (`app/`, `core/`, `feature/`).
> - Read `/backend build.md` in full before creating, modifying, or deleting any Backend file (`backend/`) or API integration.

## Non-Negotiable Hard Rules (Summary)

1. **PURE KOTLIN + XML VIEWS ONLY — ZERO JETPACK COMPOSE**
   - This app is built 100% with **Kotlin + Android XML Views + ViewBinding**.
   - **NEVER** add Jetpack Compose (`androidx.compose.*`, `compose = true`, `kotlin.plugin.compose`, `@Composable`, `ComposeView`).
   - **NEVER** add heavy third-party UI/animation libraries (e.g., Lottie, external SwipeRefresh bloat). Build zero-dependency pure Kotlin + XML components inside `:core:designsystem/.../UIengine/`.

2. **2GB RAM / ANDROID 10–11 60FPS PERFORMANCE GUARANTEE**
   - Gate all `BlurMaskFilter`, AGSL shaders, and `LAYER_TYPE_HARDWARE` through `AdaptiveUiEngine` and `LowRamRenderGuard`.
   - Animate GPU-composited properties only (`translationX/Y`, `scaleX/Y`, `alpha`, `rotation`).
   - Guard animators with `UiLifecycleGuard` and null out all ViewBindings (including lazy `ViewStub` bindings) in `onDestroyView()`.
   - Use `LazySectionInflator` + `<ViewStub>` for heavy below-the-fold dashboard sections.

3. **3-THEME CONTRAST & VISUAL CONSISTENCY**
   - Every screen must work cleanly in **Liquid Glass**, **Obsidian Dark Neumorphism**, and **Ceramic Light Neumorphism**.
   - **NEVER** hardcode raw hex colors like `#FFFFFF` or `#D6E0F5` on theme-switching text or cards. Always use semantic tokens from `:core:designsystem/src/main/res/values/colors.xml` and `values-night/colors.xml`, plus shared card/text styles in `styles_cards.xml`.

4. **MODULARITY & ZERO FEATURE DELETION**
   - **NEVER** delete existing working features or code when fixing bugs.
   - Put reusable UI fixes, components, and motion utilities into separate modular files under `/core/designsystem/src/main/kotlin/com/edusync/core/designsystem/UIengine/`.
   - Always use `UiMotionKit.applyFluidTransition(tx)` for Fragment navigation, `PullToRefreshLayout` & `SmartEmptyStateView` for list screens, `SectionStyleUnifier` for `clipToPadding="false"`, and `UiSafeInsetsHelper` for IME/edge-to-edge safety.

5. **ALWAYS VERIFY THE BUILD**
   - Every change must compile cleanly (`./gradlew :app:assembleDebug` / `compile_applet`) with zero errors before finishing.

> For the complete architecture, 12-module map, `UIengine` API catalog, and pre-flight checklist, **read `/app build.md` completely before coding**.

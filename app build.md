# EduSync Android — Mandatory AI Agent Engineering Constitution (`app build.md`)

> **STOP AND READ THIS ENTIRE DOCUMENT BEFORE WRITING, EDITING, OR DELETING ANY CODE IN THIS REPOSITORY.**
>
> Every AI coding agent, automated assistant, or human contributor working on this codebase **MUST** strictly obey every rule below. Violating the UI framework rule (adding Jetpack Compose) or breaking 2GB RAM performance constraints will cause immediate build/review rejection.

---

## 1. THE #1 NON-NEGOTIABLE RULE: PURE KOTLIN + XML VIEWS ONLY (ZERO JETPACK COMPOSE)

EduSync is engineered from the ground up as a **100% Pure Kotlin + Android XML Views + ViewBinding** native application so that it runs smoothly at **60fps even on 2GB RAM / Android 10–11 entry-level phones** while staying ultra-compact (**~2.7 MB Release APK** / **~8.5 MB Debug APK**).

### STRICTLY FORBIDDEN — NEVER ADD OR USE:
- **NEVER** add Jetpack Compose (`androidx.compose.*`, `compose-bom`, `activity-compose`, `material3`, `ui-tooling`, etc.).
- **NEVER** enable `buildFeatures { compose = true }` in any `build.gradle` file.
- **NEVER** add the `org.jetbrains.kotlin.plugin.compose` Gradle plugin.
- **NEVER** create `@Composable` functions, `ComposeView`, or hybrid Compose-inside-XML screens.
- **NEVER** introduce heavy third-party UI/animation/image libraries (such as Lottie, Compose animation toolkits, SwipeRefreshLayout external dependency bloat, or heavy SDKs) when a zero-dependency pure Kotlin + Android View solution can be built inside `:core:designsystem`.
- **NEVER** delete existing working features, screens, XML layouts, or repository code when fixing bugs or refactoring. Extend cleanly using modular helper files.

### ALWAYS REQUIRED:
- **ALWAYS** build every screen, dialog, bottom sheet, list item, and custom widget using **Android XML Layouts (`res/layout/*.xml`) + ViewBinding + Kotlin `Fragment` / `View` / `ViewGroup` / `RecyclerView`**.
- **ALWAYS** keep APK size lean (prefer WebP drawables, XML vector drawables, pure Kotlin `Canvas` / `ViewPropertyAnimator` / `SpringAnimation`, R8 Full Mode, `shrinkResources`, and `crunchPngs` in release).

---

## 2. How EduSync Is Built (Technology Stack & Architecture)

| Layer | Technology / Choice | Notes |
|---|---|---|
| **Language** | Kotlin `2.1.20` (JVM 17) | Pure Kotlin across all 12 modules |
| **Build System** | Gradle + Android Gradle Plugin `9.1.1` | Multi-module clean architecture |
| **Android SDK** | `compileSdk = 36`, `targetSdk = 36`, `minSdk = 24` | Broad support from Android 7.0 through Android 16 |
| **UI Framework** | **Android XML Views + ViewBinding** | Zero Jetpack Compose anywhere |
| **Navigation** | Single-Activity (`MainActivity`) + Fragment transactions | Fluid XML transitions via `UiMotionKit.applyFluidTransition(tx)` |
| **Async & State** | Kotlin Coroutines (`1.9.0`) + `StateFlow` + `ViewModel` (`2.8.7`) | Lifecycle-safe collection |
| **Material & Motion** | Material Components (`1.12.0`), `RecyclerView`, `DynamicAnimation` (`SpringAnimation`), `ViewPropertyAnimator`, XML ObjectAnimators | GPU-composited properties only (`translationX/Y`, `alpha`, `scaleX/Y`, `rotationY`) |
| **Rendering Engines** | 3-Mode Adaptive Material System + 4-Tier `UIengine` | Liquid Glass (AGSL/RenderNode API 33+), Obsidian Dark Neumorphism 2.0, Ceramic Light Neumorphism 2.0 |
| **AI Gateway** | Custom 5-Tier Resilient HTTP Gateway (`:core:ai`) | Multi-tier fallback + anonymous AI Horde image generation |
| **Release Optimization** | R8 Full Mode (`android.enableR8.fullMode=true`), `minifyEnabled = true`, `shrinkResources = true`, `crunchPngs = true`, `resourceConfigurations += ["en"]` | Ultra-compact **2.7 MB** Release APK |

---

## 3. Multi-Module Project Structure (12 Gradle Modules)

```text
EduSync/
├── app/                     # MainActivity, Auth/Login, Role Routing, Floating Liquid Nav Dock
├── core/
│   ├── model/               # Pure Kotlin Domain Models & Enums
│   ├── data/                # Session, Student, Faculty, HOD & Stage 1–4 Repositories
│   ├── ai/                  # 5-Tier Resilient AI Gateway, HTTP Client & Image Generation
│   └── designsystem/        # Themes, Colors, Styles, GlassView, Neumorphism & UIengine/
└── feature/
    ├── student/             # Home (ViewStub lazy load), Stages Timeline, Classrooms, Mail, Notifications, Profile, Settings
    ├── stage1/              # Communication & Soft Skills (Reading, Listening, Writing, Speaking, AI Convo)
    ├── stage2/              # Coding & DSA Arena (Coding Arena, Code Quest, Bug Hunter, Code Battle, Boss Battle, Playground, Code Coach)
    ├── stage3/              # Real-World Projects & Teams (IDE, Repos, Teams, Squad Chats, Briefs, AI Code Review)
    ├── stage4/              # Career & Placement (Job Portal, Mock Interview, Portfolio, Resume Builder/Scorer, Matcher, Alumni)
    ├── faculty/             # Faculty Portal (Dashboard, Classrooms, Grading, Attendance, Academics, Schedule, AI Co-Pilot)
    └── hod/                 # HOD Portal (Department Overview, Faculty Directory, Approvals, Curriculum, Analytics)
```

### Module Dependency Rule
- `:feature:*` modules depend on `:core:designsystem`, `:core:model`, `:core:data`, and optionally `:core:ai`.
- `:core:designsystem` must remain ultra-lightweight (`core-ktx`, `appcompat`, `material`, `constraintlayout`, `recyclerview`, `dynamicanimation` ONLY). Never pollute `:core:designsystem` with heavy third-party dependencies.

---

## 4. The 3 Material Rendering Engines (`:core:designsystem`)

EduSync supports **3 distinct visual modes** coordinated by `ThemeManager.kt`:
1. **Liquid Glass (Dark / iOS-inspired)**: Live `RenderNode` backdrop sampling + AGSL `RuntimeShader` refraction on API 33+ high-tier devices, automatically downgrading gracefully on older/low-RAM devices.
2. **Obsidian Dark Neumorphism 2.0**: Raised & inset soft-shadow drawables (`DarkNeumorphicDrawable`) on obsidian dark surfaces.
3. **Ceramic Light Neumorphism 2.0**: High-contrast `#E0E5EC` soft-shadow Neumorphism (`LightNeumorphicDrawable`) with crisp dark typography.

**CRITICAL CONTRAST RULE:**
- **NEVER** hardcode `#FFFFFF`, `#D6E0F5`, `#D4DCE8`, `#0B1220`, or raw hex colors on theme-switching cards, titles, subtitles, or buttons!
- **ALWAYS** use semantic color resources defined in:
  - `/core/designsystem/src/main/res/values/colors.xml`
  - `/core/designsystem/src/main/res/values-night/colors.xml`
  Examples:
  - `@color/mobile_color_on_surface`
  - `@color/mobile_color_on_surface_variant`
  - `@color/mobile_color_on_inverse_surface`
  - `@color/mobile_color_surface`
  - `@color/color_promo_badge_bg`, `@color/color_promo_cta_bg`, `@color/color_promo_cta_text`
  - `@color/color_danger_action`
  - `@color/ide_text_primary`, `@color/ide_text_output`
- Every screen MUST remain 100% readable in **all 3 themes** (Liquid Glass, Obsidian Dark, and Ceramic Light).

---

## 5. The `UIengine` System (Mandatory 4-Tier 2GB RAM / 60fps Architecture)

All performance profiling, rendering guards, motion utilities, and reusable pure-XML UI components live in:
`/core/designsystem/src/main/kotlin/com/edusync/core/designsystem/UIengine/`

Agents **MUST** reuse these existing classes instead of inventing ad-hoc animations, blur effects, or workarounds:

### A. Hardware Profiling & Low-RAM Guards
- **`PerformanceTier.kt` / `RenderCapabilities.kt` / `DeviceHardwareProfiler.kt`**: Detects device RAM, CPU cores, Android API level, and `ActivityManager.isLowRamDevice`, classifying into **4 performance tiers**: `ULTRA`, `BALANCED`, `LITE`, and **`ULTRA_LITE`** (`totalRamMb <= 2300 || isLowRamDevice || memoryClassMb <= 128`).
- **`FrameJankWatchdog.kt`**: Monitors Choreographer frame timings and automatically steps down visual effects if jank is detected.
- **`AdaptiveUiEngine.kt`**: Central orchestrator providing tier checks, capabilities, and status summaries.
- **`AdaptiveShadowPainter.kt`**: Renders hardware-tier-appropriate soft shadows without overdraw.
- **`LowRamRenderGuard.kt`**: Gates expensive effects (`BlurMaskFilter` in `GlassView.rim()`, `LAYER_TYPE_HARDWARE` offscreen VRAM textures) so 2GB RAM / `ULTRA_LITE` devices NEVER allocate costly offscreen surfaces or drop frames across 15–20 cards.
- **`LowRamBitmapDecoder.kt`**: Automatically decodes opaque promo banners & illustrations using `Bitmap.Config.RGB_565` + downsampled `inSampleSize` on 2GB RAM / `ULTRA_LITE` devices for 50% lower bitmap RAM footprint.

### B. Lifecycle, Insets & Scroll Consistency
- **`UiLifecycleGuard.kt`**: Automatically attaches `OnAttachStateChangeListener` cleanup to `ValueAnimator` / `ObjectAnimator` instances so tab switches never leak or tick animators in the background.
- **`UiSafeInsetsHelper.kt`**: Handles `WindowInsetsCompat.Type.systemBars()` AND `WindowInsetsCompat.Type.ime()` cleanly with `enableEdgeToEdge()`, auto-hiding the floating bottom dock when the soft keyboard opens so inputs are never overlapped.
- **`SectionStyleUnifier.kt`**: Automatically enforces `clipToPadding = false` and hides scrollbars across all `ScrollView`, `NestedScrollView`, `HorizontalScrollView`, and `RecyclerView` trees (wired globally in `MainActivity.onFragmentViewCreated`) so lists scroll smoothly behind the floating dock without hard cutoffs.

### C. Pure Kotlin + XML Motion & UI Components (Zero External Dependencies)
- **`UiMotionKit.kt`**:
  - `applyFluidTransition(tx)` — **MANDATORY** on every `FragmentTransaction` (uses `edusync_page_enter/exit/pop_enter/pop_exit.xml` GPU animators). Never use raw `.replace()` without fluid transitions.
  - `animateStaggeredEntrance(container)` — GPU-only (`translationY` + `alpha`) entrance with de-duplication guard (single crisp 120ms, 0ms stagger on `ULTRA_LITE`).
  - `animateNumberCountUp(...)` — Lifecycle-safe numeric counter guarded by `UiLifecycleGuard`.
  - `flipCard3D(...)` & `attachSwipeCardGesture(...)` — RenderThread 3D `rotationY` card flip & swipe gesture.
- **`PageMotionBlueprint.kt`**: Reusable GPU-native animations (`animateLoginFloatAndSlide`, `attachPromoScaleFocus`, `animateProgressFill`, `animateWrongShake`, `animateRightPop`, `animateChatBubblePopIn`, `animateCheckboxBounce`, `animateStatusPillColor`, `startMicPulseRing`, `attachUnreadDotPulse`, `animateSkillChipsCascade`, `animateThemeCrossfade`, `attachTactileScalePress`).
- **`MailSwipeTouchHelper.kt`**: Pure AndroidX `ItemTouchHelper` swipe-to-star / swipe-to-archive GPU feedback for Mail rows.
- **`PullToRefreshLayout.kt`**: Zero-dependency pure Kotlin + XML ViewGroup providing rubber-band pull-to-refresh (`translationY`), haptics, and adaptive spinner pill.
- **`SmartEmptyStateView.kt`**: Reusable pure XML glass/neumorphic empty state card (eyebrow, title, subtitle, optional primary CTA pill, GPU fade-in).
- **`LazySectionInflator.kt`**: Post-frame-1 `<ViewStub>` lazy inflator that automatically applies `ThemeManager`, `GlassRimHelper`, and `LowRamRenderGuard` upon inflation.
- **`ShimmerSkeletonView.kt`**: Lightweight pure-Canvas loading shimmer skeleton (50ms / 20fps cadence on `ULTRA_LITE` + detach cleanup).
- **`ConfettiBurstView.kt`**: Lightweight GPU-friendly celebration burst particle view (capped at 10 tiny shapes on `ULTRA_LITE` + `onDetachedFromWindow()` stop).

---

## 6. Shared XML Card & Typography Styles (`styles_cards.xml`)

To preserve Apple-level visual consistency (20dp corner radius, 16dp vertical rhythm, unified typography scale), reuse the styles in `/core/designsystem/src/main/res/values/styles_cards.xml`:
- `EduSync.SectionCard`
- `EduSync.SectionEyebrow`
- `EduSync.SectionTitle`
- `EduSync.SectionSubtitle`
- `EduSync.ActionPillPrimary`
- `EduSync.ActionPillGlass`

---

## 7. Strict Coding & File Organization Rules for AI Agents

1. **Zero Feature Deletion**: When fixing a bug or adding a UI improvement, **NEVER** delete existing user-facing screens, buttons, data bindings, or features.
2. **Modular Separate Files**: Place new reusable UI utilities, guards, or custom views in **dedicated separate Kotlin files** inside `:core:designsystem/.../UIengine/` (or feature-specific subpackages) rather than dumping monolithic code into `MainActivity` or a single Fragment.
3. **Always Null Out ViewBindings in `onDestroyView()`**: Every Fragment holding a `_binding` (and any lazy-inflated `ViewStub` binding like `communityBinding`) MUST clear it to `null` in `onDestroyView()` to prevent memory leaks on 2GB RAM devices.
4. **No Unconditional `BlurMaskFilter` or `LAYER_TYPE_HARDWARE`**: Every blur, shader, or hardware layer MUST check `LowRamRenderGuard` / `AdaptiveUiEngine`.
5. **GPU-Only Animations**: Only animate `translationX`, `translationY`, `scaleX`, `scaleY`, `rotation`, `rotationY`, and `alpha`. Never animate `layoutParams.height`, `padding`, or `margin` per-frame on scroll/entrance.
6. **Fluid Navigation Everywhere**: Every `FragmentTransaction` replacing/pushing a screen MUST call `UiMotionKit.applyFluidTransition(tx)`.
7. **Always Verify Build**: After any code or XML change, run a full Gradle build (`./gradlew :app:assembleDebug` or the platform's compile tool) and ensure **0 errors** before completing the task.

---

## 8. Mandatory Pre-Flight & Post-Edit Checklist for Every Agent

Before finishing ANY task in this repository, verify every single box:
- [ ] **Zero Jetpack Compose**: No Compose dependencies, plugins, `@Composable` annotations, or `ComposeView` introduced anywhere.
- [ ] **Pure Kotlin + XML Views**: All UI created/updated via XML layouts + ViewBinding + pure Kotlin Views.
- [ ] **2GB RAM Safe**: No unguarded `BlurMaskFilter`, no unguarded `LAYER_TYPE_HARDWARE`, `RGB_565` low-RAM bitmap decode for banners, no per-frame layout animations, heavy below-the-fold sections lazy-loaded via `ViewStub` + `LazySectionInflator`, all bindings nulled in `onDestroyView()`.
- [ ] **3-Theme Safe**: Zero hardcoded `#FFFFFF` / dark-only hex colors on theme-switching text/cards; tested against Liquid Glass, Obsidian Dark, and Ceramic Light semantic tokens.
- [ ] **Insets & Scroll Polish**: Scrollable containers respect `clipToPadding="false"` (via `SectionStyleUnifier`) and keyboard IME insets (`UiSafeInsetsHelper`).
- [ ] **No Code Removed**: All previously working screens, features, and modules remain intact.
- [ ] **Clean Build Verified**: Debug APK compiles cleanly with zero Kotlin, XML, or ViewBinding errors.

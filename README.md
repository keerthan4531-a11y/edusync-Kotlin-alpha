<div align="center">

<!-- Animated Wave Header -->
<img src="https://capsule-render.vercel.app/api?type=waving&color=0:0F172A,50:4F46E5,100:06B6D4&height=220&section=header&text=EduSync%20Kotlin&fontSize=56&fontColor=FFFFFF&animation=fadeIn&fontAlignY=38&desc=Native%20Android%20Campus%20%26%20AI%20Learning%20Platform&descAlignY=58&descSize=18" width="100%" />

<!-- Animated Typing Tagline -->
<a href="https://github.com/keerthan4531-a11y/edusync-Kotlin-alpha">
  <img src="https://readme-typing-svg.demolab.com?font=Inter&weight=700&size=20&duration=2800&pause=1000&color=38BDF8&center=true&vCenter=true&width=760&lines=100%25+Pure+Kotlin+%2B+XML+Views+(Zero+Jetpack+Compose);Liquid+Glass+AGSL+Refraction+%2B+Obsidian+%26+Ceramic+Neumorphism;Adaptive+UIengine+for+Smooth+60fps+Even+on+2GB+RAM+Phones;4-Stage+Gamified+Student+%2B+Faculty+%2B+HOD+Ecosystem" alt="Typing SVG" />
</a>

<br/>

<!-- Animated / Dynamic Tech Badges -->
<p>
  <img src="https://img.shields.io/badge/Kotlin-2.1.20-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white" />
  <img src="https://img.shields.io/badge/UI-Pure%20XML%20Views%20ONLY-EF4444?style=for-the-badge" />
  <img src="https://img.shields.io/badge/Jetpack%20Compose-FORBIDDEN-DC2626?style=for-the-badge" />
  <img src="https://img.shields.io/badge/Android-API%2024%E2%80%9336-3DDC84?style=for-the-badge&logo=android&logoColor=white" />
  <img src="https://img.shields.io/badge/Performance-2GB%20RAM%2060fps-0EA5E9?style=for-the-badge" />
  <img src="https://img.shields.io/badge/Architecture-12--Module%20Clean-10B981?style=for-the-badge" />
</p>

</div>

---

> ## 🚨 STOP — MANDATORY INSTRUCTIONS FOR ALL AI CODING AGENTS
>
> **Before reading, editing, refactoring, or adding ANY code in this repository, EVERY AI agent MUST read [`app build.md`](./app%20build.md) and [`AGENTS.md`](./AGENTS.md) completely.**
>
> ### Strict Non-Negotiable Rules (Summary)
> 1. **100% PURE KOTLIN + ANDROID XML VIEWS ONLY — NEVER USE JETPACK COMPOSE.**
>    - Do **NOT** add `androidx.compose.*`, `compose = true`, `kotlin.plugin.compose`, `@Composable`, or `ComposeView` anywhere in this project.
>    - All UI must be built strictly with **XML Layouts + ViewBinding + Kotlin `Fragment` / `View` / `RecyclerView`**.
> 2. **2GB RAM / Entry-Level Phone 60fps Guarantee.**
>    - Route all blur/shader/hardware-layer decisions through `AdaptiveUiEngine` and `LowRamRenderGuard`.
>    - Use GPU-composited animations (`UiMotionKit`), lifecycle cleanup (`UiLifecycleGuard`), dynamic IME insets (`UiSafeInsetsHelper`), `PullToRefreshLayout`, `SmartEmptyStateView`, `SectionStyleUnifier`, and post-frame-1 `<ViewStub>` lazy loading (`LazySectionInflator`).
> 3. **Zero Hardcoded Theme Colors & Zero Feature Deletion.**
>    - Never hardcode `#FFFFFF` or theme-breaking hex values on text/cards; always use semantic tokens (`colors.xml` / `values-night/colors.xml`) and shared card styles (`styles_cards.xml`).
>    - Never remove existing features when fixing bugs — place new helpers in separate modular files inside `:core:designsystem/.../UIengine/`.
> 4. **Always Verify Build.**
>    - Run `./gradlew :app:assembleDebug` (or the build tool) after changes and confirm **0 errors**.
>
> 👉 **Full Engineering Constitution & Architecture Guide:** Read [`app build.md`](./app%20build.md) before touching any code.

---

## ✨ Highlights & Technology Stack

**EduSync Kotlin** is a pure-native, ultra-lightweight (~8.5 MB) Android application engineered strictly with **Kotlin 2.1.20**, **Android XML Views**, **ViewBinding**, **Coroutines + StateFlow**, and a custom **Adaptive `UIengine`** — with **zero Jetpack Compose** and **zero heavy third-party UI/animation bloat**.

- **3-Mode Adaptive Material Design Engine (`ThemeManager`)**
  - **Liquid Glass (Dark):** AMOLED obsidian canvas with live `RenderNode` backdrop sampling, AGSL `RuntimeShader` refraction (API 33+), specular rims, and scroll-morphing floating navigation dock.
  - **Obsidian Dark Neumorphism 2.0:** Raised and inset soft-shadow dark neumorphic surfaces (`DarkNeumorphicDrawable`).
  - **Ceramic Light Neumorphism 2.0:** High-contrast `#E0E5EC` soft-shadow neumorphism (`LightNeumorphicDrawable`) with semantic theme tokens ensuring crisp legibility in every mode.
- **Built-In `UIengine` Performance & Motion Kit (`:core:designsystem/.../UIengine/`)**
  - **Hardware Tiering & Anti-Jank:** `DeviceHardwareProfiler`, `PerformanceTier`, `RenderCapabilities`, `FrameJankWatchdog`, `AdaptiveUiEngine`, `AdaptiveShadowPainter`, `LowRamRenderGuard`.
  - **Lifecycle, Scroll & Keyboard Polish:** `UiLifecycleGuard`, `UiSafeInsetsHelper` (Edge-to-Edge + IME auto-hide dock), `SectionStyleUnifier` (`clipToPadding="false"` globally), `LazySectionInflator` (`<ViewStub>` post-frame-1 lazy inflation).
  - **Zero-Dependency Native Views & Motion:** `UiMotionKit` (fluid XML page transitions, staggered GPU entrances, spring press, count-up), `PullToRefreshLayout`, `SmartEmptyStateView`, `ShimmerSkeletonView`, `ConfettiBurstView`.

---

## 🧭 Multi-Role Portals

<table>
  <tr>
    <td width="33%" valign="top">
      <h3>🎓 Student Portal</h3>
      <ul>
        <li><b>Home Hub:</b> Time-aware greeting, XP/Points cards, Promo Slider, Quick Launch strip, Daily Challenges, Weekly Goal, and lazy-inflated <code>ViewStub</code> Badges &amp; College Leaderboard.</li>
        <li><b>Stages 1–4:</b>
          <ul>
            <li><b>Stage 1:</b> Reading, Listening, Writing (AI Image Gen), Speaking &amp; AI Convo.</li>
            <li><b>Stage 2:</b> Coding Arena, Code Quest, Bug Hunter, Code Battle, Boss Battle, Playground &amp; Code Coach.</li>
            <li><b>Stage 3:</b> My Projects IDE, Repos Explorer, Teams, Team Chat, Problem Briefs &amp; AI Code Review.</li>
            <li><b>Stage 4:</b> Job Portal, Mock Interview, Live Portfolio, Resume Builder/Scorer, Job Matcher &amp; Alumni.</li>
          </ul>
        </li>
        <li><b>Classrooms, Mail, Notifications &amp; Profile:</b> Join codes, stream/classwork, inbox with Pull-to-Refresh &amp; Smart Empty States, and Academic Identity profile.</li>
      </ul>
    </td>
    <td width="33%" valign="top">
      <h3>👩‍🏫 Faculty Portal</h3>
      <ul>
        <li><b>Command Dashboard:</b> Live KPIs (Students, Classes, Pending Reviews, Avg Grade) + Quick Action strip.</li>
        <li><b>Classrooms:</b> Create classrooms, share join codes, post announcements &amp; assignments.</li>
        <li><b>Submissions &amp; Grading:</b> Grade student work with instant feedback.</li>
        <li><b>Students &amp; Attendance:</b> Bulk attendance marking, stats, student leave approvals &amp; faculty leave application.</li>
        <li><b>Academics &amp; Schedule:</b> Course Plans, CIA1/CIA2/Model/Practical marks, Period Log &amp; Mon–Fri timetable CRUD.</li>
        <li><b>AI Co-Pilot:</b> Lesson plan, quiz &amp; rubric assistant.</li>
      </ul>
    </td>
    <td width="33%" valign="top">
      <h3>🏛️ HOD Portal</h3>
      <ul>
        <li><b>Department Overview:</b> Live faculty, student, approval &amp; course metrics.</li>
        <li><b>Faculty Directory:</b> Search, inspect load &amp; status across staff.</li>
        <li><b>Approvals Queue:</b> Approve/reject leave &amp; resource requests.</li>
        <li><b>Curriculum &amp; Syllabus:</b> Track department courses and unit completion.</li>
        <li><b>Analytics &amp; Reports:</b> Exportable department performance &amp; resource allocation.</li>
      </ul>
    </td>
  </tr>
</table>

---

## 🤖 5-Tier Resilient AI Gateway (`:core:ai`)

```text
User Prompt ──▶ Tier 1: ChatGPT Proxy (Vercel)
                    │ (fallback)
                    ▼
                Tier 2A: Gemini 3.7 Flash ──▶ Tier 2B: GPT-5.6 Luna
                    │ (fallback)
                    ▼
                Tier 3: LLM7 OpenAI Gateway ──▶ Tier 4: Kilo AI Gateway
```

- **Standalone Image Generation:** Anonymous AI Horde async polling (`aihorde.net`) with local fallback endpoint support for creative writing & visual prompts.

---

## 🏗️ 12-Module Project Structure

```text
EduSync/
├── app build.md           # MANDATORY AI Agent Engineering Constitution (Read First!)
├── AGENTS.md              # Standard AI Agent Auto-Discovery Rules
├── app/                   # MainActivity, Login, Role Routing, Floating Liquid Nav Dock
├── core/
│   ├── ai/                # MultiTierAiGateway, OpenAiHttpClient, Image Generation
│   ├── data/              # Session, Student, Faculty, HOD & Stage Repositories
│   ├── designsystem/      # ThemeManager, GlassView (AGSL), Neumorphism, styles_cards.xml & UIengine/
│   └── model/             # Domain Models & Enums
└── feature/
    ├── student/           # Home (ViewStub Lazy Load), Stages Timeline, Classrooms, Mail, Notifications, Profile, Settings
    ├── stage1/            # Communication & Soft Skills
    ├── stage2/            # Coding & DSA Arena
    ├── stage3/            # Real-World Projects & Teams
    ├── stage4/            # Career & Placement
    ├── faculty/           # Faculty Portal
    └── hod/               # HOD Portal
```

---

## 🔐 Security & Persistent Session Architecture

EduSync uses a **lightweight, zero-bloat, Instagram/Facebook-style persistent authentication & security stack** across both the Rust backend (`backend/`) and the Android app (`app/`, `core/data/`):

- **HttpOnly Persistent Session Cookies (`backend/src/core/cookie.rs`):**
  - Refresh tokens are issued in hardened `edusync_refresh` cookies (`HttpOnly; Secure; SameSite=Lax; Path=/api/auth`) on register, login, and refresh — protecting against XSS and CSRF while keeping users signed in automatically across app/browser restarts.
- **Short-Lived Access JWT + Refresh Token Rotation + JTI Revocation:**
  - Access JWTs are short-lived and silently refreshed in the background (`EduSyncApiClient`). Revoked token IDs (`jti`) are persisted in MongoDB (`revoked_tokens`) on logout.
- **Android Keystore Hardware-Backed AES-256-GCM (`AndroidKeystoreSessionStore.kt`):**
  - Tokens on Android are encrypted with a non-exportable 256-bit key stored inside the **Android Keystore / TEE** using `AES/GCM/NoPadding` with a fresh random 12-byte IV per write and 128-bit authentication tag (with automatic migration from legacy plaintext preferences).
- **Multi-Device Session Registry (`user_sessions`):**
  - Every login is tracked by device label and last-seen timestamp via `GET /api/auth/sessions`, `DELETE /api/auth/sessions/:session_id`, and `POST /api/auth/sessions/revoke-all` — wired directly into the **Active Sessions & Devices** bottom sheet in Profile (`ActiveSessionsBottomSheet.kt`).
- **Additional Core Protections:**
  - **Argon2id** password hashing, **4-Role RBAC** (`STUDENT`, `FACULTY`, `HOD`, `AI_ADMIN`), **HMAC-SHA256** verifiable Stage Certificates (`core/crypto.rs`), per-user **ECDH E2EE** mail keys (`E2eeCrypto.kt`), rate limiting, and audit logging (`audit_logs`).

---

## 🚀 Build & Run

```bash
# Clone the repository
git clone https://github.com/keerthan4531-a11y/edusync-Kotlin-alpha.git
cd edusync-Kotlin-alpha

# Assemble Debug APK (Pure Kotlin + XML Views)
./gradlew :app:assembleDebug

# Build & install Debug APK onto a connected Android device
./gradlew :app:installDebug
```

---

<div align="center">
  <img src="https://capsule-render.vercel.app/api?type=waving&color=0:06B6D4,50:4F46E5,100:0F172A&height=110&section=footer" width="100%" />
</div>

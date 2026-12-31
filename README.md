<div align="center">

<!-- Animated Hero Banner -->
<img src="docs/assets/banner.svg" alt="EduSync — Native Android Campus &amp; AI Learning Platform" width="100%" />

<br/>

[![Platform](https://img.shields.io/badge/Android-API%2024%E2%80%9336-38BDF8?style=for-the-badge&logo=android&logoColor=050814&labelColor=0F172A)](https://developer.android.com)
[![Language](https://img.shields.io/badge/Kotlin-2.1.20%20%7C%20XML%20Views-818CF8?style=for-the-badge&logo=kotlin&logoColor=FFFFFF&labelColor=0F172A)](https://kotlinlang.org)
[![Zero Compose](https://img.shields.io/badge/Jetpack%20Compose-FORBIDDEN-EF4444?style=for-the-badge&labelColor=0F172A)](#mandatory-rules-for-ai-agents)
[![Backend](https://img.shields.io/badge/Rust%20Axum-158%20Files-34D399?style=for-the-badge&logo=rust&logoColor=050814&labelColor=0F172A)](#architecture)
[![Security](https://img.shields.io/badge/Auth-Argon2id%20%2B%20Cookies-F59E0B?style=for-the-badge&labelColor=0F172A)](#security--persistent-sessions)
[![Performance](https://img.shields.io/badge/UIengine-2GB%20RAM%2060FPS-22D3EE?style=for-the-badge&labelColor=0F172A)](#key-features)

<br/>

**A pure Kotlin &amp; XML native campus ecosystem powered by a Rust Axum backend &amp; 5-Tier AI Gateway.**  
Experience **Liquid Glass AGSL refraction**, 3-theme adaptive design, real-time WebSocket sync, **4-Stage gamified learning**, and dedicated **Student / Faculty / HOD / Admin Web** portals — engineered for smooth **60fps even on 2GB RAM phones**.

[Features](#-key-features) • [Workflow](#-ecosystem-workflow) • [4-Stage Journey](#-4-stage-learning-journey) • [Architecture](#-architecture) • [Security](#-security--persistent-sessions) • [Quick Start](#-quick-start)

</div>

<br/>

<img src="docs/assets/divider.svg" width="100%" alt=""/>

## 🚨 Mandatory Rules for AI Agents

> **Before reading, editing, refactoring, or adding ANY code in this repository, EVERY AI agent MUST read [`app build.md`](./app%20build.md), [`backend build.md`](./backend%20build.md), and [`AGENTS.md`](./AGENTS.md) completely.**
>
> 1. **100% Pure Kotlin + Android XML Views ONLY — Zero Jetpack Compose.** Never add `androidx.compose.*`, `compose = true`, `@Composable`, or `ComposeView`.
> 2. **2GB RAM / Entry-Level 60FPS Guarantee.** Route blur/shader/hardware layers through `AdaptiveUiEngine` and `LowRamRenderGuard`, use `UiMotionKit`, `UiLifecycleGuard`, `UiSafeInsetsHelper`, `SectionStyleUnifier`, and `<ViewStub>` `LazySectionInflator`.
> 3. **3-Theme Semantic Contrast &amp; Zero Feature Deletion.** Never hardcode theme-breaking hex colors on text/cards; always use semantic tokens (`colors.xml` / `values-night/colors.xml`) and shared card styles (`styles_cards.xml`).
> 4. **Always Verify Build.** Run `./gradlew :app:assembleDebug` (and unit tests) before finishing and confirm **0 errors**.

<br/>

<img src="docs/assets/divider.svg" width="100%" alt=""/>

## ✨ Key Features

<table>
  <tr>
    <td width="50%" valign="top">
      <h3>🪟 3-Engine Adaptive Material UI</h3>
      <p>Instantly switch between <b>Liquid Glass (Dark)</b> with live <code>RenderNode</code> backdrop sampling &amp; AGSL <code>RuntimeShader</code> refraction (API 33+), <b>Obsidian Dark Neumorphism 2.0</b>, and <b>Ceramic Light Neumorphism 2.0</b> — all powered by zero-bloat semantic tokens.</p>
    </td>
    <td width="50%" valign="top">
      <h3>⚡ Custom <code>UIengine</code> (2GB RAM 60FPS)</h3>
      <p>Built-in hardware tiering (<code>DeviceHardwareProfiler</code>, <code>FrameJankWatchdog</code>, <code>LowRamRenderGuard</code>), GPU-only transitions (<code>UiMotionKit</code>), <code>PullToRefreshLayout</code>, <code>SmartEmptyStateView</code>, shimmer skeletons, confetti bursts, and post-frame-1 <code>&lt;ViewStub&gt;</code> lazy inflation.</p>
    </td>
  </tr>
  <tr>
    <td width="50%" valign="top">
      <h3>🦀 Massive Rust Axum Backend (158 Files)</h3>
      <p>Clean layered modular architecture in <code>backend/src/</code> — Config, Core, Middleware, Models, Repositories, Services, Routes, Jobs, and real-time <b>WebSocket Hub</b> backed by <b>MongoDB Atlas</b> and optional <b>Upstash Redis</b> distributed rate limiting.</p>
    </td>
    <td width="50%" valign="top">
      <h3>🤖 5-Tier Resilient AI Gateway</h3>
      <p>Automatic multi-provider failover across <b>ChatGPT Proxy</b> → <b>Gemini 3.7 Flash</b> → <b>GPT-5.6 Luna</b> → <b>LLM7 Gateway</b> → <b>Kilo AI Gateway</b>, plus standalone async AI Horde image generation and admin-controlled guardrails &amp; telemetry.</p>
    </td>
  </tr>
  <tr>
    <td width="50%" valign="top">
      <h3>📬 Rich Mail, Inline Invites &amp; Live Alerts</h3>
      <p>Clean segmented Mail folders (<b>Inbox / Sent / Starred / Trash</b>) with contextual empty states, scrollable selectable body, reply support, <b>one-tap Classroom Invite Accept/Decline right inside Mail</b>, and a dedicated top-right <b>Notification Bell</b> with live unread dot.</p>
    </td>
    <td width="50%" valign="top">
      <h3>💻 Live Code Sandbox &amp; WS Squad Chats</h3>
      <p>Stage 2 runs real multi-language code submissions via <b>Piston</b> against server-side test cases with authoritative XP/coin rewards. Stage 3 features collaborative project workspaces, file versioning, join requests, and real-time <b>WebSocket Squad Chats</b>.</p>
    </td>
  </tr>
  <tr>
    <td width="50%" valign="top">
      <h3>🌐 Standalone React Admin Portal</h3>
      <p>Deployed separately on <b>Cloudflare Pages</b> (<code>admin-web/</code>) outside the mobile app — full <b>RBAC</b> control for creating/managing Student, Faculty &amp; HOD accounts, resetting passwords, auditing logs, and tuning AI tiers &amp; guardrails live.</p>
    </td>
    <td width="50%" valign="top">
      <h3>🔐 Instagram-Grade Persistent Sessions</h3>
      <p>Hardened <b>HttpOnly</b> refresh cookies + short-lived JWT rotation + <b>Android Keystore AES-256-GCM</b> token storage + <b>Multi-Device Session Registry</b> (view &amp; revoke active devices anytime) + <b>Argon2id</b> hashing + <b>ECDH E2EE</b> mail keys.</p>
    </td>
  </tr>
</table>

<br/>

<img src="docs/assets/divider.svg" width="100%" alt=""/>

## 🔄 Ecosystem Workflow

<!-- Animated Workflow Diagram -->
<img src="docs/assets/workflow.svg" alt="EduSync Real-Time Architecture Workflow" width="100%" />

### Role &amp; Portal Matrix

| Portal | Primary Platform | Key Capabilities | Live Backend Sync |
| :--- | :---: | :--- | :---: |
| **Student** | Android XML (`:feature:student`, `:stage1`–`4`) | Home Hub, Stages 1–4, Classrooms, Mail, Notifications, Attendance, Marks, Leave/OD, Shop &amp; Certs | **REST + WebSocket** |
| **Faculty** | Android XML (`:feature:faculty`) | Classrooms, Announcements, Assignments, AI Grading, Bulk Attendance, Marks, Timetable &amp; Co-Pilot | **REST + WebSocket** |
| **HOD** | Android XML (`:feature:hod`) | Dept Dashboard, Faculty Directory, Leave/Resource Approvals, Curriculum, Syllabus &amp; Analytics | **REST** |
| **Admin Web** | React + Vite (`admin-web/`, Cloudflare Pages) | Create/Suspend Users, Reset Passwords, Audit Logs, AI Tiers, Routing Rules &amp; Guardrails | **Admin-Only REST** |

### Real-Time Auth, Mail &amp; Classroom Sequence (Mermaid)

```mermaid
sequenceDiagram
    autonumber
    actor User
    participant App as Android App (Kotlin + XML)
    participant KS as Keystore AES-256-GCM
    participant API as Rust Axum Backend
    participant DB as MongoDB Atlas
    participant WS as WebSocket Hub

    User->>App: Sign in once (ID + Password)
    App->>API: POST /api/auth/login
    API->>DB: Verify Argon2id hash &amp; create user_session
    API-->>App: Access JWT + HttpOnly edusync_refresh cookie
    App->>KS: Encrypt &amp; store session tokens in hardware Keystore
    App->>WS: Connect /ws/notifications &amp; /ws/projects/{id}
    Note over App,WS: Real-time alerts, mail &amp; Stage 3 chat stream in &lt;50ms
    opt Faculty invites student to classroom
        API->>DB: Create Mail invite + Notification
        WS-->>App: Push instant unread dot on Mail &amp; Bell icons
        User->>App: Open Mail → tap Accept &amp; Join inline
        App->>API: Accept classroom invite &amp; sync roster
    end
```

<br/>

<img src="docs/assets/divider.svg" width="100%" alt=""/>

## 🚀 4-Stage Learning Journey

<!-- Animated 4-Stage Timeline -->
<img src="docs/assets/stages.svg" alt="EduSync 4-Stage Gamified Learning Journey" width="100%" />

<table>
  <tr>
    <td width="25%" valign="top">
      <h4>Stage 1 • Communication</h4>
      <p>Reading, Listening, Writing (AI Image Gen), Speaking, AI Convo &amp; live <b>Vocab SRS</b> synced with MongoDB.</p>
    </td>
    <td width="25%" valign="top">
      <h4>Stage 2 • Coding Arena</h4>
      <p>Coding Arena, Code Quest, Bug Hunter, Battles, Playground &amp; live <b>Piston</b> server-side execution.</p>
    </td>
    <td width="25%" valign="top">
      <h4>Stage 3 • Real Projects</h4>
      <p>Projects IDE, Repos, File Versioning, Teams, Problems, AI Review &amp; live <b>WS Squad Chats</b>.</p>
    </td>
    <td width="25%" valign="top">
      <h4>Stage 4 • Career Launch</h4>
      <p>Job Portal, Resume Builder &amp; Scorer, Mock Interviews, Live Portfolio, Alumni &amp; <b>HMAC Certs</b>.</p>
    </td>
  </tr>
</table>

<br/>

<img src="docs/assets/divider.svg" width="100%" alt=""/>

## 🏛️ Architecture

**13 Clean Gradle Modules** + **158-File Rust Axum Backend** + **Standalone React Admin Portal**:

```text
EduSync/
├── AGENTS.md                        # Auto-discovery rules for all AI coding agents
├── app build.md                     # MANDATORY Android engineering constitution
├── backend build.md                 # MANDATORY Rust backend architecture &amp; checklist
├── docs/assets/                     # Animated SVG hero, dividers, workflow &amp; stage timeline
├── app/                             # MainActivity, Login, Role Routing, Bell/Mail Header &amp; Liquid Dock
├── core/
│   ├── ai/                          # MultiTierAiGateway, OpenAiHttpClient &amp; Image Generation
│   ├── data/                        # API clients, KeystoreSessionStore, E2EE, Repos &amp; WS clients
│   ├── designsystem/                # ThemeManager, GlassView (AGSL), Neumorphism &amp; UIengine/
│   └── model/                       # Shared domain models, roles &amp; DTO contracts
├── feature/
│   ├── student/                     # Home, Stages Timeline, Classrooms, Mail, Notifications, Academics, Profile
│   ├── stage1/                      # Communication, Vocab SRS &amp; Soft Skills
│   ├── stage2/                      # Coding Arena &amp; Piston Runner
│   ├── stage3/                      # Projects IDE, Versioning &amp; Live WS Squad Chats
│   ├── stage4/                      # Career, Jobs, Mock Interviews &amp; Certificates
│   ├── faculty/                     # Faculty Dashboard, Grading, Attendance &amp; Co-Pilot
│   ├── hod/                         # HOD Approvals, Curriculum, Resources &amp; Reports
│   └── aiadmin/                     # In-app AI Admin diagnostics &amp; tier controls
├── backend/                         # Rust (Axum + Tokio + MongoDB Atlas + WebSockets — 158 .rs files)
│   └── src/
│       ├── config/                  # Env, MongoDB, Redis, CORS &amp; gamification constants
│       ├── core/                    # JWT, HttpOnly cookies, Argon2id, RBAC, HMAC certs, rate limit
│       ├── middleware/              # Auth extractor, role guards &amp; request logging
│       ├── models/                  # Domain schemas (Users, Stages, Faculty, HOD, AI Admin, Mail)
│       ├── repositories/            # Pure MongoDB data access layer
│       ├── services/                # Business logic, grading, attendance, AI gateway &amp; gamification
│       ├── routes/                  # REST controllers (/api/auth, /api/student, /api/admin, etc.)
│       ├── ws/                      # Real-time WebSocket hub (notifications, project chat, challenges)
│       └── jobs/                    # Daily resets &amp; optional seed data
└── admin-web/                       # Standalone React + Vite Admin Control Portal (Cloudflare Pages)
    └── src/                         # api/, components/, pages/, types/
```

<br/>

<img src="docs/assets/divider.svg" width="100%" alt=""/>

## 🔒 Security &amp; Persistent Sessions

- **HttpOnly Persistent Cookies (`backend/src/core/cookie.rs`):** Refresh tokens are issued inside hardened `edusync_refresh` cookies (`HttpOnly; Secure; SameSite=Lax; Path=/api/auth`) — keeping users signed in automatically across app restarts while blocking XSS &amp; CSRF.
- **Short-Lived JWT + Rotation + Revocation:** Access tokens silently refresh in the background; revoked token IDs (`jti`) are persisted in MongoDB (`revoked_tokens`) on logout.
- **Android Keystore Hardware-Backed AES-256-GCM (`AndroidKeystoreSessionStore.kt`):** Tokens are encrypted on-device with a non-exportable 256-bit key in TEE/Keystore using a fresh 12-byte IV &amp; 128-bit GCM auth tag per write.
- **Multi-Device Session Registry (`user_sessions`):** View active devices and revoke single or all sessions via `GET /api/auth/sessions`, `DELETE /api/auth/sessions/:id`, and `POST /api/auth/sessions/revoke-all` (wired to `ActiveSessionsBottomSheet.kt`).
- **Argon2id + 4-Role RBAC + E2EE + HMAC Certs:** Strong password hashing, strict route guards (`STUDENT`, `FACULTY`, `HOD`, `AI_ADMIN`), per-user ECDH mail keys (`E2eeCrypto.kt`), HMAC-SHA256 verifiable Stage Certificates, rate limiting, and full audit logging.

<br/>

<img src="docs/assets/divider.svg" width="100%" alt=""/>

## 🛠️ Tech Stack

| Layer | Technology |
| :--- | :--- |
| **Android UI** | Pure **Kotlin `2.1.20`** • **Android XML Views** • **ViewBinding** • **AGP `9.1.1`** • Zero Compose |
| **Visual Engines** | Custom `UIengine` • `GlassView` (AGSL API 33+) • Obsidian &amp; Ceramic Neumorphism |
| **Backend API** | **Rust** • **Axum** • **Tokio** • **WebSockets** • **158 source files** (Render Docker) |
| **Database &amp; Cache** | **MongoDB Atlas** • Optional **Upstash Redis** distributed rate limiting |
| **Code Execution** | **Piston** sandboxed runner for Stage 2 live code &amp; test-case grading |
| **AI Gateway** | 5-Tier resilient fallback (ChatGPT Proxy, Gemini, GPT, LLM7, Kilo) + AI Horde Image Gen |
| **Admin Portal** | **React + Vite + TypeScript** deployed on **Cloudflare Pages** |
| **Security** | Argon2id • HttpOnly Cookies • JWT Rotation • Android Keystore AES-256-GCM • ECDH E2EE • HMAC-SHA256 |

<br/>

<img src="docs/assets/divider.svg" width="100%" alt=""/>

## 🚀 Quick Start

```bash
# 1. Clone the repository
git clone https://github.com/keerthan4531-a11y/edusync-Kotlin-alpha.git
cd edusync-Kotlin-alpha

# 2. Run unit tests &amp; assemble Debug APK (Pure Kotlin + XML Views)
./gradlew test :app:assembleDebug

# 3. Install Debug APK onto a connected Android device
./gradlew :app:installDebug
```

### Run Backend / Admin Web Locally

```bash
# Rust Backend
cd backend
cargo test
cargo run

# React Admin Web Portal
cd admin-web
npm install && npm run build
```

<br/>

<div align="center">

<img src="docs/assets/divider.svg" width="100%" alt=""/>

<br/>

**Built with Pure Kotlin, XML Views, Rust &amp; Craft.**  
*Zero Jetpack Compose • Smooth 60FPS on 2GB RAM • Real-Time Campus Ecosystem*

</div>

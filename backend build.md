# EduSync Backend — Mandatory AI Agent Engineering Constitution (`backend build.md`)

> **STOP AND READ THIS ENTIRE DOCUMENT BEFORE WRITING, EDITING, OR DELETING ANY FILE IN `backend/` OR API INTEGRATION CODE.**
>
> Multiple developers and AI coding agents collaborate on this repository. Every AI agent working on the backend **MUST** strictly obey every architecture, layering, security, and deployment rule below. Monolithic files, unguarded queries, or breaking API contracts will be rejected.

---

## 1. THE #1 NON-NEGOTIABLE STACK: RUST + AXUM + MONGODB (100% CARD-FREE DEPLOY)

EduSync's backend is engineered in **Pure Rust (Async Tokio + Axum)** with **MongoDB** so that it runs at **~15–25 MB RAM** and handles thousands of concurrent users & WebSockets on **100% card-free free-tier cloud hosting**.

### STRICTLY FORBIDDEN — NEVER ADD OR DO:
- **NEVER** create a monolithic `main.rs` or dump routes/DB/business logic into one file (strictly forbid 500+ line God-files).
- **NEVER** introduce Python, Node.js, TypeScript, or Prisma into `backend/`.
- **NEVER** execute untrusted student code (`python`, `js`, `c++`) inside the Rust server using `std::process::Command`. Always delegate to the external **Piston API** sandbox.
- **NEVER** use `.unwrap()` or `.expect()` inside HTTP route handlers, WebSocket loops, or background tasks (always propagate `AppError` via `?`).
- **NEVER** hardcode secrets (`JWT_SECRET`, `MONGODB_URI`, AI API keys) in source files. Always load from environment variables.
- **NEVER** trust client-sent XP, coins, role, or user IDs in request bodies—always derive `user_id` & `role` from the verified JWT `AuthUser` extractor and compute rewards server-side.

### ALWAYS REQUIRED:
- **ALWAYS** use **Axum** + **Tokio** + **Tower-HTTP** (`cors`, `trace`, `limit`) + **Official `mongodb` async Rust driver** + **Serde**.
- **ALWAYS** keep each file small, single-purpose, and modular (**100+ focused files** across clean layers).
- **ALWAYS** design for **512 MB RAM / Render Free Tier + GitHub Actions Docker (`ghcr.io`) + MongoDB Atlas M0 (Free) + Upstash Redis (Free)** — zero credit card required.

---

## 2. Technology Stack & Free-Tier Deployment Architecture

| Layer | Technology / Service | Notes |
|---|---|---|
| **Language** | Rust (Stable, Edition 2021+) | Ultra-low RAM (~15–25 MB runtime), memory-safe |
| **Web & WS** | `axum` + `tokio` + `tower-http` | Built-in WebSockets, SSE AI streaming, async middleware |
| **Database** | **MongoDB** (`mongodb` + `bson` + `serde`) | Hosted on **MongoDB Atlas M0 Free (512 MB, no card)** |
| **Cache / Rate Limit** | **Upstash Redis** (`redis` crate, optional) | **Free tier (no card)**; graceful in-memory fallback if `REDIS_URL` is unset |
| **Auth & Crypto** | `jsonwebtoken` (HS256) + `argon2` | Access + Refresh tokens, 4-role RBAC |
| **HTTP / AI Client** | `reqwest` (`stream`, `rustls-tls`) + `eventsource-stream` | Zero OpenSSL system-lib bloat; clean SSE streaming |
| **Code Sandbox** | External **Piston API** (`PISTON_URL`) | Safe isolated execution for Stage 2 & Language Courses |
| **CI/CD & Hosting** | **GitHub Actions** → `ghcr.io` → **Render Free** (or HF Spaces) | Compiled in CI (~20 MB static Docker image) so 512 MB host never OOMs; `/api/health` keep-alive |

---

## 3. Strict 100+ File Modular Directory Structure (`backend/`)

Every AI agent **MUST** place new code in the exact layer and file matching its responsibility:

```text
backend/
├── Cargo.toml
├── Dockerfile                        # Multi-stage rust:slim -> debian:bookworm-slim / distroless (~20MB)
├── render.yaml                       # Card-free Render Web Service blueprint
├── .env.example                      # MONGODB_URI, REDIS_URL, JWT_SECRET, PISTON_URL, AI keys
└── src/
    ├── main.rs                       # Entrypoint: config load, DB/Redis init, router mount, graceful shutdown
    ├── state.rs                      # AppState (MongoDB Database, Redis, reqwest::Client, WsHub)
    │
    ├── config/                       # (~6 files) Environment & infrastructure setup
    │   ├── mod.rs
    │   ├── env.rs                    # Typed Config struct from env vars
    │   ├── mongo.rs                  # Async MongoDB client + startup index creation
    │   ├── redis.rs                  # Optional Upstash Redis client + fallback
    │   ├── cors.rs                   # CORS layer configuration
    │   └── constants.rs              # XP/Level formulas, Stage 1-4 thresholds, default limits
    │
    ├── core/                         # (~8 files) Shared primitives & security utilities
    │   ├── mod.rs
    │   ├── error.rs                  # Unified AppError enum -> IntoResponse JSON mapping
    │   ├── response.rs               # ApiResponse<T> envelope { success, data, error, meta }
    │   ├── jwt.rs                    # JWT Claims, encode/decode access & refresh tokens
    │   ├── password.rs               # Argon2id hash & verify
    │   ├── rbac.rs                   # Role enum (STUDENT, FACULTY, HOD, AI_ADMIN) + permission helpers
    │   ├── pagination.rs             # PageQuery (page, limit) + Paginated<T>
    │   └── time.rs                   # UTC/IST date helpers for daily streaks & schedules
    │
    ├── middleware/                   # (~5 files) Axum extractors & Tower layers
    │   ├── mod.rs
    │   ├── auth_extractor.rs         # AuthUser extractor (verifies Bearer JWT)
    │   ├── role_guard.rs             # FacultyOnly, HodOnly, AiAdminOnly, StaffOnly extractors
    │   ├── rate_limiter.rs           # Per-user/IP rate limit (Redis or in-memory)
    │   └── request_logger.rs         # Structured request/latency tracing
    │
    ├── models/                       # (~14+ files) Pure Serde + BSON domain structs & DTOs
    │   ├── mod.rs
    │   ├── user.rs                   # UserDoc, AcademicProfile, LoginReq, RegisterReq, TokenRes
    │   ├── credits.rs                # XpTransactionDoc, DailyChallengeDoc, BadgeDoc, TransferReq
    │   ├── classroom.rs              # ClassroomDoc, InviteDoc, AnnouncementDoc, AssignmentDoc, SubmissionDoc, MaterialDoc
    │   ├── faculty.rs                # AttendanceSessionDoc, ScheduleSlotDoc, PeriodLogDoc, InternalMarkDoc, LeaveRequestDoc, CommunityDoc
    │   ├── hod.rs                    # HodApprovalDoc, HodCourseDoc, SyllabusTopicDoc, CalendarEventDoc, ResourceDoc, MaintenanceDoc, LicenseDoc, ReportDoc
    │   ├── stage1.rs                 # ReadingChallengeDoc, ListeningItemDoc, WritingEvalReq, SpeakingEvalReq, VocabDoc
    │   ├── stage2.rs                 # CodingChallengeDoc, QuestWorldDoc, BugChallengeDoc, CodeRunReq/Res, PairSessionDoc
    │   ├── stage3.rs                 # ProblemStatementDoc, ProjectDoc, ProjectFileDoc, FileVersionDoc, GroupDoc, JoinRequestDoc, TeamMessageDoc
    │   ├── stage4.rs                 # JobOpeningDoc, JobApplicationDoc, ResumeDraftDoc, InterviewSessionDoc, AptitudeDoc, AlumniDoc, PortfolioDoc
    │   ├── mail_notif.rs             # MailDoc, MailFolder, NotificationDoc
    │   ├── forum.rs                  # ForumPostDoc, ForumReplyDoc
    │   └── ai_admin.rs               # AiTierDoc, AiRoutingRuleDoc, AiGuardrailDoc, AiRouteAttemptDoc, AiChatReq/Res
    │
    ├── repositories/                 # (~18+ files) MongoDB CRUD ONLY (Zero business logic)
    │   ├── mod.rs
    │   ├── user_repo.rs
    │   ├── credits_repo.rs
    │   ├── classroom_repo.rs
    │   ├── assignment_repo.rs
    │   ├── attendance_repo.rs
    │   ├── faculty_repo.rs
    │   ├── hod_approval_repo.rs
    │   ├── hod_curriculum_repo.rs
    │   ├── hod_resource_repo.rs
    │   ├── stage1_repo.rs
    │   ├── stage2_repo.rs
    │   ├── stage3_repo.rs
    │   ├── stage4_repo.rs
    │   ├── mail_repo.rs
    │   ├── notif_repo.rs
    │   ├── forum_repo.rs
    │   ├── ai_config_repo.rs
    │   └── telemetry_repo.rs
    │
    ├── services/                     # (~16+ files) Pure business rules & orchestration
    │   ├── mod.rs
    │   ├── auth_service.rs
    │   ├── gamification_service.rs   # Server-authoritative XP, coins, level, streak, badges, stage unlock
    │   ├── leaderboard_service.rs
    │   ├── classroom_service.rs
    │   ├── grading_service.rs        # Submission grading, AI bulk grade, plagiarism check
    │   ├── attendance_service.rs
    │   ├── hod_approval_service.rs
    │   ├── hod_report_service.rs
    │   ├── stage1_service.rs         # AI writing/speaking/pronunciation eval + dynamic challenges
    │   ├── stage2_service.rs         # Piston API execution + test-case verification
    │   ├── stage3_service.rs         # Project files, version history, group join/invite flow
    │   ├── stage4_service.rs         # Resume scoring, job matching, mock interview flow
    │   ├── mail_service.rs
    │   ├── notif_service.rs
    │   ├── ai_gateway_service.rs     # Multi-tier fallback, guardrails, SSE streaming
    │   └── ai_admin_service.rs       # Tier management, routing rules, benchmarks
    │
    ├── routes/                       # (~23+ files) Thin HTTP handlers (Extract -> Call Service -> Return ApiResponse)
    │   ├── mod.rs                    # Mounts all sub-routers under /api/*
    │   ├── health.rs                 # GET /api/health, GET /api/ping (UptimeRobot keep-alive, zero DB call)
    │   ├── auth.rs                   # /api/auth/*
    │   ├── users.rs                  # /api/users/*
    │   ├── credits.rs                # /api/credits/*
    │   ├── student.rs                # /api/student/*
    │   ├── classrooms.rs             # /api/classrooms/*
    │   ├── mail.rs                   # /api/mail/*
    │   ├── notifications.rs          # /api/notifications/*
    │   ├── forum.rs                  # /api/forum/*
    │   ├── faculty_classrooms.rs     # /api/faculty/classrooms/*
    │   ├── faculty_grading.rs        # /api/faculty/submissions/*, AI grading
    │   ├── faculty_academics.rs      # /api/faculty/attendance, schedule, marks, leaves, communities
    │   ├── hod_dashboard.rs          # /api/hod/dashboard, analytics, faculty
    │   ├── hod_approvals.rs          # /api/hod/approvals/*
    │   ├── hod_curriculum.rs         # /api/hod/courses, syllabus, calendar
    │   ├── hod_resources.rs          # /api/hod/resources, maintenance, licenses, resource-requests
    │   ├── hod_reports.rs            # /api/hod/reports/*
    │   ├── stage1.rs                 # /api/stage1/*, /api/speech/*
    │   ├── stage2.rs                 # /api/stage2/*, /api/compiler/*, /api/pair-programming/*
    │   ├── stage3.rs                 # /api/stage3/*, /api/projects/*, /api/groups/*, /api/problem-statements/*
    │   ├── stage4.rs                 # /api/stage4/*, /api/jobs/*, /api/resume/*, /api/interviews/*, /api/linkedin/*
    │   ├── ai.rs                     # /api/ai/chat, /api/ai/chat-stream (SSE), feature AI endpoints
    │   └── ai_admin.rs               # /api/ai-admin/*
    │
    ├── ws/                           # (~5 files) Real-time WebSocket hub
    │   ├── mod.rs
    │   ├── hub.rs                    # tokio::sync::broadcast room registry
    │   ├── project_chat.rs           # /ws/projects/{project_id}
    │   ├── challenges.rs             # /ws/challenges
    │   └── notifications_ws.rs       # /ws/notifications
    │
    └── jobs/                         # (~3 files) Background tasks & startup seeders
        ├── mod.rs
        ├── daily_reset.rs            # Daily challenge & streak maintenance
        └── seed_data.rs              # Idempotent seed for demo users, challenges, and default AI tiers
```

---

## 4. Mandatory Layering & Dependency Rules

All code **MUST** obey this strict one-way call flow:

```text
routes/ (HTTP / WS) ──▶ services/ (Business Logic) ──▶ repositories/ (MongoDB) ──▶ MongoDB Atlas
         │                       │                            │
         └───────────────────────┴──▶ models/ & core/ ◀───────┘
```

1. **`routes/`**: Only parses `Path`, `Query`, `Json`, `AuthUser`, calls `services/`, and returns `Result<ApiResponse<T>, AppError>`. **NEVER** import `mongodb::Collection` in `routes/`.
2. **`services/`**: Enforces ownership, RBAC, XP/Coin calculations, AI guardrails, and cross-repository transactions. **NEVER** return raw `axum::http::Response` from domain services (return typed domain structs or `Result<T, AppError>`).
3. **`repositories/`**: Only performs MongoDB `find`, `insert_one`, `update_one`, `delete_one`, `aggregate`. **NEVER** award XP or check JWTs inside `repositories/`.

---

## 5. Mandatory Business Logic Contracts (Must Match Android App)

### A. Unified API Response Envelope
Every REST endpoint **MUST** return:
```json
{
  "success": true,
  "data": { ... },
  "error": null
}
```
On error (`AppError` -> HTTP 400/401/403/404/429/500):
```json
{
  "success": false,
  "data": null,
  "error": {
    "code": "FORBIDDEN_ROLE",
    "message": "Only HOD can approve this request."
  }
}
```

### B. 4-Role RBAC Matrix (`models/user.rs` & `core/rbac.rs`)
Roles must match `:core:model` `UserRole`:
- `STUDENT`: Accesses student dashboard, stages 1–4, classrooms (enrolled), mail, notifications, forum, jobs/resume.
- `FACULTY`: Creates/manages own classrooms, materials, announcements, assignments, grades submissions, marks attendance, submits leave/community requests, uses Faculty AI Co-Pilot.
- `HOD`: Department-wide analytics, faculty directory, approves/rejects `HodApprovalDoc` & resource requests, manages courses/syllabus/resources/licenses, generates reports, uses HOD AI.
- `AI_ADMIN`: Manages `AiTierDoc`, `AiRoutingRuleDoc`, `AiGuardrailDoc`, views `AiRouteAttemptDoc` telemetry, runs benchmarks, manages user accounts/credits.

### C. Server-Authoritative Gamification (`services/gamification_service.rs`)
- **Level Formula**: `level = (xp.max(0) / 500) + 1` (must match `SessionRepository.levelForXp` in `:core:data`).
- **Stage Unlock Gates**:
  - Stage 1: `0 XP`
  - Stage 2: `1000 XP`
  - Stage 3: `3000 XP`
  - Stage 4: `6000 XP`
- **Atomic Ledger**: Every XP/coin award or spend **MUST** atomically update `users` (`$inc`) and insert an immutable record in `xp_transactions`. Prevent negative coins (`coins >= cost` check before deduction).
- **Idempotent Rewards**: Daily challenges (`easy`, `medium`, `hard`) and learning tasks **MUST** check completion state in DB so re-submitting the same task cannot farm infinite XP.

### D. AI Inference & Admin Config Sync (`:core:ai` + `routes/ai_admin.rs`)
- **Client-IP AI Inference (MANDATORY)**: Free/public AI inference calls (`MultiTierAiGateway` in `:core:ai`) **MUST remain on the Android client** so requests originate from each user's own IP rather than hitting Render's single shared server IP rate-limits.
- **Backend AI Role**: The Rust backend **MUST NOT** proxy every student's free LLM inference request by default. Instead, the backend manages **AI Admin configuration sync** (`ai_tiers`, `ai_routing_rules`, `ai_guardrails`) and **telemetry logs** (`ai_route_attempts`), plus optional server-side AI endpoints only when a paid/server-only key is explicitly configured.

### E. Stage 2 Sandboxed Code Execution (`services/stage2_service.rs`)
- **NEVER** run user-submitted code on the backend host.
- Forward `{ language, version, files, stdin }` to `PISTON_URL` (`https://emkc.org/api/v2/piston/execute` or self-hosted Piston) with a strict timeout, compare `stdout` against expected `TestCase` outputs, and award XP only on first-time pass.

### F. Real-Time WebSockets (`ws/`)
- Authenticate WebSocket connections via `?token=<jwt>` on upgrade.
- Scope broadcasts by `project_id` (`/ws/projects/{project_id}`) or challenge room (`/ws/challenges`) using `tokio::sync::broadcast`. Persist chat messages to MongoDB (`stage3_messages`) before broadcasting.

### G. Keep-Alive Health Endpoint (`routes/health.rs`)
- `GET /api/health` and `GET /api/ping` **MUST** return `200 OK` immediately without querying MongoDB or Redis, so UptimeRobot (10-minute ping) keeps Render Free Tier awake 24/7 with zero DB overhead.

---

## 6. MongoDB Collections & Mandatory Indexes (`config/mongo.rs`)

Create these indexes idempotently on startup:
- `users`: unique index on `email`, index on `role`, index on `xp` (descending, for leaderboard).
- `classrooms`: unique index on `code`, index on `faculty_id`.
- `assignments`: index on `classroom_id`.
- `submissions`: compound unique index on `(assignment_id, student_id)`.
- `xp_transactions`: compound index on `(user_id, created_at)`.
- `stage3_messages`: compound index on `(project_id, created_at)`.
- `notifications`: compound index on `(user_id, is_read, created_at)`.
- `ai_route_attempts`: index on `created_at` (with TTL index e.g. 7–30 days to stay well under MongoDB Atlas 512 MB free limit!).

---

## 7. Mandatory Pre-Flight & Post-Edit Checklist for Every AI Agent

Before finishing ANY task in `backend/`, every AI agent **MUST** verify:
- [ ] **Modular File Check**: Changes are in the proper `config/`, `core/`, `middleware/`, `models/`, `repositories/`, `services/`, `routes/`, `ws/`, or `jobs/` file—no monolithic bloat.
- [ ] **Layering Check**: Zero DB queries in `routes/`, zero HTTP types in `repositories/`.
- [ ] **Zero Panic Check**: No `.unwrap()` or `.expect()` in request/WS/job paths; all errors mapped to `AppError`.
- [ ] **Security Check**: Protected routes use `AuthUser` + role guard; `user_id` comes from JWT, never from client body; no hardcoded secrets.
- [ ] **Free-Tier Safe**: No heavy system dependencies added to `Dockerfile`; MongoDB Atlas 512 MB & Render 512 MB RAM respected.
- [ ] **Compile & Test Verified**: `cargo check`, `cargo clippy`, and `cargo test` (or Docker build) pass with 0 errors before completing the task.

---

## 8. Live Infrastructure, CI/CD & Phase Handoff (Read Before Coding)

### Live Deployment & Auto-Deploy Pipeline (Already Active)
- **Live Public API**: `https://edusync-backend-latest.onrender.com`
- **Health Endpoint**: `GET /api/health` (returns `{"status":"ok","service":"edusync-backend","version":"0.1.0"}`)
- **Database**: MongoDB Atlas Free M0 (`edusync_v4`, `0.0.0.0/0` allowlist active). **NEVER** commit `MONGODB_URI`, `JWT_SECRET`, or `RENDER_DEPLOY_HOOK` to git.
- **Auto CI/CD (`main` branch)**:
  - `.github/workflows/backend-docker.yml` triggers on any change under `backend/**`: runs `cargo check --all-targets`, `cargo test`, builds `backend/Dockerfile` (`rust:1-bookworm` → `debian:bookworm-slim`), pushes `ghcr.io/keerthan4531-a11y/edusync-backend:latest`, and triggers `RENDER_DEPLOY_HOOK` so Render auto-deploys on every push.
  - `.github/workflows/keep-alive.yml` pings `/api/health` every 12 minutes to keep Render Free Tier awake 24/7.
- **Local PC Note**: Rust/Cargo may not be installed on contributors' local Windows machines; always ensure code is clean and monitor GitHub Actions after pushing.

### Current Build Status
- **Phase 1 (COMPLETED & LIVE)**:
  - `backend/Cargo.toml`, `backend/Dockerfile`, `backend/render.yaml`, `backend/.env.example`
  - `config/` (`env.rs`, `mongo.rs`, `cors.rs`, `constants.rs`)
  - `core/` (`error.rs`, `response.rs`, `jwt.rs`, `password.rs`, `rbac.rs`, `pagination.rs`, `time.rs`)
  - `middleware/` (`auth_extractor.rs`, `role_guard.rs`)
  - `models/user.rs`, `repositories/user_repo.rs`, `services/auth_service.rs`
  - `routes/health.rs` (`/api/health`, `/api/ping`) & `routes/auth.rs` (`/api/auth/register`, `login`, `refresh`, `me`)
  - `jobs/seed_data.rs` (seeds `student@edusync.edu`, `faculty@edusync.edu`, `hod@edusync.edu`, `admin@edusync.edu` with password `EduSync@2026`)
- **Next Phases (Follow Section 3 & 4 Strictly)**:
  - **Phase 2**: Users, Server-Authoritative Gamification/XP/Coins/Streaks/Badges, Classrooms, Assignments, Mail, Notifications & Forum.
  - **Phase 3**: Faculty & HOD Portals (Classrooms, Materials, Grading, Attendance, Approvals, Curriculum, Resources, Licenses, Reports).
  - **Phase 4**: Stage 1–4 APIs (Piston code execution for Stage 2), AI Admin Config Sync, & WebSockets (`ws/`).
  - **Phase 5**: Connect Android (`:core:data` & `:core:ai`) to `https://edusync-backend-latest.onrender.com` while preserving offline-first `StateFlow` + `PersistenceCodec` and `app build.md` rules.

---

## 9. Master 100+ File Backend Checklist (`[x]` Done / `[ ]` Remaining)

> **MANDATORY AGENT INSTRUCTION — HOW TO FILL REMAINING FILES:**
> 1. **Mark Progress**: Whenever you create and wire any `[ ]` file below, you **MUST** change its `[ ]` to `[x]` in this file in the same commit.
> 2. **Follow the Exact Reference Pattern**:
>    - `models/<domain>.rs` → Serde + BSON structs & Request/Response DTOs (see `models/admin.rs` & `models/credits.rs`).
>    - `repositories/<domain>_repo.rs` → Pure MongoDB CRUD/indexes only, escaping any `$regex` input and using atomic `find_one_and_update` for balances/state (see `repositories/user_repo.rs`).
>    - `services/<domain>_service.rs` → Business rules, ownership & RBAC checks, calling `GamificationService::award(...)` for XP/coins (see `services/admin_service.rs` & `services/gamification_service.rs`).
>    - `routes/<domain>.rs` → Thin Axum handlers using `AuthUser` / `FacultyOnly` / `HodOnly` / `AiAdminOnly` + `ApiResponse::ok(...)`, registered in `routes/mod.rs` (see `routes/admin.rs`).
> 3. **Keep Files Lean**: 50–200 lines per file. Never merge multiple domains into one file.
> 4. **Security**: Never trust client-sent `user_id`, `role`, or `xp_delta`. Always derive `user_id` from `AuthUser` JWT claims.

### Progress Snapshot: **151 / 151 Files Completed (Extensible Enterprise Architecture)**

> **EXTENSIBILITY RULE FOR FUTURE APP FEATURES:**
> Whenever a new feature is added to `edusync-kotlin`, add a dedicated `models/<feature>.rs`, `repositories/<feature>_repo.rs`, `services/<feature>_service.rs`, `routes/<feature>.rs` quartet + register its toggle in `AppControlConfig` (`app_config`). Never bloat existing files.

#### A. Root & Build (`7 / 7`)
- [x] `backend/Cargo.toml`
- [x] `backend/Dockerfile`
- [x] `backend/render.yaml`
- [x] `backend/.env.example`
- [x] `backend/.gitignore`
- [x] `backend/src/main.rs`
- [x] `backend/src/state.rs`

#### B. Config Layer (`7 / 7`)
- [x] `backend/src/config/mod.rs`
- [x] `backend/src/config/env.rs`
- [x] `backend/src/config/mongo.rs`
- [x] `backend/src/config/cors.rs`
- [x] `backend/src/config/constants.rs`
- [x] `backend/src/config/redis.rs` *(Upstash Redis REST `/pipeline` client with graceful in-memory fallback)*
- [x] `backend/src/config/storage.rs` *(Cloudflare R2 / S3 SigV4 presigned URLs & MIME allowlist)*

#### C. Core & Security Layer (`12 / 12`)
- [x] `backend/src/core/mod.rs`
- [x] `backend/src/core/cache.rs` *(In-memory TTL cache for hot reads)*
- [x] `backend/src/core/error.rs`
- [x] `backend/src/core/response.rs`
- [x] `backend/src/core/jwt.rs` *(Includes unique `jti` + `token_version` for global session revocation)*
- [x] `backend/src/core/password.rs`
- [x] `backend/src/core/rbac.rs`
- [x] `backend/src/core/pagination.rs`
- [x] `backend/src/core/time.rs`
- [x] `backend/src/core/sanitizer.rs` *(HTML/Markdown/XSS & filename sanitizer)*
- [x] `backend/src/core/crypto.rs` *(HMAC signing for QR certificates & upload URLs)*
- [x] `backend/src/core/feature_flags.rs` *(Dynamic per-role & per-stage feature gating)*

#### D. Middleware Layer (`7 / 7`)
- [x] `backend/src/middleware/mod.rs`
- [x] `backend/src/middleware/auth_extractor.rs` *(Checks `revoked_tokens`, `is_active`, live role, and `token_version`)*
- [x] `backend/src/middleware/role_guard.rs`
- [x] `backend/src/middleware/rate_limiter.rs` *(Configurable per-IP Auth & API limits + `ConnectInfo`)*
- [x] `backend/src/middleware/request_logger.rs` *(Correlation `x-request-id`, latency & error tracing)*
- [x] `backend/src/middleware/audit_trail.rs` *(Async records Admin/HOD/Faculty mutations to `audit_logs`)*
- [x] `backend/src/middleware/maintenance_guard.rs` *(Blocks non-Admin writes during maintenance mode)*

#### E. Models / Schemas Layer (`22 / 22`)
- [x] `backend/src/models/mod.rs`
- [x] `backend/src/models/user.rs`
- [x] `backend/src/models/admin.rs`
- [x] `backend/src/models/credits.rs`
- [x] `backend/src/models/student.rs`
- [x] `backend/src/models/classroom.rs` *(Classroom, Invite, Announcement, Assignment, Submission, Material)*
- [x] `backend/src/models/faculty.rs` *(AttendanceSession, ScheduleSlot, PeriodLog, InternalMark, LeaveRequest, Community)*
- [x] `backend/src/models/hod.rs` *(HodApproval, HodCourse, SyllabusTopic, CalendarEvent, Resource, Maintenance, License, Report)*
- [x] `backend/src/models/stage1.rs` *(ReadingChallenge, ListeningItem, WritingEval, SpeakingEval, VocabSRS)*
- [x] `backend/src/models/stage2.rs` *(CodingChallenge, TestCase, QuestWorld, BugChallenge, CodeRunReq/Res, PairSession)*
- [x] `backend/src/models/stage3.rs` *(ProblemStatement, Project, ProjectFile, FileVersion, Group, JoinRequest, TeamMessage)*
- [x] `backend/src/models/stage4.rs` *(JobOpening, JobApplication, ResumeDraft, InterviewSession, Aptitude, Alumni, Portfolio)*
- [x] `backend/src/models/mail_notif.rs` *(MailItem, MailFolder, NotificationItem)*
- [x] `backend/src/models/forum.rs` *(ForumPost, ForumReply, Upvote)*
- [x] `backend/src/models/ai_admin.rs` *(AiTierConfig, AiRoutingRule, AiGuardrailPolicy, AiRouteAttempt)*
- [x] `backend/src/models/coding_shop.rs` *(ShopItem, UserInventory, StreakFreeze, PowerUp)*
- [x] `backend/src/models/certificates.rs` *(StageCertificate, VerificationToken, QrPayload)*
- [x] `backend/src/models/analytics.rs` *(DailyMetric, CohortHeatmap, StageFunnel, EngagementStats)*
- [x] `backend/src/models/audit_log.rs` *(AuditLogDoc, LoginHistoryDoc, SecurityAlertDoc)*
- [x] `backend/src/models/storage.rs` *(UploadedFileDoc, SignedUrlReq/Res)*
- [x] `backend/src/models/events.rs` *(CampusEvent, Hackathon, Registration, LeaderboardSnapshot)*
- [x] `backend/src/models/feedback.rs` *(CourseSurvey, Poll, PollVote)*

#### F. Repositories Layer (`28 / 28`)
- [x] `backend/src/repositories/mod.rs`
- [x] `backend/src/repositories/user_repo.rs`
- [x] `backend/src/repositories/credits_repo.rs`
- [x] `backend/src/repositories/student_repo.rs`
- [x] `backend/src/repositories/classroom_repo.rs`
- [x] `backend/src/repositories/assignment_repo.rs`
- [x] `backend/src/repositories/attendance_repo.rs`
- [x] `backend/src/repositories/faculty_repo.rs`
- [x] `backend/src/repositories/hod_approval_repo.rs`
- [x] `backend/src/repositories/hod_curriculum_repo.rs`
- [x] `backend/src/repositories/hod_resource_repo.rs`
- [x] `backend/src/repositories/stage1_repo.rs`
- [x] `backend/src/repositories/stage2_repo.rs`
- [x] `backend/src/repositories/stage3_repo.rs`
- [x] `backend/src/repositories/stage4_repo.rs`
- [x] `backend/src/repositories/mail_repo.rs`
- [x] `backend/src/repositories/notif_repo.rs`
- [x] `backend/src/repositories/forum_repo.rs`
- [x] `backend/src/repositories/ai_config_repo.rs`
- [x] `backend/src/repositories/telemetry_repo.rs`
- [x] `backend/src/repositories/shop_repo.rs`
- [x] `backend/src/repositories/certificate_repo.rs`
- [x] `backend/src/repositories/analytics_repo.rs`
- [x] `backend/src/repositories/audit_repo.rs`
- [x] `backend/src/repositories/token_repo.rs` *(Revoked JWT `jti` & hashed password-reset token store with TTL expiry)*
- [x] `backend/src/repositories/storage_repo.rs`
- [x] `backend/src/repositories/events_repo.rs`
- [x] `backend/src/repositories/feedback_repo.rs`

#### G. Services / Business Logic Layer (`26 / 26`)
- [x] `backend/src/services/mod.rs`
- [x] `backend/src/services/auth_service.rs`
- [x] `backend/src/services/admin_service.rs`
- [x] `backend/src/services/user_service.rs`
- [x] `backend/src/services/gamification_service.rs`
- [x] `backend/src/services/leaderboard_service.rs`
- [x] `backend/src/services/classroom_service.rs`
- [x] `backend/src/services/grading_service.rs`
- [x] `backend/src/services/attendance_service.rs`
- [x] `backend/src/services/hod_approval_service.rs`
- [x] `backend/src/services/hod_report_service.rs`
- [x] `backend/src/services/stage1_service.rs` *(Reading/Writing/Speaking + Vocab SRS)*
- [x] `backend/src/services/stage2_service.rs` *(Must use Piston API, never local shell)*
- [x] `backend/src/services/stage3_service.rs` *(Projects, file versions, group invites)*
- [x] `backend/src/services/stage4_service.rs` *(Jobs, resume scorer, mock interview, alumni)*
- [x] `backend/src/services/mail_service.rs`
- [x] `backend/src/services/notif_service.rs`
- [x] `backend/src/services/forum_service.rs`
- [x] `backend/src/services/ai_admin_service.rs` *(AI Admin config sync + telemetry; inference stays on client IP)*
- [x] `backend/src/services/shop_service.rs` *(Atomic coin purchase + inventory + streak freeze)*
- [x] `backend/src/services/certificate_service.rs` *(HMAC-signed verifiable stage certificates)*
- [x] `backend/src/services/analytics_service.rs` *(Department/Stage/Cohort aggregations)*
- [x] `backend/src/services/audit_service.rs` *(Security & admin audit trail)*
- [x] `backend/src/services/storage_service.rs` *(SigV4 R2/S3 presigned PUT/GET URLs & MIME validation)*
- [x] `backend/src/services/events_service.rs` *(Hackathons, campus calendar, registrations)*
- [x] `backend/src/services/feedback_service.rs` *(Course polls & faculty feedback)*

#### H. Routes / Controllers Layer (`31 / 31`)
- [x] `backend/src/routes/mod.rs`
- [x] `backend/src/routes/health.rs`
- [x] `backend/src/routes/auth.rs`
- [x] `backend/src/routes/admin.rs`
- [x] `backend/src/routes/users.rs`
- [x] `backend/src/routes/credits.rs`
- [x] `backend/src/routes/student.rs`
- [x] `backend/src/routes/classrooms.rs`
- [x] `backend/src/routes/mail.rs`
- [x] `backend/src/routes/notifications.rs`
- [x] `backend/src/routes/forum.rs`
- [x] `backend/src/routes/faculty_classrooms.rs`
- [x] `backend/src/routes/faculty_grading.rs`
- [x] `backend/src/routes/faculty_academics.rs`
- [x] `backend/src/routes/hod_dashboard.rs`
- [x] `backend/src/routes/hod_approvals.rs`
- [x] `backend/src/routes/hod_curriculum.rs`
- [x] `backend/src/routes/hod_resources.rs`
- [x] `backend/src/routes/hod_reports.rs`
- [x] `backend/src/routes/stage1.rs`
- [x] `backend/src/routes/stage2.rs`
- [x] `backend/src/routes/stage3.rs`
- [x] `backend/src/routes/stage4.rs`
- [x] `backend/src/routes/ai_admin.rs`
- [x] `backend/src/routes/shop.rs` *(`/api/shop/*`)*
- [x] `backend/src/routes/certificates.rs` *(`/api/certificates/*` + public verify endpoint)*
- [x] `backend/src/routes/analytics.rs` *(`/api/analytics/*`)*
- [x] `backend/src/routes/audit.rs` *(`/api/admin/audit-logs`, `/api/users/login-history`)*
- [x] `backend/src/routes/storage.rs` *(`/api/files/upload-url`, `/api/files/:id`)*
- [x] `backend/src/routes/events.rs` *(`/api/events/*`, `/api/hackathons/*`)*
- [x] `backend/src/routes/feedback.rs` *(`/api/feedback/*`, `/api/polls/*`)*

#### I. Real-Time WebSockets Layer (`6 / 6`)
- [x] `backend/src/ws/mod.rs`
- [x] `backend/src/ws/hub.rs`
- [x] `backend/src/ws/project_chat.rs` *(`/ws/projects/{project_id}` — member/staff gated, persists incoming chat frames)*
- [x] `backend/src/ws/challenges.rs` *(`/ws/challenges`)*
- [x] `backend/src/ws/notifications_ws.rs` *(`/ws/notifications`)*
- [x] `backend/src/ws/presence.rs` *(`/ws/presence` — live online teammates & typing indicators)*

#### J. Background Jobs & Seeders (`5 / 5`)
- [x] `backend/src/jobs/mod.rs`
- [x] `backend/src/jobs/seed_data.rs`
- [x] `backend/src/jobs/daily_reset.rs` *(Daily streak & challenge rollover)*
- [x] `backend/src/jobs/leaderboard_snapshot.rs` *(Periodic weekly/monthly leaderboard archive)*
- [x] `backend/src/jobs/cleanup.rs` *(Prune expired tokens & old telemetry to stay under 512MB)*

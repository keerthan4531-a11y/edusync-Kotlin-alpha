<div align="center">

<!-- Animated Wave Header -->
<img src="https://capsule-render.vercel.app/api?type=waving&color=0:0F172A,50:4F46E5,100:06B6D4&height=220&section=header&text=EduSync%20Kotlin&fontSize=56&fontColor=FFFFFF&animation=fadeIn&fontAlignY=38&desc=Native%20Android%20Campus%20%26%20AI%20Learning%20Platform&descAlignY=58&descSize=18" width="100%" />

<!-- Animated Typing Tagline -->
<a href="https://github.com/keerthan4531-a11y/edusync-Kotlin-alpha">
  <img src="https://readme-typing-svg.demolab.com?font=Inter&weight=700&size=20&duration=2800&pause=1000&color=38BDF8&center=true&vCenter=true&width=720&lines=Liquid+Glass+AGSL+Refraction+%2B+High-End+Neumorphism;4-Stage+Gamified+Student+Learning+Ecosystem;Full+Faculty+%26+HOD+Academic+Management+Portals;5-Tier+Resilient+AI+Gateway+%2B+Standalone+Image+Gen" alt="Typing SVG" />
</a>

<br/>

<!-- Animated / Dynamic Tech Badges -->
<p>
  <img src="https://img.shields.io/badge/Kotlin-2.0%2B-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white" />
  <img src="https://img.shields.io/badge/Android-API%2026%E2%80%9335-3DDC84?style=for-the-badge&logo=android&logoColor=white" />
  <img src="https://img.shields.io/badge/UI-Liquid%20Glass%20%2B%20Neumorphism-0EA5E9?style=for-the-badge" />
  <img src="https://img.shields.io/badge/AI-5--Tier%20Gateway-EC4899?style=for-the-badge" />
  <img src="https://img.shields.io/badge/Architecture-Multi--Module%20Clean-10B981?style=for-the-badge" />
</p>

</div>

---

## ✨ Highlights

**EduSync Kotlin** is a pure-native Android rewrite built with **Kotlin**, **XML Views**, **AGSL Liquid Glass** (Dark Mode), and **#E0E5EC Soft-Shadow Neumorphism** (Light Mode).

- **Dual Adaptive Design Engine**
  - **Dark Mode:** AMOLED obsidian canvas (`#000000`) with live `RenderNode` backdrop sampling, 24dp AGSL edge refraction, 7-band chromatic dispersion, 45° additive specular rims, and scroll-morphing `NavLens` pill navigation.
  - **Light Mode:** High-end `#E0E5EC` soft-shadow Neumorphism with recessed `bg_neu_inset` rows, crisp vector/3D icons, and adaptive status bars.
  - **Scroll-Aware Floating Navbar:** Automatically glides down to hide on downward scroll and springs back up on upward scroll.

---

## 🧭 Multi-Role Portals

<table>
  <tr>
    <td width="33%" valign="top">
      <h3>🎓 Student Portal</h3>
      <ul>
        <li><b>Home Hub:</b> Time-aware greeting, XP/Points cards, Promo Slider, Quick Launch strip, Daily Challenges, Weekly Goal, Badges &amp; Leaderboard.</li>
        <li><b>Stages 1–4:</b>
          <ul>
            <li><b>Stage 1:</b> Reading, Listening, Writing (AI Image Gen), Speaking &amp; AI Convo.</li>
            <li><b>Stage 2:</b> Coding Arena, Code Quest, Bug Hunter, Code Battle, Boss Battle, Playground &amp; Code Coach.</li>
            <li><b>Stage 3:</b> My Projects IDE, Repos Explorer, Teams, Team Chat, Problem Briefs &amp; AI Code Review.</li>
            <li><b>Stage 4:</b> Job Portal, Mock Interview, Live Portfolio, Resume Builder/Scorer, Job Matcher &amp; Alumni.</li>
          </ul>
        </li>
        <li><b>Classrooms, Mail &amp; Profile:</b> Join codes, stream/classwork, inbox, and structured Academic Identity profile.</li>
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

## 🏗️ Project Structure

```text
edusync-kotlin/
├── app/                   # MainActivity, Login, Role Routing, Scroll-Hide Liquid Nav
├── core/
│   ├── ai/                # MultiTierAiGateway, OpenAiHttpClient, Image Generation
│   ├── data/              # Session, Student, Faculty, HOD & Stage Repositories
│   ├── designsystem/      # GlassSource, GlassView (AGSL), NavLens, Motion, Neumorphism
│   └── model/             # Domain Models & Enums
└── feature/
    ├── student/           # Home, Stages Timeline, Classrooms, Mail, Notifications, Profile
    ├── stage1/            # Communication & Soft Skills
    ├── stage2/            # Coding & DSA Arena
    ├── stage3/            # Real-World Projects & Teams
    ├── stage4/            # Career & Placement (with custom AI-generated 3D icons)
    ├── faculty/           # Faculty Portal
    └── hod/               # HOD Portal
```

---

## 🚀 Build & Run

```bash
# Clone the repository
git clone https://github.com/keerthan4531-a11y/edusync-Kotlin-alpha.git
cd edusync-Kotlin-alpha

# Build & install Debug APK onto a connected Android device
./gradlew :app:installDebug
```

---

<div align="center">
  <img src="https://capsule-render.vercel.app/api?type=waving&color=0:06B6D4,50:4F46E5,100:0F172A&height=110&section=footer" width="100%" />
</div>

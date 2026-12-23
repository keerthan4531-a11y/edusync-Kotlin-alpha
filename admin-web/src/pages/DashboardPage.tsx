import { useEffect, useState, type FormEvent } from "react";
import {
  adjustCredits,
  clearSession,
  createUser,
  fetchAppConfig,
  fetchStats,
  fetchUsers,
  resetUserPassword,
  setUserActive,
  updateAppConfig,
} from "../api/client";
import { AiAdminPanel } from "../components/AiAdminPanel";
import { AnalyticsPanel } from "../components/AnalyticsPanel";
import { AuditLogsPanel } from "../components/AuditLogsPanel";
import { BulkImportModal } from "../components/BulkImportModal";
import { ShopCertAdminPanel } from "../components/ShopCertAdminPanel";
import type {
  AdminStats,
  AdminUserItem,
  AppControlConfig,
  UserRole,
  UserSession,
} from "../types/admin";

interface Props {
  admin: UserSession;
  onLogout: () => void;
}

export function DashboardPage({ admin, onLogout }: Props) {
  const [tab, setTab] = useState<"users" | "app" | "ai" | "shop" | "analytics" | "audit">("users");
  const [showBulkImport, setShowBulkImport] = useState(false);
  const [stats, setStats] = useState<AdminStats | null>(null);
  const [users, setUsers] = useState<AdminUserItem[]>([]);
  const [roleFilter, setRoleFilter] = useState<UserRole | "">("");
  const [search, setSearch] = useState("");
  const [loading, setLoading] = useState(false);
  const [toast, setToast] = useState<string>("");

  // Create User Modal
  const [showCreate, setShowCreate] = useState(false);
  const [newName, setNewName] = useState("");
  const [newEmail, setNewEmail] = useState("");
  const [newPassword, setNewPassword] = useState("");
  const [newRole, setNewRole] = useState<UserRole>("STUDENT");
  const [newDept, setNewDept] = useState("Computer Science");

  // Reset Password Modal
  const [resetTarget, setResetTarget] = useState<AdminUserItem | null>(null);
  const [resetPwd, setResetPwd] = useState("");
  const [showResetPwd, setShowResetPwd] = useState(false);
  const [resettingPwd, setResettingPwd] = useState(false);
  const [showNewPwd, setShowNewPwd] = useState(false);

  function generateStrongPassword(): string {
    const chars = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789!@#$%";
    const buf = new Uint32Array(12);
    crypto.getRandomValues(buf);
    return Array.from(buf, (n) => chars[n % chars.length]).join("");
  }

  async function copyPassword(value: string) {
    if (!value) return;
    try {
      await navigator.clipboard.writeText(value);
      notify("Password copied to clipboard");
    } catch {
      notify("Could not copy automatically — please select & copy");
    }
  }

  // Adjust Credits Modal
  const [creditTarget, setCreditTarget] = useState<AdminUserItem | null>(null);
  const [xpDelta, setXpDelta] = useState("100");
  const [coinsDelta, setCoinsDelta] = useState("50");
  const [creditReason, setCreditReason] = useState("Admin bonus");

  // Kotlin App Remote Config
  const [appCfg, setAppCfg] = useState<AppControlConfig | null>(null);
  const [savingCfg, setSavingCfg] = useState(false);

  function notify(msg: string) {
    setToast(msg);
    setTimeout(() => setToast(""), 3500);
  }

  async function loadAll() {
    setLoading(true);
    try {
      const [s, u, cfg] = await Promise.all([
        fetchStats(),
        fetchUsers({ role: roleFilter, q: search, page: 1, limit: 50 }),
        fetchAppConfig(),
      ]);
      setStats(s);
      setUsers(u.items);
      setAppCfg(cfg);
    } catch (err) {
      notify(err instanceof Error ? err.message : "Failed to load data");
    } finally {
      setLoading(false);
    }
  }

  useEffect(() => {
    void loadAll();
  }, [roleFilter]);

  async function handleCreateUser(e: FormEvent) {
    e.preventDefault();
    try {
      await createUser({
        name: newName,
        email: newEmail,
        password: newPassword,
        role: newRole,
        department_name: newDept,
      });
      setShowCreate(false);
      setNewName("");
      setNewEmail("");
      setNewPassword("");
      notify("Account created successfully");
      await loadAll();
    } catch (err) {
      notify(err instanceof Error ? err.message : "Create failed");
    }
  }

  async function handleToggleActive(u: AdminUserItem) {
    try {
      await setUserActive(u.id, !u.is_active);
      notify(`${u.name} is now ${!u.is_active ? "Active" : "Deactivated"}`);
      await loadAll();
    } catch (err) {
      notify(err instanceof Error ? err.message : "Update failed");
    }
  }

  async function handleResetPassword(e: FormEvent) {
    e.preventDefault();
    if (!resetTarget) return;
    if (resetPwd.trim().length < 6) {
      notify("Password must be at least 6 characters");
      return;
    }
    setResettingPwd(true);
    try {
      await resetUserPassword(resetTarget.id, resetPwd.trim());
      const targetName = resetTarget.name;
      setResetTarget(null);
      setResetPwd("");
      setShowResetPwd(false);
      notify(`Password updated for ${targetName}`);
    } catch (err) {
      notify(err instanceof Error ? err.message : "Reset failed");
    } finally {
      setResettingPwd(false);
    }
  }

  async function handleAdjustCredits(e: FormEvent) {
    e.preventDefault();
    if (!creditTarget) return;
    try {
      await adjustCredits({
        user_id: creditTarget.id,
        xp_delta: Number(xpDelta) || 0,
        coins_delta: Number(coinsDelta) || 0,
        reason: creditReason,
      });
      setCreditTarget(null);
      notify("XP & Coins updated");
      await loadAll();
    } catch (err) {
      notify(err instanceof Error ? err.message : "Adjust failed");
    }
  }

  async function handleSaveAppConfig(e: FormEvent) {
    e.preventDefault();
    if (!appCfg) return;
    setSavingCfg(true);
    try {
      const updated = await updateAppConfig(appCfg);
      setAppCfg(updated);
      notify("Kotlin App Remote Config saved live!");
    } catch (err) {
      notify(err instanceof Error ? err.message : "Save failed");
    } finally {
      setSavingCfg(false);
    }
  }

  function roleBadgeClass(role: UserRole) {
    if (role === "STUDENT") return "badge badge-student";
    if (role === "FACULTY") return "badge badge-faculty";
    if (role === "HOD") return "badge badge-hod";
    return "badge badge-admin";
  }

  return (
    <div style={{ maxWidth: 1180, margin: "0 auto", padding: "24px 16px 60px" }}>
      {/* Header */}
      <div
        style={{
          display: "flex",
          flexWrap: "wrap",
          gap: 12,
          justifyContent: "space-between",
          alignItems: "center",
          marginBottom: 22,
        }}
      >
        <div>
          <div style={{ fontSize: 12, color: "#60a5fa", fontWeight: 700, letterSpacing: "0.08em" }}>
            EDUSYNC ADMIN CONTROL
          </div>
          <h1 style={{ margin: "4px 0 0", fontSize: 24 }}>Welcome, {admin.name}</h1>
        </div>
        <div style={{ display: "flex", gap: 10 }}>
          <button className="btn" onClick={() => setShowBulkImport(true)}>
            Bulk CSV Import
          </button>
          <button className="btn btn-primary" onClick={() => setShowCreate(true)}>
            + Create ID
          </button>
          <button
            className="btn"
            onClick={() => {
              clearSession();
              onLogout();
            }}
          >
            Sign Out
          </button>
        </div>
      </div>

      {toast && (
        <div
          className="card"
          style={{
            marginBottom: 16,
            padding: "12px 16px",
            borderColor: "rgba(59,130,246,0.5)",
            background: "rgba(59,130,246,0.16)",
          }}
        >
          {toast}
        </div>
      )}

      {/* Stats */}
      {stats && (
        <div
          style={{
            display: "grid",
            gridTemplateColumns: "repeat(auto-fit, minmax(160px, 1fr))",
            gap: 12,
            marginBottom: 22,
          }}
        >
          {[
            ["Total Users", stats.total_users],
            ["Active Users", stats.active_users],
            ["Students", stats.students],
            ["Faculty", stats.faculty],
            ["HODs", stats.hods],
          ].map(([label, val]) => (
            <div className="card" key={String(label)}>
              <div style={{ fontSize: 12, color: "var(--muted)" }}>{label}</div>
              <div style={{ fontSize: 28, fontWeight: 800, marginTop: 4 }}>{val}</div>
            </div>
          ))}
        </div>
      )}

      {/* Navigation Tabs */}
      <div style={{ display: "flex", gap: 10, marginBottom: 16 }}>
        <button
          className={`btn ${tab === "users" ? "btn-primary" : ""}`}
          onClick={() => setTab("users")}
        >
          Users & IDs ({users.length})
        </button>
        <button
          className={`btn ${tab === "app" ? "btn-primary" : ""}`}
          onClick={() => setTab("app")}
        >
          Kotlin App Remote Control
        </button>
        <button
          className={`btn ${tab === "ai" ? "btn-primary" : ""}`}
          onClick={() => setTab("ai")}
        >
          AI Tiers & Guardrails
        </button>
        <button
          className={`btn ${tab === "shop" ? "btn-primary" : ""}`}
          onClick={() => setTab("shop")}
        >
          Shop & Certificates
        </button>
        <button
          className={`btn ${tab === "analytics" ? "btn-primary" : ""}`}
          onClick={() => setTab("analytics")}
        >
          Campus Analytics
        </button>
        <button
          className={`btn ${tab === "audit" ? "btn-primary" : ""}`}
          onClick={() => setTab("audit")}
        >
          Audit Logs
        </button>
      </div>

      {/* Tab 1: Users */}
      {tab === "users" && (
        <div className="card">
          <div style={{ display: "flex", flexWrap: "wrap", gap: 10, marginBottom: 16 }}>
            <select
              className="select"
              style={{ maxWidth: 180 }}
              value={roleFilter}
              onChange={(e) => setRoleFilter(e.target.value as UserRole | "")}
            >
              <option value="">All Roles</option>
              <option value="STUDENT">Students</option>
              <option value="FACULTY">Faculty</option>
              <option value="HOD">HODs</option>
              <option value="AI_ADMIN">Admins</option>
            </select>

            <input
              className="input"
              style={{ maxWidth: 300 }}
              placeholder="Search name or email..."
              value={search}
              onChange={(e) => setSearch(e.target.value)}
            />
            <button className="btn" onClick={() => void loadAll()} disabled={loading}>
              {loading ? "Loading..." : "Search / Refresh"}
            </button>
          </div>

          <div className="table-wrap">
            <table>
              <thead>
                <tr>
                  <th>Name</th>
                  <th>Email</th>
                  <th>Role</th>
                  <th>Department</th>
                  <th>XP / Coins</th>
                  <th>Status</th>
                  <th>Actions</th>
                </tr>
              </thead>
              <tbody>
                {users.map((u) => (
                  <tr key={u.id}>
                    <td style={{ fontWeight: 600 }}>{u.name}</td>
                    <td style={{ color: "var(--muted)" }}>{u.email}</td>
                    <td>
                      <span className={roleBadgeClass(u.role)}>{u.role}</span>
                    </td>
                    <td>{u.department_name}</td>
                    <td>
                      Lv.{u.level} • {u.xp} XP • {u.coins}c
                    </td>
                    <td>
                      <span style={{ color: u.is_active ? "#34d399" : "#f87171", fontWeight: 600 }}>
                        {u.is_active ? "Active" : "Disabled"}
                      </span>
                    </td>
                    <td>
                      <div style={{ display: "flex", gap: 6, flexWrap: "wrap" }}>
                        <button
                          className={`btn ${u.is_active ? "btn-danger" : "btn-success"}`}
                          onClick={() => void handleToggleActive(u)}
                        >
                          {u.is_active ? "Disable" : "Enable"}
                        </button>
                        <button className="btn" onClick={() => setResetTarget(u)}>
                          Reset Pwd
                        </button>
                        {u.role === "STUDENT" && (
                          <button className="btn" onClick={() => setCreditTarget(u)}>
                            XP/Coins
                          </button>
                        )}
                      </div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </div>
      )}

      {/* Tab 2: Kotlin App Remote Control */}
      {tab === "app" && appCfg && (
        <form className="card" onSubmit={handleSaveAppConfig} style={{ display: "grid", gap: 16 }}>
          <div>
            <h2 style={{ margin: "0 0 4px", fontSize: 18 }}>Live Kotlin App Control</h2>
            <p style={{ margin: 0, color: "var(--muted)", fontSize: 13 }}>
              Changes saved here are served via <code>GET /api/app-config</code> to control the Android app.
            </p>
          </div>

          <label style={{ display: "flex", alignItems: "center", gap: 10, cursor: "pointer" }}>
            <input
              type="checkbox"
              checked={appCfg.maintenance_mode}
              onChange={(e) => setAppCfg({ ...appCfg, maintenance_mode: e.target.checked })}
            />
            <span>
              <strong>Maintenance Mode</strong> (Locks Android app with notice)
            </span>
          </label>

          <div>
            <label style={{ display: "block", fontSize: 12, color: "var(--muted)", marginBottom: 6 }}>
              Maintenance Message
            </label>
            <input
              className="input"
              value={appCfg.maintenance_message}
              onChange={(e) => setAppCfg({ ...appCfg, maintenance_message: e.target.value })}
              placeholder="e.g., Scheduled maintenance until 11 PM IST"
            />
          </div>

          <div>
            <label style={{ display: "block", fontSize: 12, color: "var(--muted)", marginBottom: 6 }}>
              Global Announcement Banner (shown in Kotlin app)
            </label>
            <input
              className="input"
              value={appCfg.global_announcement}
              onChange={(e) => setAppCfg({ ...appCfg, global_announcement: e.target.value })}
            />
          </div>

          <div style={{ display: "grid", gap: 10 }}>
            <label style={{ display: "flex", alignItems: "center", gap: 10 }}>
              <input
                type="checkbox"
                checked={appCfg.allow_student_registration}
                onChange={(e) =>
                  setAppCfg({ ...appCfg, allow_student_registration: e.target.checked })
                }
              />
              <span>Allow Student Self-Registration in Android App</span>
            </label>
            <label style={{ display: "flex", alignItems: "center", gap: 10 }}>
              <input
                type="checkbox"
                checked={appCfg.stage2_enabled}
                onChange={(e) => setAppCfg({ ...appCfg, stage2_enabled: e.target.checked })}
              />
              <span>Enable Stage 2 (Coding Arena)</span>
            </label>
            <label style={{ display: "flex", alignItems: "center", gap: 10 }}>
              <input
                type="checkbox"
                checked={appCfg.stage3_enabled}
                onChange={(e) => setAppCfg({ ...appCfg, stage3_enabled: e.target.checked })}
              />
              <span>Enable Stage 3 (Team Projects)</span>
            </label>
            <label style={{ display: "flex", alignItems: "center", gap: 10 }}>
              <input
                type="checkbox"
                checked={appCfg.stage4_enabled}
                onChange={(e) => setAppCfg({ ...appCfg, stage4_enabled: e.target.checked })}
              />
              <span>Enable Stage 4 (Career & Jobs)</span>
            </label>
          </div>

          <div>
            <button className="btn btn-primary" type="submit" disabled={savingCfg}>
              {savingCfg ? "Saving..." : "Save & Push to Kotlin App"}
            </button>
          </div>
        </form>
      )}

      {tab === "ai" && <AiAdminPanel onNotify={notify} />}

      {tab === "shop" && <ShopCertAdminPanel onNotify={notify} />}

      {tab === "analytics" && <AnalyticsPanel onNotify={notify} />}

      {tab === "audit" && <AuditLogsPanel onNotify={notify} />}

      {showBulkImport && (
        <BulkImportModal
          onClose={() => setShowBulkImport(false)}
          onSuccess={(msg) => {
            notify(msg);
            void loadAll();
          }}
        />
      )}

      {/* Modal: Create User */}
      {showCreate && (
        <div className="modal-backdrop">
          <form className="modal" onSubmit={handleCreateUser} style={{ display: "grid", gap: 12 }}>
            <h3 style={{ margin: 0 }}>Create New Account</h3>
            <input
              className="input"
              placeholder="Full Name"
              value={newName}
              onChange={(e) => setNewName(e.target.value)}
              required
            />
            <input
              className="input"
              type="email"
              placeholder="Institutional Email"
              value={newEmail}
              onChange={(e) => setNewEmail(e.target.value)}
              required
            />
            <div className="input-row">
              <input
                className="input"
                type={showNewPwd ? "text" : "password"}
                placeholder="Password (min 6 chars)"
                value={newPassword}
                onChange={(e) => setNewPassword(e.target.value)}
                required
                minLength={6}
              />
              <button
                type="button"
                className="btn"
                onClick={() => setShowNewPwd((v) => !v)}
              >
                {showNewPwd ? "Hide" : "Show"}
              </button>
              <button
                type="button"
                className="btn"
                onClick={() => {
                  const pwd = generateStrongPassword();
                  setNewPassword(pwd);
                  setShowNewPwd(true);
                }}
              >
                Gen
              </button>
              <button
                type="button"
                className="btn"
                disabled={!newPassword}
                onClick={() => void copyPassword(newPassword)}
              >
                Copy
              </button>
            </div>
            <select
              className="select"
              value={newRole}
              onChange={(e) => setNewRole(e.target.value as UserRole)}
            >
              <option value="STUDENT">Student</option>
              <option value="FACULTY">Faculty</option>
              <option value="HOD">HOD</option>
              <option value="AI_ADMIN">Admin</option>
            </select>
            <input
              className="input"
              placeholder="Department"
              value={newDept}
              onChange={(e) => setNewDept(e.target.value)}
              required
            />
            <div style={{ display: "flex", gap: 10, justifyContent: "flex-end", marginTop: 6 }}>
              <button type="button" className="btn" onClick={() => setShowCreate(false)}>
                Cancel
              </button>
              <button type="submit" className="btn btn-primary">
                Create Account
              </button>
            </div>
          </form>
        </div>
      )}

      {/* Modal: Reset Password */}
      {resetTarget && (
        <div className="modal-backdrop">
          <form className="modal" onSubmit={handleResetPassword} style={{ display: "grid", gap: 12 }}>
            <div>
              <h3 style={{ margin: 0 }}>Reset Password: {resetTarget.name}</h3>
              <p style={{ margin: "6px 0 0", fontSize: 12, color: "var(--muted)" }}>
                Users cannot change their own passwords — updating here takes effect immediately.
              </p>
            </div>
            <div style={{ fontSize: 12, color: "var(--muted)" }}>
              Account: <strong style={{ color: "var(--text)" }}>{resetTarget.email}</strong>
            </div>
            <div className="input-row">
              <input
                className="input"
                type={showResetPwd ? "text" : "password"}
                placeholder="New password (min 6 chars)"
                value={resetPwd}
                onChange={(e) => setResetPwd(e.target.value)}
                required
                minLength={6}
                autoFocus
              />
              <button
                type="button"
                className="btn"
                onClick={() => setShowResetPwd((v) => !v)}
              >
                {showResetPwd ? "Hide" : "Show"}
              </button>
              <button
                type="button"
                className="btn"
                onClick={() => {
                  const pwd = generateStrongPassword();
                  setResetPwd(pwd);
                  setShowResetPwd(true);
                }}
              >
                Gen
              </button>
              <button
                type="button"
                className="btn"
                disabled={!resetPwd}
                onClick={() => void copyPassword(resetPwd)}
              >
                Copy
              </button>
            </div>
            <div style={{ display: "flex", gap: 10, justifyContent: "flex-end", marginTop: 4 }}>
              <button
                type="button"
                className="btn"
                onClick={() => {
                  setResetTarget(null);
                  setResetPwd("");
                  setShowResetPwd(false);
                }}
              >
                Cancel
              </button>
              <button
                type="submit"
                className="btn btn-primary"
                disabled={resettingPwd || resetPwd.trim().length < 6}
              >
                {resettingPwd ? "Updating..." : "Reset Password"}
              </button>
            </div>
          </form>
        </div>
      )}

      {/* Modal: Adjust XP/Coins */}
      {creditTarget && (
        <div className="modal-backdrop">
          <form className="modal" onSubmit={handleAdjustCredits} style={{ display: "grid", gap: 12 }}>
            <h3 style={{ margin: 0 }}>Adjust XP & Coins: {creditTarget.name}</h3>
            <input
              className="input"
              type="number"
              placeholder="XP Delta (e.g. 100 or -50)"
              value={xpDelta}
              onChange={(e) => setXpDelta(e.target.value)}
            />
            <input
              className="input"
              type="number"
              placeholder="Coins Delta (e.g. 50)"
              value={coinsDelta}
              onChange={(e) => setCoinsDelta(e.target.value)}
            />
            <input
              className="input"
              placeholder="Reason"
              value={creditReason}
              onChange={(e) => setCreditReason(e.target.value)}
              required
            />
            <div style={{ display: "flex", gap: 10, justifyContent: "flex-end" }}>
              <button type="button" className="btn" onClick={() => setCreditTarget(null)}>
                Cancel
              </button>
              <button type="submit" className="btn btn-primary">
                Apply Adjustment
              </button>
            </div>
          </form>
        </div>
      )}
    </div>
  );
}

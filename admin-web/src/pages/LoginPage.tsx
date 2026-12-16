import { useState, type FormEvent } from "react";
import { loginAdmin } from "../api/client";
import type { UserSession } from "../types/admin";

interface Props {
  onSuccess: (admin: UserSession) => void;
}

export function LoginPage({ onSuccess }: Props) {
  const [email, setEmail] = useState("admin@edusync.edu");
  const [password, setPassword] = useState("");
  const [error, setError] = useState("");
  const [loading, setLoading] = useState(false);

  async function handleSubmit(e: FormEvent) {
    e.preventDefault();
    setError("");
    setLoading(true);
    try {
      const admin = await loginAdmin(email.trim(), password);
      onSuccess(admin);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Login failed");
    } finally {
      setLoading(false);
    }
  }

  return (
    <div
      style={{
        minHeight: "100vh",
        display: "flex",
        alignItems: "center",
        justifyContent: "center",
        padding: 20,
      }}
    >
      <form className="card" style={{ width: "100%", maxWidth: 400 }} onSubmit={handleSubmit}>
        <div style={{ marginBottom: 20 }}>
          <div style={{ fontSize: 12, color: "#60a5fa", fontWeight: 700, letterSpacing: "0.08em" }}>
            EDUSYNC COMMAND CENTER
          </div>
          <h1 style={{ margin: "6px 0 4px", fontSize: 24 }}>Admin Portal Sign In</h1>
          <p style={{ margin: 0, color: "var(--muted)", fontSize: 13 }}>
            Manage Student, Faculty, HOD accounts & live Kotlin app controls.
          </p>
        </div>

        <div style={{ display: "grid", gap: 14 }}>
          <div>
            <label style={{ display: "block", fontSize: 12, color: "var(--muted)", marginBottom: 6 }}>
              Admin Email
            </label>
            <input
              className="input"
              type="email"
              value={email}
              onChange={(e) => setEmail(e.target.value)}
              required
            />
          </div>

          <div>
            <label style={{ display: "block", fontSize: 12, color: "var(--muted)", marginBottom: 6 }}>
              Password
            </label>
            <input
              className="input"
              type="password"
              value={password}
              onChange={(e) => setPassword(e.target.value)}
              placeholder="Enter admin password"
              required
            />
          </div>

          {error && (
            <div
              style={{
                padding: "10px 12px",
                borderRadius: 10,
                background: "rgba(239,68,68,0.14)",
                border: "1px solid rgba(239,68,68,0.3)",
                color: "#fca5a5",
                fontSize: 13,
              }}
            >
              {error}
            </div>
          )}

          <button className="btn btn-primary" type="submit" disabled={loading} style={{ padding: 12 }}>
            {loading ? "Signing in..." : "Sign In to Admin Portal"}
          </button>
        </div>
      </form>
    </div>
  );
}

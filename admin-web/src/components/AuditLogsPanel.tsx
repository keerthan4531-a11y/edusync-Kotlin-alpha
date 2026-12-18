import { useEffect, useState } from "react";
import { fetchAuditLogs } from "../api/client";
import type { AuditLogItem } from "../types/admin";

interface Props {
  onNotify: (msg: string) => void;
}

export function AuditLogsPanel({ onNotify }: Props) {
  const [logs, setLogs] = useState<AuditLogItem[]>([]);
  const [loading, setLoading] = useState(false);

  async function loadLogs() {
    setLoading(true);
    try {
      const items = await fetchAuditLogs(100);
      setLogs(items);
    } catch (err) {
      onNotify(err instanceof Error ? err.message : "Failed to load audit logs");
    } finally {
      setLoading(false);
    }
  }

  useEffect(() => {
    void loadLogs();
  }, []);

  return (
    <div className="card">
      <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: 12 }}>
        <h3 style={{ margin: 0 }}>Security &amp; Admin Audit Logs</h3>
        <button className="btn" onClick={loadLogs} disabled={loading}>
          {loading ? "Refreshing..." : "Refresh"}
        </button>
      </div>
      <div style={{ overflowX: "auto" }}>
        <table style={{ width: "100%", borderCollapse: "collapse", fontSize: 13.5 }}>
          <thead>
            <tr style={{ textAlign: "left", color: "var(--muted)", borderBottom: "1px solid var(--border)" }}>
              <th style={{ padding: 8 }}>Timestamp</th>
              <th style={{ padding: 8 }}>Actor Role</th>
              <th style={{ padding: 8 }}>Action</th>
              <th style={{ padding: 8 }}>Target</th>
              <th style={{ padding: 8 }}>Detail</th>
            </tr>
          </thead>
          <tbody>
            {logs.map((log) => (
              <tr key={log._id} style={{ borderBottom: "1px solid var(--border)" }}>
                <td style={{ padding: 8, whiteSpace: "nowrap" }}>
                  {log.created_at.slice(0, 19).replace("T", " ")}
                </td>
                <td style={{ padding: 8 }}>{log.actor_role}</td>
                <td style={{ padding: 8, fontWeight: 600 }}>{log.action}</td>
                <td style={{ padding: 8 }}><code>{log.target_id || "-"}</code></td>
                <td style={{ padding: 8 }}>{log.detail}</td>
              </tr>
            ))}
            {logs.length === 0 && (
              <tr>
                <td colSpan={5} style={{ padding: 14, color: "var(--muted)" }}>
                  No audit events recorded yet.
                </td>
              </tr>
            )}
          </tbody>
        </table>
      </div>
    </div>
  );
}

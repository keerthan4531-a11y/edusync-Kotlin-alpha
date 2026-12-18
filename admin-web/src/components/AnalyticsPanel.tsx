import { useEffect, useState } from "react";
import { fetchAnalyticsOverview } from "../api/client";
import type { CampusAnalyticsOverview } from "../types/admin";

interface Props {
  onNotify: (msg: string) => void;
}

export function AnalyticsPanel({ onNotify }: Props) {
  const [data, setData] = useState<CampusAnalyticsOverview | null>(null);

  async function load() {
    try {
      setData(await fetchAnalyticsOverview());
    } catch (err) {
      onNotify(err instanceof Error ? err.message : "Failed to load analytics");
    }
  }

  useEffect(() => {
    void load();
  }, []);

  function exportCsv() {
    if (!data) return;
    const rows = [
      ["Metric", "Value"],
      ["Total Users", String(data.total_users)],
      ["Active Users", String(data.active_users)],
      ["Classrooms", String(data.total_classrooms)],
      ["Submissions", String(data.total_submissions)],
      ["Certificates", String(data.total_certificates)],
      ["AI Calls", String(data.total_ai_calls)],
      ["Stage 1 Unlocked", String(data.funnel.stage1_unlocked)],
      ["Stage 2 Unlocked", String(data.funnel.stage2_unlocked)],
      ["Stage 3 Unlocked", String(data.funnel.stage3_unlocked)],
      ["Stage 4 Unlocked", String(data.funnel.stage4_unlocked)],
    ];
    const csv = rows.map((r) => r.join(",")).join("\n");
    const blob = new Blob([csv], { type: "text/csv" });
    const url = URL.createObjectURL(blob);
    const a = document.createElement("a");
    a.href = url;
    a.download = "edusync_campus_analytics.csv";
    a.click();
    URL.revokeObjectURL(url);
  }

  if (!data) {
    return <div className="card">Loading campus analytics...</div>;
  }

  const maxFunnel = Math.max(data.funnel.stage1_unlocked, 1);

  return (
    <div style={{ display: "grid", gap: 16 }}>
      <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center" }}>
        <h3 style={{ margin: 0 }}>Campus Analytics &amp; Stage Funnel</h3>
        <div style={{ display: "flex", gap: 8 }}>
          <button className="btn" onClick={load}>Refresh</button>
          <button className="btn btn-primary" onClick={exportCsv}>Export CSV</button>
        </div>
      </div>

      <div style={{ display: "grid", gridTemplateColumns: "repeat(auto-fit, minmax(160px, 1fr))", gap: 12 }}>
        {[
          ["Classrooms", data.total_classrooms],
          ["Submissions", data.total_submissions],
          ["Certificates", data.total_certificates],
          ["AI Calls", data.total_ai_calls],
        ].map(([label, val]) => (
          <div className="card" key={String(label)}>
            <div style={{ fontSize: 12, color: "var(--muted)" }}>{label}</div>
            <div style={{ fontSize: 26, fontWeight: 800, marginTop: 4 }}>{val}</div>
          </div>
        ))}
      </div>

      <div className="card" style={{ display: "grid", gap: 12 }}>
        <h4 style={{ margin: 0 }}>Student Stage Progression Funnel</h4>
        {[
          ["Stage 1 • Communication (0+ XP)", data.funnel.stage1_unlocked],
          ["Stage 2 • Coding & DSA (1000+ XP)", data.funnel.stage2_unlocked],
          ["Stage 3 • Team Projects (3000+ XP)", data.funnel.stage3_unlocked],
          ["Stage 4 • Career & Placement (6000+ XP)", data.funnel.stage4_unlocked],
        ].map(([label, count]) => {
          const pct = Math.round((Number(count) / maxFunnel) * 100);
          return (
            <div key={String(label)} style={{ display: "grid", gap: 4 }}>
              <div style={{ display: "flex", justifyContent: "space-between", fontSize: 13 }}>
                <span>{label}</span>
                <strong>{count} students ({pct}%)</strong>
              </div>
              <div style={{ height: 10, borderRadius: 6, background: "rgba(255,255,255,0.08)", overflow: "hidden" }}>
                <div style={{ width: `${pct}%`, height: "100%", background: "#3b82f6" }} />
              </div>
            </div>
          );
        })}
      </div>
    </div>
  );
}

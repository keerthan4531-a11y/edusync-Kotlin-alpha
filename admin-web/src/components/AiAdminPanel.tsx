import { useEffect, useState, type FormEvent } from "react";
import {
  deleteAiTier,
  fetchAiGuardrails,
  fetchAiTelemetrySummary,
  fetchAiTiers,
  updateAiGuardrails,
  upsertAiTier,
} from "../api/client";
import type { AiGuardrailPolicy, AiTelemetrySummary, AiTierItem } from "../types/admin";

interface Props {
  onNotify: (msg: string) => void;
}

export function AiAdminPanel({ onNotify }: Props) {
  const [tiers, setTiers] = useState<AiTierItem[]>([]);
  const [guardrails, setGuardrails] = useState<AiGuardrailPolicy | null>(null);
  const [telemetry, setTelemetry] = useState<AiTelemetrySummary | null>(null);
  const [keywordsText, setKeywordsText] = useState("");
  const [saving, setSaving] = useState(false);

  const [tierName, setTierName] = useState("");
  const [provider, setProvider] = useState("OpenAI-Compatible");
  const [modelId, setModelId] = useState("");
  const [priority, setPriority] = useState("1");

  async function loadAiData() {
    try {
      const [t, g, tel] = await Promise.all([
        fetchAiTiers(),
        fetchAiGuardrails(),
        fetchAiTelemetrySummary(),
      ]);
      setTiers(t);
      setGuardrails(g);
      setKeywordsText(g.blocked_keywords.join(", "));
      setTelemetry(tel);
    } catch (err) {
      onNotify(err instanceof Error ? err.message : "Failed to load AI config");
    }
  }

  useEffect(() => {
    void loadAiData();
  }, []);

  async function handleAddTier(e: FormEvent) {
    e.preventDefault();
    try {
      await upsertAiTier({
        tier_name: tierName,
        provider,
        model_id: modelId,
        priority: Number(priority) || 1,
        enabled: true,
      });
      setTierName("");
      setModelId("");
      onNotify("AI Tier saved");
      await loadAiData();
    } catch (err) {
      onNotify(err instanceof Error ? err.message : "Failed to save AI Tier");
    }
  }

  async function handleToggleTier(t: AiTierItem) {
    try {
      await upsertAiTier({
        id: t._id,
        tier_name: t.tier_name,
        provider: t.provider,
        model_id: t.model_id,
        priority: t.priority,
        enabled: !t.enabled,
        max_tokens: t.max_tokens,
        rate_limit_rpm: t.rate_limit_rpm,
      });
      onNotify(`${t.tier_name} ${!t.enabled ? "enabled" : "disabled"}`);
      await loadAiData();
    } catch (err) {
      onNotify(err instanceof Error ? err.message : "Toggle failed");
    }
  }

  async function handleDeleteTier(id: string) {
    try {
      await deleteAiTier(id);
      onNotify("AI Tier removed");
      await loadAiData();
    } catch (err) {
      onNotify(err instanceof Error ? err.message : "Delete failed");
    }
  }

  async function handleSaveGuardrails(e: FormEvent) {
    e.preventDefault();
    if (!guardrails) return;
    setSaving(true);
    try {
      const updated = await updateAiGuardrails({
        max_prompt_chars: guardrails.max_prompt_chars,
        block_pii: guardrails.block_pii,
        require_academic_context: guardrails.require_academic_context,
        blocked_keywords: keywordsText
          .split(",")
          .map((s) => s.trim())
          .filter(Boolean),
      });
      setGuardrails(updated);
      onNotify("AI Guardrails updated for all Android clients");
    } catch (err) {
      onNotify(err instanceof Error ? err.message : "Guardrails save failed");
    } finally {
      setSaving(false);
    }
  }

  return (
    <div style={{ display: "grid", gap: 16 }}>
      {telemetry && (
        <div
          style={{
            display: "grid",
            gridTemplateColumns: "repeat(auto-fit, minmax(160px, 1fr))",
            gap: 12,
          }}
        >
          {[
            ["AI Calls Logged", telemetry.total_attempts],
            ["Succeeded", telemetry.success_count],
            ["Failed", telemetry.failure_count],
            ["Avg Latency (ms)", telemetry.average_latency_ms],
          ].map(([label, val]) => (
            <div className="card" key={String(label)}>
              <div style={{ fontSize: 12, color: "var(--muted)" }}>{label}</div>
              <div style={{ fontSize: 24, fontWeight: 800, marginTop: 4 }}>{val}</div>
            </div>
          ))}
        </div>
      )}

      <div className="card">
        <h3 style={{ marginTop: 0 }}>AI Inference Tiers</h3>
        <form
          onSubmit={handleAddTier}
          style={{ display: "flex", flexWrap: "wrap", gap: 8, marginBottom: 14 }}
        >
          <input
            className="input"
            style={{ maxWidth: 180 }}
            placeholder="Tier Name"
            value={tierName}
            onChange={(e) => setTierName(e.target.value)}
            required
          />
          <input
            className="input"
            style={{ maxWidth: 160 }}
            placeholder="Provider"
            value={provider}
            onChange={(e) => setProvider(e.target.value)}
            required
          />
          <input
            className="input"
            style={{ maxWidth: 180 }}
            placeholder="Model ID (e.g. gemini-2.5-flash)"
            value={modelId}
            onChange={(e) => setModelId(e.target.value)}
            required
          />
          <input
            className="input"
            style={{ maxWidth: 90 }}
            type="number"
            placeholder="Priority"
            value={priority}
            onChange={(e) => setPriority(e.target.value)}
          />
          <button className="btn btn-primary" type="submit">
            + Save Tier
          </button>
        </form>

        <div style={{ overflowX: "auto" }}>
          <table style={{ width: "100%", borderCollapse: "collapse", fontSize: 14 }}>
            <thead>
              <tr style={{ textAlign: "left", color: "var(--muted)", borderBottom: "1px solid var(--border)" }}>
                <th style={{ padding: 8 }}>Tier</th>
                <th style={{ padding: 8 }}>Provider</th>
                <th style={{ padding: 8 }}>Model</th>
                <th style={{ padding: 8 }}>Priority</th>
                <th style={{ padding: 8 }}>Status</th>
                <th style={{ padding: 8 }}>Actions</th>
              </tr>
            </thead>
            <tbody>
              {tiers.map((t) => (
                <tr key={t._id} style={{ borderBottom: "1px solid var(--border)" }}>
                  <td style={{ padding: 8, fontWeight: 600 }}>{t.tier_name}</td>
                  <td style={{ padding: 8 }}>{t.provider}</td>
                  <td style={{ padding: 8 }}><code>{t.model_id}</code></td>
                  <td style={{ padding: 8 }}>{t.priority}</td>
                  <td style={{ padding: 8 }}>{t.enabled ? "Enabled" : "Disabled"}</td>
                  <td style={{ padding: 8, display: "flex", gap: 6 }}>
                    <button className="btn" onClick={() => handleToggleTier(t)}>
                      {t.enabled ? "Disable" : "Enable"}
                    </button>
                    <button className="btn" onClick={() => handleDeleteTier(t._id)}>
                      Delete
                    </button>
                  </td>
                </tr>
              ))}
              {tiers.length === 0 && (
                <tr>
                  <td colSpan={6} style={{ padding: 14, color: "var(--muted)" }}>
                    No custom AI tiers configured yet.
                  </td>
                </tr>
              )}
            </tbody>
          </table>
        </div>
      </div>

      {guardrails && (
        <form className="card" onSubmit={handleSaveGuardrails} style={{ display: "grid", gap: 12 }}>
          <h3 style={{ margin: 0 }}>AI Guardrail Policy (Synced to Android)</h3>
          <label style={{ display: "grid", gap: 6, maxWidth: 260 }}>
            <span style={{ fontSize: 13, color: "var(--muted)" }}>Max Prompt Characters</span>
            <input
              className="input"
              type="number"
              value={guardrails.max_prompt_chars}
              onChange={(e) =>
                setGuardrails({
                  ...guardrails,
                  max_prompt_chars: Number(e.target.value) || 4000,
                })
              }
            />
          </label>
          <label style={{ display: "flex", gap: 8, alignItems: "center" }}>
            <input
              type="checkbox"
              checked={guardrails.block_pii}
              onChange={(e) => setGuardrails({ ...guardrails, block_pii: e.target.checked })}
            />
            <span>Block PII &amp; Unsafe Prompts</span>
          </label>
          <label style={{ display: "flex", gap: 8, alignItems: "center" }}>
            <input
              type="checkbox"
              checked={guardrails.require_academic_context}
              onChange={(e) =>
                setGuardrails({ ...guardrails, require_academic_context: e.target.checked })
              }
            />
            <span>Require Academic Context</span>
          </label>
          <label style={{ display: "grid", gap: 6 }}>
            <span style={{ fontSize: 13, color: "var(--muted)" }}>Blocked Keywords (comma-separated)</span>
            <input
              className="input"
              value={keywordsText}
              onChange={(e) => setKeywordsText(e.target.value)}
            />
          </label>
          <div>
            <button className="btn btn-primary" type="submit" disabled={saving}>
              {saving ? "Saving..." : "Save Guardrails"}
            </button>
          </div>
        </form>
      )}
    </div>
  );
}

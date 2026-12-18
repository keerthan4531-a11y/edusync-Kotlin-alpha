import { useEffect, useState, type FormEvent } from "react";
import {
  fetchAdminCertificates,
  fetchAdminShopItems,
  upsertAdminShopItem,
  verifyCertificateToken,
} from "../api/client";
import type { ShopItem, StageCertificateItem } from "../types/admin";

interface Props {
  onNotify: (msg: string) => void;
}

export function ShopCertAdminPanel({ onNotify }: Props) {
  const [items, setItems] = useState<ShopItem[]>([]);
  const [certs, setCerts] = useState<StageCertificateItem[]>([]);
  const [verifyToken, setVerifyToken] = useState("");
  const [verifyResult, setVerifyResult] = useState<string>("");

  const [name, setName] = useState("");
  const [desc, setDesc] = useState("");
  const [category, setCategory] = useState("POWERUP");
  const [price, setPrice] = useState("150");

  async function loadAll() {
    try {
      const [s, c] = await Promise.all([fetchAdminShopItems(), fetchAdminCertificates()]);
      setItems(s);
      setCerts(c);
    } catch (err) {
      onNotify(err instanceof Error ? err.message : "Failed to load shop & certificates");
    }
  }

  useEffect(() => {
    void loadAll();
  }, []);

  async function handleAddItem(e: FormEvent) {
    e.preventDefault();
    try {
      await upsertAdminShopItem({
        name,
        description: desc,
        category,
        price_coins: Number(price) || 100,
        enabled: true,
      });
      setName("");
      setDesc("");
      onNotify("Shop item saved");
      await loadAll();
    } catch (err) {
      onNotify(err instanceof Error ? err.message : "Failed to save item");
    }
  }

  async function handleToggle(item: ShopItem) {
    try {
      await upsertAdminShopItem({
        id: item._id,
        name: item.name,
        description: item.description,
        category: item.category,
        price_coins: item.price_coins,
        enabled: !item.enabled,
      });
      onNotify(`${item.name} ${!item.enabled ? "enabled" : "disabled"}`);
      await loadAll();
    } catch (err) {
      onNotify(err instanceof Error ? err.message : "Toggle failed");
    }
  }

  async function handleVerify(e: FormEvent) {
    e.preventDefault();
    if (!verifyToken.trim()) return;
    try {
      const res = await verifyCertificateToken(verifyToken.trim());
      if (res.valid && res.certificate) {
        setVerifyResult(
          `VALID: ${res.certificate.user_name} — ${res.certificate.title} (Stage ${res.certificate.stage})`
        );
      } else {
        setVerifyResult("INVALID or tampered verification token");
      }
    } catch (err) {
      setVerifyResult(err instanceof Error ? err.message : "Verify error");
    }
  }

  return (
    <div style={{ display: "grid", gap: 16 }}>
      <div className="card">
        <h3 style={{ marginTop: 0 }}>Coding Shop Catalog Control</h3>
        <form onSubmit={handleAddItem} style={{ display: "flex", flexWrap: "wrap", gap: 8, marginBottom: 14 }}>
          <input
            className="input"
            style={{ maxWidth: 180 }}
            placeholder="Item Name"
            value={name}
            onChange={(e) => setName(e.target.value)}
            required
          />
          <input
            className="input"
            style={{ maxWidth: 240 }}
            placeholder="Description"
            value={desc}
            onChange={(e) => setDesc(e.target.value)}
            required
          />
          <select
            className="select"
            style={{ maxWidth: 140 }}
            value={category}
            onChange={(e) => setCategory(e.target.value)}
          >
            <option value="POWERUP">POWERUP</option>
            <option value="COSMETIC">COSMETIC</option>
          </select>
          <input
            className="input"
            style={{ maxWidth: 100 }}
            type="number"
            placeholder="Coins"
            value={price}
            onChange={(e) => setPrice(e.target.value)}
          />
          <button className="btn btn-primary" type="submit">
            + Add Item
          </button>
        </form>

        <div style={{ overflowX: "auto" }}>
          <table style={{ width: "100%", borderCollapse: "collapse", fontSize: 13.5 }}>
            <thead>
              <tr style={{ textAlign: "left", color: "var(--muted)", borderBottom: "1px solid var(--border)" }}>
                <th style={{ padding: 8 }}>Item</th>
                <th style={{ padding: 8 }}>Category</th>
                <th style={{ padding: 8 }}>Price</th>
                <th style={{ padding: 8 }}>Status</th>
                <th style={{ padding: 8 }}>Action</th>
              </tr>
            </thead>
            <tbody>
              {items.map((it) => (
                <tr key={it._id} style={{ borderBottom: "1px solid var(--border)" }}>
                  <td style={{ padding: 8 }}>
                    <div style={{ fontWeight: 600 }}>{it.name}</div>
                    <div style={{ fontSize: 12, color: "var(--muted)" }}>{it.description}</div>
                  </td>
                  <td style={{ padding: 8 }}>{it.category}</td>
                  <td style={{ padding: 8 }}>{it.price_coins} Coins</td>
                  <td style={{ padding: 8 }}>{it.enabled ? "Enabled" : "Hidden"}</td>
                  <td style={{ padding: 8 }}>
                    <button className="btn" onClick={() => handleToggle(it)}>
                      {it.enabled ? "Disable" : "Enable"}
                    </button>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </div>

      <div className="card">
        <h3 style={{ marginTop: 0 }}>HMAC Certificate Verifier &amp; Issued Registry</h3>
        <form onSubmit={handleVerify} style={{ display: "flex", gap: 8, marginBottom: 12 }}>
          <input
            className="input"
            placeholder="Paste verification token (e.g. EDUSYNC-1-...)"
            value={verifyToken}
            onChange={(e) => setVerifyToken(e.target.value)}
          />
          <button className="btn btn-primary" type="submit">
            Verify Token
          </button>
        </form>
        {verifyResult && (
          <div style={{ marginBottom: 12, fontWeight: 600, color: verifyResult.startsWith("VALID") ? "#4ade80" : "#f87171" }}>
            {verifyResult}
          </div>
        )}
        <div style={{ overflowX: "auto" }}>
          <table style={{ width: "100%", borderCollapse: "collapse", fontSize: 13.5 }}>
            <thead>
              <tr style={{ textAlign: "left", color: "var(--muted)", borderBottom: "1px solid var(--border)" }}>
                <th style={{ padding: 8 }}>Student</th>
                <th style={{ padding: 8 }}>Stage</th>
                <th style={{ padding: 8 }}>Title</th>
                <th style={{ padding: 8 }}>Token</th>
                <th style={{ padding: 8 }}>Issued</th>
              </tr>
            </thead>
            <tbody>
              {certs.map((c) => (
                <tr key={c._id} style={{ borderBottom: "1px solid var(--border)" }}>
                  <td style={{ padding: 8, fontWeight: 600 }}>{c.user_name}</td>
                  <td style={{ padding: 8 }}>Stage {c.stage}</td>
                  <td style={{ padding: 8 }}>{c.title}</td>
                  <td style={{ padding: 8 }}><code>{c.verification_token}</code></td>
                  <td style={{ padding: 8 }}>{c.issued_at.slice(0, 10)}</td>
                </tr>
              ))}
              {certs.length === 0 && (
                <tr>
                  <td colSpan={5} style={{ padding: 14, color: "var(--muted)" }}>
                    No stage certificates issued yet.
                  </td>
                </tr>
              )}
            </tbody>
          </table>
        </div>
      </div>
    </div>
  );
}

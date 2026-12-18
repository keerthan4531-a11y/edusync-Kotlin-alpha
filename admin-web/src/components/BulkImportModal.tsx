import { useState, type ChangeEvent, type FormEvent } from "react";
import { bulkImportUsers } from "../api/client";
import type { UserRole } from "../types/admin";

interface Props {
  onClose: () => void;
  onSuccess: (msg: string) => void;
}

export function BulkImportModal({ onClose, onSuccess }: Props) {
  const [csvText, setCsvText] = useState(
    "Aarav Kumar,aarav.2026@edusync.edu,EduSync@2026,STUDENT,Computer Science\nPriya Nair,priya.fac@edusync.edu,EduSync@2026,FACULTY,Computer Science"
  );
  const [submitting, setSubmitting] = useState(false);
  const [errorMsg, setErrorMsg] = useState("");

  function handleFile(e: ChangeEvent<HTMLInputElement>) {
    const file = e.target.files?.[0];
    if (!file) return;
    const reader = new FileReader();
    reader.onload = () => setCsvText(String(reader.result || ""));
    reader.readAsText(file);
  }

  function parseRows() {
    return csvText
      .split(/\r?\n/)
      .map((l) => l.trim())
      .filter((l) => l && !l.toLowerCase().startsWith("name,email"))
      .map((line) => {
        const [name = "", email = "", password = "", rawRole = "STUDENT", dept = "Computer Science"] =
          line.split(",").map((s) => s.trim());
        const upperRole = rawRole.toUpperCase();
        const role: UserRole =
          upperRole === "FACULTY" || upperRole === "HOD" || upperRole === "AI_ADMIN"
            ? (upperRole as UserRole)
            : "STUDENT";
        return { name, email, password, role, department_name: dept || "Computer Science" };
      })
      .filter((u) => u.name && u.email && u.password);
  }

  async function handleSubmit(e: FormEvent) {
    e.preventDefault();
    const rows = parseRows();
    if (rows.length === 0) {
      setErrorMsg("No valid CSV rows found. Format: name,email,password,role,department");
      return;
    }
    setSubmitting(true);
    setErrorMsg("");
    try {
      const res = await bulkImportUsers(rows.slice(0, 100));
      onSuccess(`Imported ${res.created_count} users (${res.skipped_count} skipped)`);
      onClose();
    } catch (err) {
      setErrorMsg(err instanceof Error ? err.message : "Bulk import failed");
    } finally {
      setSubmitting(false);
    }
  }

  const parsedCount = parseRows().length;

  return (
    <div className="modal-backdrop">
      <form className="modal" onSubmit={handleSubmit} style={{ display: "grid", gap: 12, maxWidth: 620 }}>
        <h3 style={{ margin: 0 }}>Bulk CSV User Import (Max 100/batch)</h3>
        <div style={{ fontSize: 12.5, color: "var(--muted)" }}>
          Format per line: <code>name,email,password,role,department</code> (Roles: STUDENT, FACULTY, HOD, AI_ADMIN)
        </div>
        <input type="file" accept=".csv,text/csv" onChange={handleFile} />
        <textarea
          className="input"
          rows={7}
          value={csvText}
          onChange={(e) => setCsvText(e.target.value)}
          style={{ fontFamily: "monospace", fontSize: 12.5 }}
        />
        <div style={{ fontSize: 12.5, color: "#93c5fd" }}>Detected valid rows: {parsedCount}</div>
        {errorMsg && <div style={{ color: "#f87171", fontSize: 13 }}>{errorMsg}</div>}
        <div style={{ display: "flex", gap: 8, justifyContent: "flex-end" }}>
          <button type="button" className="btn" onClick={onClose}>
            Cancel
          </button>
          <button type="submit" className="btn btn-primary" disabled={submitting}>
            {submitting ? "Importing..." : `Import ${parsedCount} Users`}
          </button>
        </div>
      </form>
    </div>
  );
}

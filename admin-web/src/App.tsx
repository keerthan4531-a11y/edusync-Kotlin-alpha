import { useState } from "react";
import { getStoredAdmin, getStoredToken } from "./api/client";
import { DashboardPage } from "./pages/DashboardPage";
import { LoginPage } from "./pages/LoginPage";
import type { UserSession } from "./types/admin";

export function App() {
  const [admin, setAdmin] = useState<UserSession | null>(() => {
    const token = getStoredToken();
    const user = getStoredAdmin();
    return token && user?.role === "AI_ADMIN" ? user : null;
  });

  if (!admin) {
    return <LoginPage onSuccess={setAdmin} />;
  }

  return <DashboardPage admin={admin} onLogout={() => setAdmin(null)} />;
}

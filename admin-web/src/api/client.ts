import type {
  AdminStats,
  AdminUserItem,
  AppControlConfig,
  PaginatedUsers,
  UserRole,
  UserSession,
} from "../types/admin";

const API_BASE =
  (import.meta.env.VITE_API_BASE_URL as string | undefined)?.replace(/\/$/, "") ||
  "https://edusync-backend-latest.onrender.com";

const TOKEN_KEY = "edusync_admin_access_token";
const USER_KEY = "edusync_admin_user";

export function getStoredToken(): string | null {
  return localStorage.getItem(TOKEN_KEY);
}

export function getStoredAdmin(): UserSession | null {
  const raw = localStorage.getItem(USER_KEY);
  if (!raw) return null;
  try {
    return JSON.parse(raw) as UserSession;
  } catch {
    return null;
  }
}

export function clearSession(): void {
  localStorage.removeItem(TOKEN_KEY);
  localStorage.removeItem(USER_KEY);
}

interface ApiEnvelope<T> {
  success: boolean;
  data: T | null;
  error: { code: string; message: string } | null;
}

async function request<T>(path: string, init: RequestInit = {}): Promise<T> {
  const token = getStoredToken();
  const headers = new Headers(init.headers);
  headers.set("Content-Type", "application/json");
  if (token) {
    headers.set("Authorization", `Bearer ${token}`);
  }

  const res = await fetch(`${API_BASE}${path}`, { ...init, headers });
  const json = (await res.json()) as ApiEnvelope<T>;

  if (res.status === 401) {
    clearSession();
  }

  if (!res.ok || !json.success || json.data === null) {
    throw new Error(json.error?.message || `HTTP ${res.status}`);
  }
  return json.data;
}

export async function loginAdmin(email: string, password: string): Promise<UserSession> {
  const data = await request<{ access_token: string; user: UserSession }>("/api/auth/login", {
    method: "POST",
    body: JSON.stringify({ email, password }),
  });
  if (data.user.role !== "AI_ADMIN") {
    throw new Error("Access denied: Only Admin accounts can enter this portal.");
  }
  localStorage.setItem(TOKEN_KEY, data.access_token);
  localStorage.setItem(USER_KEY, JSON.stringify(data.user));
  return data.user;
}

export function fetchStats(): Promise<AdminStats> {
  return request<AdminStats>("/api/admin/stats");
}

export function fetchUsers(params: {
  role?: UserRole | "";
  q?: string;
  page?: number;
  limit?: number;
}): Promise<PaginatedUsers> {
  const sp = new URLSearchParams();
  if (params.role) sp.set("role", params.role);
  if (params.q) sp.set("q", params.q);
  sp.set("page", String(params.page ?? 1));
  sp.set("limit", String(params.limit ?? 20));
  return request<PaginatedUsers>(`/api/admin/users?${sp.toString()}`);
}

export function createUser(payload: {
  name: string;
  email: string;
  password: string;
  role: UserRole;
  department_name: string;
  initial_xp?: number;
  initial_coins?: number;
}): Promise<AdminUserItem> {
  return request<AdminUserItem>("/api/admin/users/create", {
    method: "POST",
    body: JSON.stringify(payload),
  });
}

export function setUserActive(userId: string, active: boolean): Promise<AdminUserItem> {
  const action = active ? "activate" : "deactivate";
  return request<AdminUserItem>(`/api/admin/users/${encodeURIComponent(userId)}/${action}`, {
    method: "POST",
  });
}

export function resetUserPassword(userId: string, newPassword: string): Promise<{ message: string }> {
  return request<{ message: string }>(
    `/api/admin/users/${encodeURIComponent(userId)}/reset-password`,
    {
      method: "POST",
      body: JSON.stringify({ new_password: newPassword }),
    }
  );
}

export function adjustCredits(payload: {
  user_id: string;
  xp_delta: number;
  coins_delta: number;
  reason: string;
}): Promise<UserSession> {
  return request<UserSession>("/api/admin/credits/adjust", {
    method: "POST",
    body: JSON.stringify(payload),
  });
}

export function fetchAppConfig(): Promise<AppControlConfig> {
  return request<AppControlConfig>("/api/admin/app-config");
}

export function updateAppConfig(cfg: AppControlConfig): Promise<AppControlConfig> {
  return request<AppControlConfig>("/api/admin/app-config", {
    method: "PUT",
    body: JSON.stringify(cfg),
  });
}

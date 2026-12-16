export type UserRole = "STUDENT" | "FACULTY" | "HOD" | "AI_ADMIN";

export interface UserSession {
  id: string;
  name: string;
  email: string;
  role: UserRole;
  xp: number;
  coins: number;
  level: number;
  department_name: string;
}

export interface AdminUserItem {
  id: string;
  name: string;
  email: string;
  role: UserRole;
  department_name: string;
  xp: number;
  coins: number;
  level: number;
  is_active: boolean;
  created_at: string;
}

export interface AdminStats {
  total_users: number;
  active_users: number;
  students: number;
  faculty: number;
  hods: number;
  admins: number;
}

export interface PaginatedUsers {
  items: AdminUserItem[];
  page: number;
  limit: number;
  total: number;
}

export interface AppControlConfig {
  maintenance_mode: boolean;
  maintenance_message: string;
  allow_student_registration: boolean;
  global_announcement: string;
  stage2_enabled: boolean;
  stage3_enabled: boolean;
  stage4_enabled: boolean;
  updated_at?: string;
}

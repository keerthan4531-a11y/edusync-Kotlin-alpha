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

export interface AiTierItem {
  _id: string;
  tier_name: string;
  provider: string;
  model_id: string;
  priority: number;
  enabled: boolean;
  max_tokens: number;
  rate_limit_rpm: number;
  updated_at: string;
}

export interface AiGuardrailPolicy {
  _id: string;
  max_prompt_chars: number;
  block_pii: boolean;
  require_academic_context: boolean;
  blocked_keywords: string[];
  updated_at: string;
}

export interface AiRouteAttemptItem {
  _id: string;
  user_id: string;
  feature_key: string;
  tier_used: string;
  provider: string;
  model_id: string;
  latency_ms: number;
  success: boolean;
  error_code?: string | null;
  created_at: string;
}

export interface AiTelemetrySummary {
  total_attempts: number;
  success_count: number;
  failure_count: number;
  average_latency_ms: number;
  recent_attempts: AiRouteAttemptItem[];
}

export interface AuditLogItem {
  _id: string;
  actor_id: string;
  actor_role: string;
  action: string;
  target_id?: string | null;
  detail: string;
  created_at: string;
}

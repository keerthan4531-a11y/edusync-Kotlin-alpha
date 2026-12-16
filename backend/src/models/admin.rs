use chrono::{DateTime, Utc};
use serde::{Deserialize, Serialize};

use crate::config::constants::level_for_xp;
use crate::core::rbac::UserRole;
use crate::models::user::UserDoc;

#[derive(Debug, Deserialize)]
pub struct AdminCreateUserRequest {
    pub name: String,
    pub email: String,
    pub password: String,
    pub role: UserRole,
    pub department_name: Option<String>,
    pub initial_xp: Option<i64>,
    pub initial_coins: Option<i64>,
}

#[derive(Debug, Deserialize)]
pub struct AdminResetPasswordRequest {
    pub new_password: String,
}

#[derive(Debug, Serialize)]
pub struct AdminUserItemDto {
    pub id: String,
    pub name: String,
    pub email: String,
    pub role: UserRole,
    pub department_name: String,
    pub xp: i64,
    pub coins: i64,
    pub level: i64,
    pub is_active: bool,
    pub created_at: DateTime<Utc>,
}

impl From<UserDoc> for AdminUserItemDto {
    fn from(u: UserDoc) -> Self {
        Self {
            level: level_for_xp(u.xp),
            id: u.id,
            name: u.name,
            email: u.email,
            role: u.role,
            department_name: u.department_name,
            xp: u.xp,
            coins: u.coins,
            is_active: u.is_active,
            created_at: u.created_at,
        }
    }
}

#[derive(Debug, Serialize)]
pub struct AdminStatsDto {
    pub total_users: u64,
    pub active_users: u64,
    pub students: u64,
    pub faculty: u64,
    pub hods: u64,
    pub admins: u64,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct AppControlConfigDoc {
    #[serde(rename = "_id")]
    pub id: String,
    pub maintenance_mode: bool,
    pub maintenance_message: String,
    pub allow_student_registration: bool,
    pub global_announcement: String,
    pub stage2_enabled: bool,
    pub stage3_enabled: bool,
    pub stage4_enabled: bool,
    pub updated_at: DateTime<Utc>,
}

#[derive(Debug, Deserialize)]
pub struct UpdateAppControlRequest {
    pub maintenance_mode: bool,
    pub maintenance_message: String,
    pub allow_student_registration: bool,
    pub global_announcement: String,
    pub stage2_enabled: bool,
    pub stage3_enabled: bool,
    pub stage4_enabled: bool,
}

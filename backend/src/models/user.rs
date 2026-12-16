use chrono::{DateTime, Utc};
use serde::{Deserialize, Serialize};

use crate::config::constants::level_for_xp;
use crate::core::rbac::UserRole;

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct UserDoc {
    #[serde(rename = "_id")]
    pub id: String,
    pub name: String,
    pub email: String,
    pub password_hash: String,
    pub role: UserRole,
    pub xp: i64,
    pub coins: i64,
    pub current_streak: i64,
    pub longest_streak: i64,
    pub department_name: String,
    pub is_active: bool,
    #[serde(default)]
    pub e2ee_public_key: Option<String>,
    pub created_at: DateTime<Utc>,
    pub updated_at: DateTime<Utc>,
}

/// Public profile DTO matching `UserSession` in Android `:core:model`
#[derive(Debug, Clone, Serialize)]
pub struct UserSessionDto {
    pub id: String,
    pub name: String,
    pub email: String,
    pub role: UserRole,
    pub xp: i64,
    pub coins: i64,
    pub level: i64,
    pub current_streak: i64,
    pub longest_streak: i64,
    pub department_name: String,
}

impl From<UserDoc> for UserSessionDto {
    fn from(u: UserDoc) -> Self {
        Self {
            level: level_for_xp(u.xp),
            id: u.id,
            name: u.name,
            email: u.email,
            role: u.role,
            xp: u.xp,
            coins: u.coins,
            current_streak: u.current_streak,
            longest_streak: u.longest_streak,
            department_name: u.department_name,
        }
    }
}

#[derive(Debug, Deserialize)]
pub struct RegisterRequest {
    pub name: String,
    pub email: String,
    pub password: String,
    pub department_name: Option<String>,
}

#[derive(Debug, Deserialize)]
pub struct LoginRequest {
    pub email: String,
    pub password: String,
}

#[derive(Debug, Deserialize)]
pub struct RefreshRequest {
    pub refresh_token: String,
}

#[derive(Debug, Serialize)]
pub struct AuthResponse {
    pub access_token: String,
    pub refresh_token: String,
    pub token_type: &'static str,
    pub user: UserSessionDto,
}

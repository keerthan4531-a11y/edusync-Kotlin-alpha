use chrono::{DateTime, Utc};
use serde::{Deserialize, Serialize};

use crate::config::constants::level_for_xp;
use crate::core::rbac::UserRole;

fn default_true() -> bool {
    true
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct UserDoc {
    #[serde(rename = "_id")]
    pub id: String,
    pub name: String,
    pub email: String,
    pub password_hash: String,
    pub role: UserRole,
    #[serde(default)]
    pub xp: i64,
    #[serde(default)]
    pub coins: i64,
    #[serde(default)]
    pub current_streak: i64,
    #[serde(default)]
    pub longest_streak: i64,
    #[serde(default)]
    pub department_name: String,
    #[serde(default = "default_true")]
    pub is_active: bool,
    #[serde(default)]
    pub e2ee_public_key: Option<String>,
    #[serde(default)]
    pub token_version: i64,
    #[serde(
        default = "crate::core::time::now_utc",
        deserialize_with = "crate::core::time::deserialize_flexible_datetime"
    )]
    pub created_at: DateTime<Utc>,
    #[serde(
        default = "crate::core::time::now_utc",
        deserialize_with = "crate::core::time::deserialize_flexible_datetime"
    )]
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

#[derive(Debug, Deserialize)]
pub struct LogoutRequest {
    pub refresh_token: Option<String>,
}

#[derive(Debug, Deserialize)]
pub struct ChangePasswordRequest {
    pub current_password: String,
    pub new_password: String,
}

#[derive(Debug, Deserialize)]
pub struct ForgotPasswordRequest {
    pub email: String,
}

#[derive(Debug, Deserialize)]
pub struct ResetPasswordWithTokenRequest {
    pub token: String,
    pub new_password: String,
}

#[derive(Debug, Serialize)]
pub struct AuthResponse {
    pub access_token: String,
    pub refresh_token: String,
    pub token_type: &'static str,
    pub user: UserSessionDto,
}

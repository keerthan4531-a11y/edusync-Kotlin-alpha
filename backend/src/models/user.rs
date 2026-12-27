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
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub register_number: Option<String>,
    #[serde(default)]
    pub year: Option<String>,
    #[serde(default)]
    pub phone: Option<String>,
    #[serde(default)]
    pub bio: Option<String>,
    #[serde(default)]
    pub skills: Vec<String>,
    #[serde(default)]
    pub github_url: Option<String>,
    #[serde(default)]
    pub linkedin_url: Option<String>,
    #[serde(default)]
    pub profile_share_slug: Option<String>,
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
    pub register_number: Option<String>,
    pub year: Option<String>,
    pub phone: Option<String>,
    pub bio: Option<String>,
    pub skills: Vec<String>,
    pub github_url: Option<String>,
    pub linkedin_url: Option<String>,
    pub profile_share_slug: String,
}

impl From<UserDoc> for UserSessionDto {
    fn from(u: UserDoc) -> Self {
        let fallback_slug = u
            .register_number
            .as_deref()
            .filter(|s| !s.trim().is_empty())
            .map(|s| s.trim().to_lowercase())
            .unwrap_or_else(|| u.id.clone());
        let share_slug = u
            .profile_share_slug
            .filter(|s| !s.trim().is_empty())
            .unwrap_or(fallback_slug);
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
            register_number: u.register_number,
            year: u.year,
            phone: u.phone,
            bio: u.bio,
            skills: u.skills,
            github_url: u.github_url,
            linkedin_url: u.linkedin_url,
            profile_share_slug: share_slug,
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

use chrono::{DateTime, Utc};
use serde::{Deserialize, Serialize};

/// Persists idempotent daily challenge completions (`(user_id, date_key, challenge_key)` unique)
#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct DailyCompletionDoc {
    #[serde(rename = "_id")]
    pub id: String,
    pub user_id: String,
    pub date_key: String,
    pub challenge_key: String,
    pub score: i64,
    pub xp_awarded: i64,
    pub coins_awarded: i64,
    pub completed_at: DateTime<Utc>,
}

#[derive(Debug, Clone, Serialize)]
pub struct DailyChallengeItemDto {
    pub key: String,
    pub title: String,
    pub coin_reward: i64,
    pub is_done: bool,
    pub score: i64,
}

#[derive(Debug, Clone, Serialize)]
pub struct DailyChallengeStatusDto {
    pub date_key: String,
    pub easy: DailyChallengeItemDto,
    pub medium: DailyChallengeItemDto,
    pub hard: DailyChallengeItemDto,
    pub bonus_xp_awarded: i64,
    pub all_complete: bool,
}

#[derive(Debug, Deserialize)]
pub struct CompleteDailyChallengeRequest {
    pub key: String,
    pub score: Option<i64>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct UserBadgeDoc {
    #[serde(rename = "_id")]
    pub id: String,
    pub user_id: String,
    pub badge_id: String,
    pub earned_at: DateTime<Utc>,
}

#[derive(Debug, Clone, Serialize)]
pub struct BadgeDto {
    pub id: String,
    pub title: String,
    pub description: String,
    pub unlocked: bool,
    pub earned_date: Option<String>,
}

#[derive(Debug, Clone, Serialize)]
pub struct LeaderboardEntryDto {
    pub user_id: String,
    pub rank: usize,
    pub name: String,
    pub department: String,
    pub level: i64,
    pub xp: i64,
}

#[derive(Debug, Deserialize)]
pub struct UpdateProfileRequest {
    pub name: Option<String>,
    pub email: Option<String>,
    pub department_name: Option<String>,
    pub register_number: Option<String>,
    pub year: Option<String>,
    pub phone: Option<String>,
    pub bio: Option<String>,
    pub skills: Option<Vec<String>>,
    pub github_url: Option<String>,
    pub linkedin_url: Option<String>,
}

#[derive(Debug, Serialize)]
pub struct UserDirectoryDto {
    pub id: String,
    pub name: String,
    pub email: String,
    pub role: crate::core::rbac::UserRole,
    pub department_name: String,
}

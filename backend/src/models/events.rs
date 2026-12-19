use chrono::{DateTime, Utc};
use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct CampusEventDoc {
    #[serde(rename = "_id")]
    pub id: String,
    pub title: String,
    pub description: String,
    pub kind: String, // EVENT | HACKATHON | WORKSHOP
    pub location: String,
    pub organizer_id: String,
    pub organizer_name: String,
    pub starts_at: DateTime<Utc>,
    pub ends_at: Option<DateTime<Utc>>,
    pub max_participants: Option<u32>,
    #[serde(default)]
    pub registered_count: u32,
    pub reward_xp: i64,
    pub reward_coins: i64,
    pub active: bool,
    pub created_at: DateTime<Utc>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct EventRegistrationDoc {
    #[serde(rename = "_id")]
    pub id: String,
    pub event_id: String,
    pub user_id: String,
    pub user_name: String,
    pub team_name: Option<String>,
    pub status: String,
    pub registered_at: DateTime<Utc>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct LeaderboardSnapshotDoc {
    #[serde(rename = "_id")]
    pub id: String,
    pub period: String, // WEEKLY | MONTHLY
    pub period_key: String,
    pub entries: Vec<SnapshotEntryDto>,
    pub created_at: DateTime<Utc>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct SnapshotEntryDto {
    pub rank: usize,
    pub user_id: String,
    pub name: String,
    pub department_name: String,
    pub xp: i64,
}

#[derive(Debug, Deserialize)]
pub struct CreateEventRequest {
    pub title: String,
    pub description: String,
    pub kind: String,
    pub location: String,
    pub starts_at: DateTime<Utc>,
    pub ends_at: Option<DateTime<Utc>>,
    pub max_participants: Option<u32>,
    pub reward_xp: Option<i64>,
    pub reward_coins: Option<i64>,
}

#[derive(Debug, Deserialize)]
pub struct RegisterEventRequest {
    pub team_name: Option<String>,
}

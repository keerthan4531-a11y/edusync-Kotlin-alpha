use chrono::{DateTime, Utc};
use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct PollDoc {
    #[serde(rename = "_id")]
    pub id: String,
    pub question: String,
    pub options: Vec<String>,
    pub counts: Vec<u64>,
    pub created_by: String,
    pub classroom_id: Option<String>,
    pub active: bool,
    pub created_at: DateTime<Utc>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct PollVoteDoc {
    #[serde(rename = "_id")]
    pub id: String,
    pub poll_id: String,
    pub user_id: String,
    pub option_index: usize,
    pub created_at: DateTime<Utc>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct CourseSurveyDoc {
    #[serde(rename = "_id")]
    pub id: String,
    pub classroom_id: String,
    pub user_id: String,
    pub rating: i32,
    pub comment: String,
    pub created_at: DateTime<Utc>,
}

#[derive(Debug, Deserialize)]
pub struct CreatePollRequest {
    pub question: String,
    pub options: Vec<String>,
    pub classroom_id: Option<String>,
}

#[derive(Debug, Deserialize)]
pub struct VotePollRequest {
    pub option_index: usize,
}

#[derive(Debug, Deserialize)]
pub struct SubmitSurveyRequest {
    pub classroom_id: String,
    pub rating: i32,
    pub comment: Option<String>,
}

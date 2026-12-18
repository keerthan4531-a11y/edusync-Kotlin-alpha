use chrono::{DateTime, Utc};
use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct Stage1ChallengeDoc {
    #[serde(rename = "_id")]
    pub id: String,
    pub kind: String, // "reading", "listening", "writing", "speaking"
    pub difficulty: String,
    pub title: String,
    pub prompt: String,
    pub options: Vec<String>,
    pub correct_index: Option<usize>,
    pub xp_reward: i64,
    pub coin_reward: i64,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct Stage1SubmissionDoc {
    #[serde(rename = "_id")]
    pub id: String,
    pub user_id: String,
    pub challenge_id: String,
    pub kind: String,
    pub answer: String,
    pub score: i64,
    pub xp_awarded: i64,
    pub created_at: DateTime<Utc>,
}

#[derive(Debug, Deserialize)]
pub struct SubmitStage1Request {
    pub challenge_id: String,
    pub kind: String,
    pub answer: String,
    pub selected_index: Option<usize>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct VocabSrsDoc {
    #[serde(rename = "_id")]
    pub id: String,
    pub user_id: String,
    pub word: String,
    pub mastery_level: i32,
    pub updated_at: DateTime<Utc>,
}

#[derive(Debug, Deserialize)]
pub struct UpdateVocabRequest {
    pub word: String,
    pub known: bool,
}

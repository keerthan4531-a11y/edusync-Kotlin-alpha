use chrono::{DateTime, Utc};
use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct TestCaseDoc {
    pub stdin: String,
    pub expected_stdout: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct CodingChallengeDoc {
    #[serde(rename = "_id")]
    pub id: String,
    pub title: String,
    pub description: String,
    pub difficulty: String,
    pub languages: Vec<String>,
    pub starter_code: serde_json::Value,
    pub test_cases: Vec<TestCaseDoc>,
    pub xp_reward: i64,
    pub coin_reward: i64,
}

#[derive(Debug, Deserialize)]
pub struct CodeRunRequest {
    pub language: String,
    pub source_code: String,
    pub stdin: Option<String>,
    pub challenge_id: Option<String>,
}

#[derive(Debug, Serialize)]
pub struct CodeRunResponse {
    pub stdout: String,
    pub stderr: String,
    pub exit_code: i32,
    pub passed_all: bool,
    pub xp_awarded: i64,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct CodeSolveDoc {
    #[serde(rename = "_id")]
    pub id: String,
    pub user_id: String,
    pub challenge_id: String,
    pub language: String,
    pub solved_at: DateTime<Utc>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct CodeRunHistoryDoc {
    #[serde(rename = "_id")]
    pub id: String,
    pub user_id: String,
    pub language: String,
    pub challenge_id: Option<String>,
    pub exit_code: i32,
    pub created_at: DateTime<Utc>,
}

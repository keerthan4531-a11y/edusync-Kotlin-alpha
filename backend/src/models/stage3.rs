use chrono::{DateTime, Utc};
use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct ProblemStatementDoc {
    #[serde(rename = "_id")]
    pub id: String,
    pub title: String,
    pub description: String,
    pub category: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct ProjectDoc {
    #[serde(rename = "_id")]
    pub id: String,
    pub name: String,
    pub description: String,
    pub owner_id: String,
    pub owner_name: String,
    pub team_name: String,
    pub member_ids: Vec<String>,
    pub problem_statement_id: Option<String>,
    pub status: String,
    pub verified_by_faculty: Option<String>,
    pub updated_at: DateTime<Utc>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct ProjectFileDoc {
    #[serde(rename = "_id")]
    pub id: String,
    pub project_id: String,
    pub path: String,
    pub content: String,
    pub language: String,
    pub updated_by: String,
    pub updated_at: DateTime<Utc>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct FileVersionDoc {
    #[serde(rename = "_id")]
    pub id: String,
    pub project_id: String,
    pub file_id: String,
    pub path: String,
    pub content: String,
    pub author_name: String,
    pub created_at: DateTime<Utc>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct TeamMessageDoc {
    #[serde(rename = "_id")]
    pub id: String,
    pub project_id: String,
    pub sender_id: String,
    pub sender_name: String,
    pub message: String,
    pub created_at: DateTime<Utc>,
}

#[derive(Debug, Deserialize)]
pub struct CreateProjectRequest {
    pub name: String,
    pub description: String,
    pub problem_statement_id: Option<String>,
}

#[derive(Debug, Deserialize)]
pub struct UpsertFileRequest {
    pub path: String,
    pub content: String,
    pub language: Option<String>,
}

#[derive(Debug, Deserialize)]
pub struct SendTeamMessageRequest {
    pub message: String,
}

#[derive(Debug, Deserialize)]
pub struct VerifyProjectRequest {
    pub faculty_advisor: String,
}

#[derive(Debug, Clone, Serialize)]
pub struct DiscoverTeamDto {
    pub id: String,
    pub name: String,
    pub team_name: String,
    pub description: String,
    pub owner_name: String,
    pub problem_statement_id: Option<String>,
    pub member_count: usize,
    pub status: String,
}

#[derive(Debug, Deserialize)]
pub struct UpdateProjectRequest {
    pub name: Option<String>,
    pub description: Option<String>,
    pub team_name: Option<String>,
    pub problem_statement_id: Option<String>,
}

#[derive(Debug, Deserialize)]
pub struct AddMemberRequest {
    pub user_id: Option<String>,
    pub email: Option<String>,
    pub register_number: Option<String>,
}

#[derive(Debug, Clone, Serialize)]
pub struct DeleteFileResponse {
    pub deleted: bool,
    pub file_id: String,
    pub path: String,
}

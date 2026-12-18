use chrono::{DateTime, Utc};
use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct JobOpeningDoc {
    #[serde(rename = "_id")]
    pub id: String,
    pub title: String,
    pub company: String,
    pub location: String,
    pub ctc: String,
    pub skills: Vec<String>,
    pub active: bool,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct JobApplicationDoc {
    #[serde(rename = "_id")]
    pub id: String,
    pub job_id: String,
    pub user_id: String,
    pub status: String,
    pub applied_at: DateTime<Utc>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct ResumeDraftDoc {
    #[serde(rename = "_id")]
    pub id: String, // user_id
    pub full_name: String,
    pub headline: String,
    pub skills: Vec<String>,
    pub projects_summary: String,
    pub education: String,
    pub ats_score: i64,
    pub updated_at: DateTime<Utc>,
}

#[derive(Debug, Deserialize)]
pub struct SaveResumeRequest {
    pub full_name: String,
    pub headline: String,
    pub skills: Vec<String>,
    pub projects_summary: String,
    pub education: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct InterviewSessionDoc {
    #[serde(rename = "_id")]
    pub id: String,
    pub user_id: String,
    pub role_target: String,
    pub question: String,
    pub answer: String,
    pub score: i64,
    pub created_at: DateTime<Utc>,
}

#[derive(Debug, Deserialize)]
pub struct SubmitInterviewRequest {
    pub role_target: String,
    pub question: String,
    pub answer: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct AlumniDoc {
    #[serde(rename = "_id")]
    pub id: String,
    pub name: String,
    pub company: String,
    pub role_title: String,
    pub batch: String,
}

use chrono::{DateTime, Utc};
use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct ClassroomDoc {
    #[serde(rename = "_id")]
    pub id: String,
    pub name: String,
    pub code: String,
    pub subject: String,
    pub description: String,
    pub faculty_id: String,
    pub faculty_name: String,
    pub faculty_email: String,
    pub student_ids: Vec<String>,
    pub created_at: DateTime<Utc>,
}

#[derive(Debug, Clone, Serialize)]
pub struct ClassroomDto {
    pub id: String,
    pub name: String,
    pub code: String,
    pub subject: String,
    pub description: String,
    pub faculty_name: String,
    pub faculty_email: String,
    pub student_count: usize,
}

impl From<ClassroomDoc> for ClassroomDto {
    fn from(c: ClassroomDoc) -> Self {
        Self {
            student_count: c.student_ids.len(),
            id: c.id,
            name: c.name,
            code: c.code,
            subject: c.subject,
            description: c.description,
            faculty_name: c.faculty_name,
            faculty_email: c.faculty_email,
        }
    }
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct ClassroomInviteDoc {
    #[serde(rename = "_id")]
    pub id: String,
    pub classroom_id: String,
    pub classroom_name: String,
    pub classroom_code: String,
    pub faculty_name: String,
    pub faculty_email: String,
    pub student_id: String,
    pub created_at: DateTime<Utc>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct AnnouncementDoc {
    #[serde(rename = "_id")]
    pub id: String,
    pub classroom_id: String,
    pub author_id: String,
    pub author_name: String,
    pub message: String,
    pub created_at: DateTime<Utc>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct AssignmentDoc {
    #[serde(rename = "_id")]
    pub id: String,
    pub classroom_id: String,
    pub title: String,
    pub description: String,
    pub due_date: String,
    pub xp_reward: i64,
    pub coin_reward: i64,
    pub max_points: i64,
    pub created_by: String,
    pub created_at: DateTime<Utc>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct SubmissionDoc {
    #[serde(rename = "_id")]
    pub id: String,
    pub assignment_id: String,
    pub classroom_id: String,
    pub student_id: String,
    pub student_name: String,
    pub content: String,
    pub status: String,
    pub score: Option<i64>,
    pub feedback: String,
    pub submitted_at: DateTime<Utc>,
}

#[derive(Debug, Deserialize)]
pub struct CreateClassroomRequest {
    pub name: String,
    pub subject: String,
    pub description: Option<String>,
}

#[derive(Debug, Deserialize)]
pub struct JoinClassroomRequest {
    pub code: String,
}

#[derive(Debug, Deserialize)]
pub struct CreateAnnouncementRequest {
    pub message: String,
}

#[derive(Debug, Deserialize)]
pub struct CreateAssignmentRequest {
    pub title: String,
    pub description: String,
    pub due_date: String,
    pub xp_reward: Option<i64>,
    pub coin_reward: Option<i64>,
    pub max_points: Option<i64>,
}

#[derive(Debug, Deserialize)]
pub struct SubmitAssignmentRequest {
    pub content: String,
}

#[derive(Debug, Deserialize)]
pub struct GradeSubmissionRequest {
    pub score: i64,
    pub feedback: String,
}

use chrono::{DateTime, Utc};
use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct ClassroomDoc {
    #[serde(rename = "_id")]
    pub id: String,
    pub name: String,
    pub code: String,
    pub subject: String,
    #[serde(default)]
    pub department: String,
    #[serde(default)]
    pub semester: String,
    #[serde(default)]
    pub archived: bool,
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
    pub department: String,
    pub semester: String,
    pub archived: bool,
    pub description: String,
    pub faculty_id: String,
    pub faculty_name: String,
    pub faculty_email: String,
    pub student_count: usize,
    pub assignment_count: usize,
    pub pending_grading_count: usize,
    pub pending_invite_count: usize,
    pub attendance_percent: Option<i64>,
}

impl From<ClassroomDoc> for ClassroomDto {
    fn from(c: ClassroomDoc) -> Self {
        Self {
            student_count: c.student_ids.len(),
            id: c.id,
            name: c.name,
            code: c.code,
            department: if c.department.is_empty() {
                c.subject.clone()
            } else {
                c.department
            },
            subject: c.subject,
            semester: c.semester,
            archived: c.archived,
            description: c.description,
            faculty_id: c.faculty_id,
            faculty_name: c.faculty_name,
            faculty_email: c.faculty_email,
            assignment_count: 0,
            pending_grading_count: 0,
            pending_invite_count: 0,
            attendance_percent: None,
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

#[derive(Debug, Clone, Serialize, Deserialize, Default)]
pub struct AnnouncementReaction {
    pub emoji: String,
    #[serde(default)]
    pub user_ids: Vec<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct AnnouncementReply {
    pub id: String,
    pub author_id: String,
    pub author_name: String,
    pub author_role: String,
    pub content: String,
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
    #[serde(default)]
    pub pinned: bool,
    #[serde(default)]
    pub attachment_tag: String,
    #[serde(default)]
    pub reactions: Vec<AnnouncementReaction>,
    #[serde(default)]
    pub replies: Vec<AnnouncementReply>,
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
    pub department: Option<String>,
    pub semester: Option<String>,
    pub description: Option<String>,
}

#[derive(Debug, Deserialize)]
pub struct UpdateClassroomRequest {
    pub name: Option<String>,
    pub subject: Option<String>,
    pub department: Option<String>,
    pub semester: Option<String>,
    pub description: Option<String>,
    pub archived: Option<bool>,
}

#[derive(Debug, Deserialize)]
pub struct JoinClassroomRequest {
    pub code: String,
}

#[derive(Debug, Deserialize)]
pub struct CreateAnnouncementRequest {
    pub message: String,
    pub pinned: Option<bool>,
    pub attachment_tag: Option<String>,
}

#[derive(Debug, Deserialize)]
pub struct UpdateAnnouncementRequest {
    pub message: Option<String>,
    pub pinned: Option<bool>,
}

#[derive(Debug, Deserialize)]
pub struct ReactAnnouncementRequest {
    pub emoji: String,
}

#[derive(Debug, Deserialize)]
pub struct ReplyAnnouncementRequest {
    pub content: String,
}

#[derive(Debug, Deserialize)]
pub struct UpdateAssignmentRequest {
    pub title: Option<String>,
    pub description: Option<String>,
    pub due_date: Option<String>,
    pub max_points: Option<i64>,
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

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct ClassroomMaterialDoc {
    #[serde(rename = "_id")]
    pub id: String,
    pub classroom_id: String,
    pub title: String,
    pub kind: String,
    pub url_or_content: String,
    pub uploaded_by: String,
    pub created_at: DateTime<Utc>,
}

#[derive(Debug, Deserialize)]
pub struct InviteStudentRequest {
    pub student_email: String,
}

#[derive(Debug, Deserialize)]
pub struct CreateMaterialRequest {
    pub title: String,
    pub kind: String,
    pub url_or_content: String,
}

#[derive(Debug, Clone, Serialize)]
pub struct ClassroomStudentDto {
    pub id: String,
    pub name: String,
    pub email: String,
    pub department: String,
    pub xp: i64,
    pub level: i64,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct ClassroomMessageDoc {
    #[serde(rename = "_id")]
    pub id: String,
    pub classroom_id: String,
    pub sender_id: String,
    pub sender_name: String,
    pub sender_role: String,
    pub content: String,
    pub created_at: DateTime<Utc>,
}

#[derive(Debug, Deserialize)]
pub struct SendClassroomMessageRequest {
    pub content: String,
}

#[derive(Debug, Clone, Serialize)]
pub struct ClassroomPersonDto {
    pub id: String,
    pub name: String,
    pub role: String,
    pub department: String,
}

#[derive(Debug, Clone, Serialize)]
pub struct HodClassroomDto {
    pub id: String,
    pub name: String,
    pub code: String,
    pub department: String,
    pub semester: String,
    pub archived: bool,
    pub faculty_id: String,
    pub faculty_name: String,
    pub faculty_email: String,
    pub student_count: usize,
    pub assignment_count: usize,
    pub pending_grading_count: usize,
    pub is_duplicate_name: bool,
}

#[derive(Debug, Deserialize)]
pub struct ReassignClassroomRequest {
    pub faculty_id: String,
}

use chrono::{DateTime, Utc};
use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct AttendanceEntry {
    pub student_id: String,
    pub student_name: String,
    pub present: bool,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct AttendanceSessionDoc {
    #[serde(rename = "_id")]
    pub id: String,
    pub classroom_id: String,
    pub faculty_id: String,
    pub date_key: String,
    pub topic: String,
    pub entries: Vec<AttendanceEntry>,
    pub created_at: DateTime<Utc>,
}

#[derive(Debug, Deserialize)]
pub struct MarkAttendanceRequest {
    pub classroom_id: String,
    pub date_key: String,
    pub topic: String,
    pub entries: Vec<AttendanceEntry>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct ScheduleSlotDoc {
    #[serde(rename = "_id")]
    pub id: String,
    pub faculty_id: String,
    pub day: String,
    pub time_slot: String,
    pub subject: String,
    pub room: String,
    pub session_type: String,
}

#[derive(Debug, Deserialize)]
pub struct CreateScheduleRequest {
    pub day: String,
    pub time_slot: String,
    pub subject: String,
    pub room: String,
    pub session_type: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct InternalMarkDoc {
    #[serde(rename = "_id")]
    pub id: String,
    pub classroom_id: String,
    pub student_id: String,
    pub student_name: String,
    pub exam_type: String,
    pub marks: i64,
    pub max_marks: i64,
    pub recorded_by: String,
    pub updated_at: DateTime<Utc>,
}

#[derive(Debug, Deserialize)]
pub struct RecordMarkRequest {
    pub classroom_id: String,
    pub student_id: String,
    pub student_name: String,
    pub exam_type: String,
    pub marks: i64,
    pub max_marks: i64,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct LeaveRequestDoc {
    #[serde(rename = "_id")]
    pub id: String,
    pub requester_id: String,
    pub requester_name: String,
    pub requester_role: String,
    pub leave_type: String,
    pub dates: String,
    pub reason: String,
    pub status: String,
    pub remarks: String,
    pub created_at: DateTime<Utc>,
}

#[derive(Debug, Deserialize)]
pub struct CreateLeaveRequest {
    pub leave_type: String,
    pub dates: String,
    pub reason: String,
}

#[derive(Debug, Deserialize)]
pub struct ReviewLeaveRequest {
    pub approved: bool,
    pub remarks: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct FacultyCommunityDoc {
    #[serde(rename = "_id")]
    pub id: String,
    pub name: String,
    pub description: String,
    pub faculty_id: String,
    pub faculty_name: String,
    pub status: String,
    pub created_at: DateTime<Utc>,
}

#[derive(Debug, Deserialize)]
pub struct CreateCommunityRequest {
    pub name: String,
    pub description: String,
}

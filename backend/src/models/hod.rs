use chrono::{DateTime, Utc};
use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct HodApprovalDoc {
    #[serde(rename = "_id")]
    pub id: String,
    pub title: String,
    pub category: String,
    pub requester_id: String,
    pub requester_name: String,
    pub priority: String,
    pub status: String,
    pub details: String,
    pub remarks: String,
    pub reference_id: Option<String>,
    pub created_at: DateTime<Utc>,
}

#[derive(Debug, Deserialize)]
pub struct CreateApprovalRequest {
    pub title: String,
    pub category: String,
    pub priority: Option<String>,
    pub details: String,
}

#[derive(Debug, Deserialize)]
pub struct ApprovalActionRequest {
    pub approved: bool,
    pub remarks: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct HodCourseDoc {
    #[serde(rename = "_id")]
    pub id: String,
    pub code: String,
    pub title: String,
    pub credits: i32,
    pub semester: i32,
    pub course_type: String,
    pub faculty_name: String,
    pub status: String,
}

#[derive(Debug, Deserialize)]
pub struct CreateCourseRequest {
    pub code: String,
    pub title: String,
    pub credits: i32,
    pub semester: i32,
    pub course_type: String,
    pub faculty_name: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct SyllabusTopicDoc {
    #[serde(rename = "_id")]
    pub id: String,
    pub course_code: String,
    pub unit_number: i32,
    pub topic: String,
    pub status: String,
}

#[derive(Debug, Deserialize)]
pub struct AddSyllabusTopicRequest {
    pub unit_number: i32,
    pub topic: String,
    pub status: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct HodResourceDoc {
    #[serde(rename = "_id")]
    pub id: String,
    pub name: String,
    pub specs: String,
    pub asset_tag: String,
    pub category: String,
    pub location: String,
    pub status: String,
    pub updated_at: DateTime<Utc>,
}

#[derive(Debug, Deserialize)]
pub struct CreateResourceRequest {
    pub name: String,
    pub specs: String,
    pub asset_tag: String,
    pub category: String,
    pub location: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct MaintenanceLogDoc {
    #[serde(rename = "_id")]
    pub id: String,
    pub resource_id: String,
    pub issue: String,
    pub status: String,
    pub reported_by: String,
    pub created_at: DateTime<Utc>,
}

#[derive(Debug, Deserialize)]
pub struct CreateMaintenanceRequest {
    pub resource_id: String,
    pub issue: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct SoftwareLicenseDoc {
    #[serde(rename = "_id")]
    pub id: String,
    pub software_name: String,
    pub seats: i32,
    pub expiry_date: String,
    pub status: String,
}

#[derive(Debug, Deserialize)]
pub struct CreateLicenseRequest {
    pub software_name: String,
    pub seats: i32,
    pub expiry_date: String,
}

#[derive(Debug, Serialize)]
pub struct HodDashboardStatsDto {
    pub total_students: u64,
    pub total_faculty: u64,
    pub pending_approvals: u64,
    pub total_courses: u64,
    pub total_resources: u64,
    pub active_classrooms: u64,
}

use serde::Serialize;

#[derive(Debug, Clone, Serialize)]
pub struct StudentClassroomAttendanceDto {
    pub classroom_id: String,
    pub classroom_name: String,
    pub attended: u64,
    pub total: u64,
    pub percent: f64,
    pub status: String, // "SAFE" or "LOW"
}

#[derive(Debug, Clone, Serialize)]
pub struct StudentAttendanceSummaryDto {
    pub overall_attended: u64,
    pub overall_total: u64,
    pub overall_percent: f64,
    pub classrooms: Vec<StudentClassroomAttendanceDto>,
}

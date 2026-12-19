use mongodb::Database;
use uuid::Uuid;

use crate::core::{error::AppError, time::now_utc};
use crate::models::faculty::{
    AttendanceSessionDoc, CreateCommunityRequest, CreateLeaveRequest, CreateScheduleRequest,
    FacultyCommunityDoc, InternalMarkDoc, LeaveRequestDoc, MarkAttendanceRequest,
    RecordMarkRequest, ScheduleSlotDoc,
};
use crate::models::hod::HodApprovalDoc;
use crate::repositories::{
    attendance_repo::AttendanceRepo, classroom_repo::ClassroomRepo, faculty_repo::FacultyRepo,
    hod_approval_repo::HodApprovalRepo, user_repo::UserRepo,
};

pub struct AttendanceService;

impl AttendanceService {
    pub async fn mark_attendance(
        db: &Database,
        faculty_id: &str,
        req: MarkAttendanceRequest,
    ) -> Result<AttendanceSessionDoc, AppError> {
        let cls = ClassroomRepo::find_by_id(db, &req.classroom_id)
            .await?
            .ok_or_else(|| AppError::NotFound("Classroom not found".to_string()))?;
        if cls.faculty_id != faculty_id {
            return Err(AppError::Forbidden(
                "Only the classroom faculty can mark attendance".to_string(),
            ));
        }
        if req.entries.is_empty() {
            return Err(AppError::BadRequest("Attendance entries cannot be empty".to_string()));
        }

        let session = AttendanceSessionDoc {
            id: format!("att-{}", Uuid::new_v4()),
            classroom_id: req.classroom_id,
            faculty_id: faculty_id.to_string(),
            date_key: req.date_key.trim().to_string(),
            topic: req.topic.trim().to_string(),
            entries: req.entries,
            created_at: now_utc(),
        };
        AttendanceRepo::insert(db, &session).await?;
        Ok(session)
    }

    pub async fn list_attendance(
        db: &Database,
        faculty_id: &str,
        classroom_id: &str,
    ) -> Result<Vec<AttendanceSessionDoc>, AppError> {
        let cls = ClassroomRepo::find_by_id(db, classroom_id)
            .await?
            .ok_or_else(|| AppError::NotFound("Classroom not found".to_string()))?;
        if cls.faculty_id != faculty_id {
            return Err(AppError::Forbidden(
                "Only the classroom faculty can view attendance".to_string(),
            ));
        }
        AttendanceRepo::list_for_classroom(db, classroom_id).await
    }

    pub async fn list_schedule(
        db: &Database,
        faculty_id: &str,
    ) -> Result<Vec<ScheduleSlotDoc>, AppError> {
        FacultyRepo::list_schedule(db, faculty_id).await
    }

    pub async fn add_schedule_slot(
        db: &Database,
        faculty_id: &str,
        req: CreateScheduleRequest,
    ) -> Result<ScheduleSlotDoc, AppError> {
        let slot = ScheduleSlotDoc {
            id: format!("sch-{}", Uuid::new_v4()),
            faculty_id: faculty_id.to_string(),
            day: req.day.trim().to_string(),
            time_slot: req.time_slot.trim().to_string(),
            subject: req.subject.trim().to_string(),
            room: req.room.trim().to_string(),
            session_type: req.session_type.trim().to_string(),
        };
        FacultyRepo::insert_schedule(db, &slot).await?;
        Ok(slot)
    }

    pub async fn record_mark(
        db: &Database,
        faculty_id: &str,
        req: RecordMarkRequest,
    ) -> Result<InternalMarkDoc, AppError> {
        let cls = ClassroomRepo::find_by_id(db, &req.classroom_id)
            .await?
            .ok_or_else(|| AppError::NotFound("Classroom not found".to_string()))?;
        if cls.faculty_id != faculty_id {
            return Err(AppError::Forbidden(
                "Only the classroom faculty can record marks".to_string(),
            ));
        }
        if req.max_marks <= 0 || req.marks < 0 || req.marks > req.max_marks {
            return Err(AppError::BadRequest("Invalid marks range".to_string()));
        }
        let mark = InternalMarkDoc {
            id: format!("mk-{}", Uuid::new_v4()),
            classroom_id: req.classroom_id,
            student_id: req.student_id,
            student_name: req.student_name.trim().to_string(),
            exam_type: req.exam_type.trim().to_string(),
            marks: req.marks,
            max_marks: req.max_marks,
            recorded_by: faculty_id.to_string(),
            updated_at: now_utc(),
        };
        FacultyRepo::upsert_mark(db, &mark).await?;
        Ok(mark)
    }

    pub async fn list_marks_for_viewer(
        db: &Database,
        viewer_id: &str,
        viewer_is_hod_or_admin: bool,
        classroom_id: &str,
    ) -> Result<Vec<InternalMarkDoc>, AppError> {
        let cls = ClassroomRepo::find_by_id(db, classroom_id)
            .await?
            .ok_or_else(|| AppError::NotFound("Classroom not found".to_string()))?;
        if cls.faculty_id == viewer_id || viewer_is_hod_or_admin {
            return FacultyRepo::list_marks_for_classroom(db, classroom_id).await;
        }
        if cls.student_ids.iter().any(|sid| sid == viewer_id) {
            let all = FacultyRepo::list_marks_for_classroom(db, classroom_id).await?;
            return Ok(all
                .into_iter()
                .filter(|m| m.student_id == viewer_id)
                .collect());
        }
        Err(AppError::Forbidden(
            "You do not have access to marks for this classroom".to_string(),
        ))
    }

    pub async fn list_leaves(
        db: &Database,
        requester_id: Option<&str>,
    ) -> Result<Vec<LeaveRequestDoc>, AppError> {
        FacultyRepo::list_leaves(db, requester_id).await
    }

    pub async fn review_leave(
        db: &Database,
        reviewer_is_hod_or_admin: bool,
        leave_id: &str,
        approved: bool,
        remarks: &str,
    ) -> Result<LeaveRequestDoc, AppError> {
        let existing = FacultyRepo::find_leave(db, leave_id)
            .await?
            .ok_or_else(|| AppError::NotFound("Leave request not found".to_string()))?;
        if existing.requester_role != "STUDENT" && !reviewer_is_hod_or_admin {
            return Err(AppError::Forbidden(
                "Only HOD/Admin can review faculty leave requests".to_string(),
            ));
        }
        if existing.status != "PENDING" {
            return Err(AppError::Conflict("Leave request already reviewed".to_string()));
        }
        let status = if approved { "APPROVED" } else { "REJECTED" };
        FacultyRepo::update_leave_status(db, leave_id, status, remarks.trim())
            .await?
            .ok_or_else(|| AppError::Conflict("Leave request already reviewed".to_string()))
    }

    pub async fn list_communities(db: &Database) -> Result<Vec<FacultyCommunityDoc>, AppError> {
        FacultyRepo::list_communities(db).await
    }

    pub async fn submit_leave(
        db: &Database,
        user_id: &str,
        req: CreateLeaveRequest,
    ) -> Result<LeaveRequestDoc, AppError> {
        let user = UserRepo::find_by_id(db, user_id)
            .await?
            .ok_or_else(|| AppError::NotFound("User not found".to_string()))?;

        let leave = LeaveRequestDoc {
            id: format!("lv-{}", Uuid::new_v4()),
            requester_id: user.id.clone(),
            requester_name: user.name.clone(),
            requester_role: user.role.as_str().to_string(),
            leave_type: req.leave_type.trim().to_string(),
            dates: req.dates.trim().to_string(),
            reason: req.reason.trim().to_string(),
            status: "PENDING".to_string(),
            remarks: String::new(),
            created_at: now_utc(),
        };
        FacultyRepo::insert_leave(db, &leave).await?;

        // Escalate faculty leaves to HOD approvals automatically
        if user.role.as_str() == "FACULTY" {
            let _ = HodApprovalRepo::insert(
                db,
                &HodApprovalDoc {
                    id: format!("ha-{}", Uuid::new_v4()),
                    title: format!("Faculty Leave ({}) — {}", leave.leave_type, leave.dates),
                    category: "Faculty Leave".to_string(),
                    requester_id: user.id,
                    requester_name: user.name,
                    priority: "HIGH".to_string(),
                    status: "PENDING".to_string(),
                    details: leave.reason.clone(),
                    remarks: String::new(),
                    reference_id: Some(leave.id.clone()),
                    created_at: now_utc(),
                },
            )
            .await;
        }
        Ok(leave)
    }

    pub async fn create_community(
        db: &Database,
        faculty_id: &str,
        req: CreateCommunityRequest,
    ) -> Result<FacultyCommunityDoc, AppError> {
        let user = UserRepo::find_by_id(db, faculty_id)
            .await?
            .ok_or_else(|| AppError::NotFound("Faculty not found".to_string()))?;

        let comm = FacultyCommunityDoc {
            id: format!("fc-{}", Uuid::new_v4()),
            name: req.name.trim().to_string(),
            description: req.description.trim().to_string(),
            faculty_id: user.id.clone(),
            faculty_name: user.name.clone(),
            status: "PENDING_HOD".to_string(),
            created_at: now_utc(),
        };
        FacultyRepo::insert_community(db, &comm).await?;

        let _ = HodApprovalRepo::insert(
            db,
            &HodApprovalDoc {
                id: format!("ha-{}", Uuid::new_v4()),
                title: format!("Request to Create Community: {}", comm.name),
                category: "Faculty Community".to_string(),
                requester_id: user.id,
                requester_name: user.name,
                priority: "MEDIUM".to_string(),
                status: "PENDING".to_string(),
                details: comm.description.clone(),
                remarks: String::new(),
                reference_id: Some(comm.id.clone()),
                created_at: now_utc(),
            },
        )
        .await;

        Ok(comm)
    }
}

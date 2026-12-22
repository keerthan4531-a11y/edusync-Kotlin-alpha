use std::collections::HashMap;

use mongodb::{bson::doc, Database};
use uuid::Uuid;

use crate::core::{error::AppError, time::now_utc};
use crate::models::classroom::{
    AnnouncementDoc, AnnouncementReaction, AnnouncementReply, AssignmentDoc, ClassroomDoc,
    ClassroomDto, ClassroomInviteDoc, ClassroomMaterialDoc, ClassroomPersonDto, HodClassroomDto,
    ReactAnnouncementRequest, ReassignClassroomRequest, ReplyAnnouncementRequest,
    UpdateAnnouncementRequest, UpdateAssignmentRequest, UpdateClassroomRequest,
};
use crate::repositories::{
    assignment_repo::AssignmentRepo, attendance_repo::AttendanceRepo,
    classroom_repo::ClassroomRepo, user_repo::UserRepo,
};
use crate::services::notif_service::NotifService;
use crate::ws::hub::{WsEvent, WsHub};

pub struct ClassroomMgmtService;

impl ClassroomMgmtService {
    pub async fn enrich_dto(
        db: &Database,
        cls: ClassroomDoc,
        student_id_for_attendance: Option<&str>,
    ) -> ClassroomDto {
        let mut dto = ClassroomDto::from(cls.clone());
        dto.assignment_count = AssignmentRepo::count_assignments_for_classroom(db, &cls.id)
            .await
            .unwrap_or(0);
        dto.pending_grading_count = AssignmentRepo::count_ungraded_for_classroom(db, &cls.id)
            .await
            .unwrap_or(0);
        dto.pending_invite_count = ClassroomRepo::count_invites_for_classroom(db, &cls.id)
            .await
            .unwrap_or(0);
        if let Some(sid) = student_id_for_attendance {
            if let Ok(sessions) = AttendanceRepo::list_for_classroom(db, &cls.id).await {
                let mut total = 0i64;
                let mut present = 0i64;
                for ses in sessions {
                    for e in ses.entries {
                        if e.student_id == sid {
                            total += 1;
                            if e.present {
                                present += 1;
                            }
                        }
                    }
                }
                if total > 0 {
                    dto.attendance_percent = Some(((present * 100) + total / 2) / total);
                }
            }
        }
        dto
    }

    pub async fn update_classroom(
        db: &Database,
        faculty_id: &str,
        classroom_id: &str,
        req: UpdateClassroomRequest,
    ) -> Result<ClassroomDto, AppError> {
        let cls = ClassroomRepo::find_by_id(db, classroom_id)
            .await?
            .ok_or_else(|| AppError::NotFound("Classroom not found".to_string()))?;
        if cls.faculty_id != faculty_id {
            return Err(AppError::Forbidden("Not your classroom".to_string()));
        }
        let mut set_doc = mongodb::bson::Document::new();
        if let Some(name) = req.name {
            let clean = name.trim();
            if clean.len() < 2 {
                return Err(AppError::BadRequest("Classroom name is too short".to_string()));
            }
            set_doc.insert("name", clean.to_string());
        }
        if let Some(subject) = req.subject {
            set_doc.insert("subject", subject.trim().to_string());
        }
        if let Some(dept) = req.department {
            set_doc.insert("department", dept.trim().to_string());
        }
        if let Some(sem) = req.semester {
            set_doc.insert("semester", sem.trim().to_string());
        }
        if let Some(desc) = req.description {
            set_doc.insert("description", desc.trim().to_string());
        }
        if let Some(archived) = req.archived {
            set_doc.insert("archived", archived);
        }
        if set_doc.is_empty() {
            return Ok(Self::enrich_dto(db, cls, None).await);
        }
        let updated = ClassroomRepo::update_classroom_fields(db, classroom_id, set_doc)
            .await?
            .ok_or_else(|| AppError::NotFound("Classroom not found".to_string()))?;
        Ok(Self::enrich_dto(db, updated, None).await)
    }

    pub async fn regenerate_code(
        db: &Database,
        faculty_id: &str,
        classroom_id: &str,
    ) -> Result<ClassroomDto, AppError> {
        let cls = ClassroomRepo::find_by_id(db, classroom_id)
            .await?
            .ok_or_else(|| AppError::NotFound("Classroom not found".to_string()))?;
        if cls.faculty_id != faculty_id {
            return Err(AppError::Forbidden("Not your classroom".to_string()));
        }
        for _ in 0..5 {
            let raw = Uuid::new_v4().to_string().replace('-', "");
            let new_code = raw[..6].to_uppercase();
            match ClassroomRepo::update_classroom_fields(
                db,
                classroom_id,
                doc! { "code": &new_code },
            )
            .await
            {
                Ok(Some(updated)) => return Ok(Self::enrich_dto(db, updated, None).await),
                Ok(None) => return Err(AppError::NotFound("Classroom not found".to_string())),
                Err(AppError::Database(err)) if err.to_string().contains("E11000") => continue,
                Err(err) => return Err(err),
            }
        }
        Err(AppError::Internal("Could not generate a unique code".to_string()))
    }

    pub async fn delete_classroom(
        db: &Database,
        faculty_id: &str,
        classroom_id: &str,
    ) -> Result<(), AppError> {
        let cls = ClassroomRepo::find_by_id(db, classroom_id)
            .await?
            .ok_or_else(|| AppError::NotFound("Classroom not found".to_string()))?;
        if cls.faculty_id != faculty_id {
            return Err(AppError::Forbidden("Not your classroom".to_string()));
        }
        ClassroomRepo::delete_classroom_cascade(db, classroom_id).await
    }

    pub async fn leave_classroom(
        db: &Database,
        student_id: &str,
        classroom_id: &str,
    ) -> Result<(), AppError> {
        let cls = ClassroomRepo::find_by_id(db, classroom_id)
            .await?
            .ok_or_else(|| AppError::NotFound("Classroom not found".to_string()))?;
        if !cls.student_ids.iter().any(|s| s == student_id) {
            return Err(AppError::BadRequest("You are not enrolled in this classroom".to_string()));
        }
        ClassroomRepo::remove_student(db, classroom_id, student_id).await
    }

    pub async fn update_announcement(
        db: &Database,
        faculty_id: &str,
        announcement_id: &str,
        req: UpdateAnnouncementRequest,
    ) -> Result<AnnouncementDoc, AppError> {
        let mut ann = ClassroomRepo::find_announcement(db, announcement_id)
            .await?
            .ok_or_else(|| AppError::NotFound("Announcement not found".to_string()))?;
        let cls = ClassroomRepo::find_by_id(db, &ann.classroom_id)
            .await?
            .ok_or_else(|| AppError::NotFound("Classroom not found".to_string()))?;
        if cls.faculty_id != faculty_id {
            return Err(AppError::Forbidden("Only classroom faculty can edit announcements".to_string()));
        }
        if let Some(msg) = req.message {
            let trimmed = msg.trim();
            if trimmed.is_empty() {
                return Err(AppError::BadRequest("Announcement cannot be empty".to_string()));
            }
            ann.message = trimmed.to_string();
        }
        if let Some(pinned) = req.pinned {
            ann.pinned = pinned;
        }
        ClassroomRepo::replace_announcement(db, &ann).await?;
        Ok(ann)
    }

    pub async fn delete_announcement(
        db: &Database,
        faculty_id: &str,
        announcement_id: &str,
    ) -> Result<(), AppError> {
        let ann = ClassroomRepo::find_announcement(db, announcement_id)
            .await?
            .ok_or_else(|| AppError::NotFound("Announcement not found".to_string()))?;
        let cls = ClassroomRepo::find_by_id(db, &ann.classroom_id)
            .await?
            .ok_or_else(|| AppError::NotFound("Classroom not found".to_string()))?;
        if cls.faculty_id != faculty_id {
            return Err(AppError::Forbidden("Only classroom faculty can delete announcements".to_string()));
        }
        ClassroomRepo::delete_announcement(db, announcement_id).await
    }

    pub async fn toggle_reaction(
        db: &Database,
        ws_hub: &WsHub,
        user_id: &str,
        announcement_id: &str,
        req: ReactAnnouncementRequest,
    ) -> Result<AnnouncementDoc, AppError> {
        let emoji = req.emoji.trim();
        if !matches!(emoji, "👍" | "❤️" | "👏" | "🎉" | "❓") {
            return Err(AppError::BadRequest("Unsupported reaction".to_string()));
        }
        let mut ann = ClassroomRepo::find_announcement(db, announcement_id)
            .await?
            .ok_or_else(|| AppError::NotFound("Announcement not found".to_string()))?;
        let cls = ClassroomRepo::find_by_id(db, &ann.classroom_id)
            .await?
            .ok_or_else(|| AppError::NotFound("Classroom not found".to_string()))?;
        if cls.faculty_id != user_id && !cls.student_ids.iter().any(|s| s == user_id) {
            return Err(AppError::Forbidden("Not a member of this classroom".to_string()));
        }

        if let Some(bucket) = ann.reactions.iter_mut().find(|r| r.emoji == emoji) {
            if bucket.user_ids.iter().any(|u| u == user_id) {
                bucket.user_ids.retain(|u| u != user_id);
            } else {
                bucket.user_ids.push(user_id.to_string());
            }
        } else {
            ann.reactions.push(AnnouncementReaction {
                emoji: emoji.to_string(),
                user_ids: vec![user_id.to_string()],
            });
        }
        ann.reactions.retain(|r| !r.user_ids.is_empty());
        ClassroomRepo::replace_announcement(db, &ann).await?;

        let event = WsEvent {
            event_type: "ANNOUNCEMENT_UPDATED".to_string(),
            payload: serde_json::json!({ "classroom_id": cls.id, "announcement_id": ann.id }),
        };
        ws_hub.send_to_user(&cls.faculty_id, event.clone()).await;
        for sid in &cls.student_ids {
            ws_hub.send_to_user(sid, event.clone()).await;
        }
        Ok(ann)
    }

    pub async fn reply_announcement(
        db: &Database,
        ws_hub: &WsHub,
        user_id: &str,
        announcement_id: &str,
        req: ReplyAnnouncementRequest,
    ) -> Result<AnnouncementDoc, AppError> {
        let content = req.content.trim();
        if content.is_empty() {
            return Err(AppError::BadRequest("Reply cannot be empty".to_string()));
        }
        let mut ann = ClassroomRepo::find_announcement(db, announcement_id)
            .await?
            .ok_or_else(|| AppError::NotFound("Announcement not found".to_string()))?;
        let cls = ClassroomRepo::find_by_id(db, &ann.classroom_id)
            .await?
            .ok_or_else(|| AppError::NotFound("Classroom not found".to_string()))?;
        if cls.faculty_id != user_id && !cls.student_ids.iter().any(|s| s == user_id) {
            return Err(AppError::Forbidden("Not a member of this classroom".to_string()));
        }
        let user = UserRepo::find_by_id(db, user_id)
            .await?
            .ok_or_else(|| AppError::NotFound("User not found".to_string()))?;
        let reply = AnnouncementReply {
            id: format!("rep-{}", Uuid::new_v4()),
            author_id: user.id.clone(),
            author_name: user.name.clone(),
            author_role: user.role.as_str().to_string(),
            content: content.to_string(),
            created_at: now_utc(),
        };
        ann.replies.push(reply);
        ClassroomRepo::replace_announcement(db, &ann).await?;

        let mut recipients = cls.student_ids.clone();
        recipients.push(cls.faculty_id.clone());
        let preview: String = content.chars().take(100).collect();
        NotifService::notify_many(
            db,
            ws_hub,
            &recipients,
            Some(user_id),
            format!("Reply in {}", cls.name),
            format!("{}: {preview}", user.name),
            "CLASSROOM",
            "ANNOUNCEMENT_REPLY",
            serde_json::json!({ "classroom_id": cls.id, "announcement_id": ann.id }),
        )
        .await;
        Ok(ann)
    }

    pub async fn update_assignment(
        db: &Database,
        faculty_id: &str,
        assignment_id: &str,
        req: UpdateAssignmentRequest,
    ) -> Result<AssignmentDoc, AppError> {
        let asg = AssignmentRepo::find_assignment(db, assignment_id)
            .await?
            .ok_or_else(|| AppError::NotFound("Assignment not found".to_string()))?;
        let cls = ClassroomRepo::find_by_id(db, &asg.classroom_id)
            .await?
            .ok_or_else(|| AppError::NotFound("Classroom not found".to_string()))?;
        if cls.faculty_id != faculty_id {
            return Err(AppError::Forbidden("Only classroom faculty can edit assignments".to_string()));
        }
        let mut set_doc = mongodb::bson::Document::new();
        if let Some(t) = req.title {
            let trimmed = t.trim();
            if !trimmed.is_empty() {
                set_doc.insert("title", trimmed.to_string());
            }
        }
        if let Some(d) = req.description {
            set_doc.insert("description", d.trim().to_string());
        }
        if let Some(due) = req.due_date {
            set_doc.insert("due_date", due.trim().to_string());
        }
        if let Some(mp) = req.max_points {
            set_doc.insert("max_points", mp.clamp(10, 500));
        }
        if set_doc.is_empty() {
            return Ok(asg);
        }
        AssignmentRepo::update_assignment_fields(db, assignment_id, set_doc)
            .await?
            .ok_or_else(|| AppError::NotFound("Assignment not found".to_string()))
    }

    pub async fn delete_assignment(
        db: &Database,
        faculty_id: &str,
        assignment_id: &str,
    ) -> Result<(), AppError> {
        let asg = AssignmentRepo::find_assignment(db, assignment_id)
            .await?
            .ok_or_else(|| AppError::NotFound("Assignment not found".to_string()))?;
        let cls = ClassroomRepo::find_by_id(db, &asg.classroom_id)
            .await?
            .ok_or_else(|| AppError::NotFound("Classroom not found".to_string()))?;
        if cls.faculty_id != faculty_id {
            return Err(AppError::Forbidden("Only classroom faculty can delete assignments".to_string()));
        }
        AssignmentRepo::delete_assignment_cascade(db, assignment_id).await
    }

    pub async fn unsubmit_assignment(
        db: &Database,
        student_id: &str,
        assignment_id: &str,
    ) -> Result<(), AppError> {
        let existing = AssignmentRepo::find_submission_for_student(db, assignment_id, student_id)
            .await?
            .ok_or_else(|| AppError::NotFound("Submission not found".to_string()))?;
        if existing.status == "GRADED" {
            return Err(AppError::BadRequest(
                "Graded submissions cannot be unsubmitted".to_string(),
            ));
        }
        AssignmentRepo::delete_submission_for_student(db, assignment_id, student_id).await
    }

    pub async fn delete_material(
        db: &Database,
        faculty_id: &str,
        material_id: &str,
    ) -> Result<(), AppError> {
        let mat = ClassroomRepo::find_material(db, material_id)
            .await?
            .ok_or_else(|| AppError::NotFound("Material not found".to_string()))?;
        let cls = ClassroomRepo::find_by_id(db, &mat.classroom_id)
            .await?
            .ok_or_else(|| AppError::NotFound("Classroom not found".to_string()))?;
        if cls.faculty_id != faculty_id {
            return Err(AppError::Forbidden("Not your classroom".to_string()));
        }
        ClassroomRepo::delete_material(db, material_id).await
    }

    pub async fn list_materials_for_member(
        db: &Database,
        user_id: &str,
        classroom_id: &str,
    ) -> Result<Vec<ClassroomMaterialDoc>, AppError> {
        let cls = ClassroomRepo::find_by_id(db, classroom_id)
            .await?
            .ok_or_else(|| AppError::NotFound("Classroom not found".to_string()))?;
        if cls.faculty_id != user_id && !cls.student_ids.iter().any(|s| s == user_id) {
            return Err(AppError::Forbidden("Not a member of this classroom".to_string()));
        }
        ClassroomRepo::list_materials(db, classroom_id).await
    }

    /// Safe classmate roster for students (hides classmate emails per privacy rule).
    pub async fn list_people_for_member(
        db: &Database,
        user_id: &str,
        classroom_id: &str,
    ) -> Result<Vec<ClassroomPersonDto>, AppError> {
        let cls = ClassroomRepo::find_by_id(db, classroom_id)
            .await?
            .ok_or_else(|| AppError::NotFound("Classroom not found".to_string()))?;
        if cls.faculty_id != user_id && !cls.student_ids.iter().any(|s| s == user_id) {
            return Err(AppError::Forbidden("Not a member of this classroom".to_string()));
        }
        let mut people = Vec::new();
        people.push(ClassroomPersonDto {
            id: cls.faculty_id.clone(),
            name: cls.faculty_name.clone(),
            role: "FACULTY".to_string(),
            department: if cls.department.is_empty() {
                cls.subject.clone()
            } else {
                cls.department.clone()
            },
        });
        for sid in &cls.student_ids {
            if let Some(u) = UserRepo::find_by_id(db, sid).await? {
                people.push(ClassroomPersonDto {
                    id: u.id,
                    name: u.name,
                    role: "STUDENT".to_string(),
                    department: u.department_name,
                });
            }
        }
        Ok(people)
    }

    pub async fn list_invites_for_faculty(
        db: &Database,
        faculty_id: &str,
        classroom_id: &str,
    ) -> Result<Vec<ClassroomInviteDoc>, AppError> {
        let cls = ClassroomRepo::find_by_id(db, classroom_id)
            .await?
            .ok_or_else(|| AppError::NotFound("Classroom not found".to_string()))?;
        if cls.faculty_id != faculty_id {
            return Err(AppError::Forbidden("Not your classroom".to_string()));
        }
        ClassroomRepo::list_invites_for_classroom(db, classroom_id).await
    }

    pub async fn cancel_invite(
        db: &Database,
        faculty_id: &str,
        invite_id: &str,
    ) -> Result<(), AppError> {
        let inv = ClassroomRepo::find_invite_by_id(db, invite_id)
            .await?
            .ok_or_else(|| AppError::NotFound("Invite not found".to_string()))?;
        let cls = ClassroomRepo::find_by_id(db, &inv.classroom_id)
            .await?
            .ok_or_else(|| AppError::NotFound("Classroom not found".to_string()))?;
        if cls.faculty_id != faculty_id {
            return Err(AppError::Forbidden("Not your classroom".to_string()));
        }
        ClassroomRepo::delete_invite_by_id(db, invite_id).await
    }

    pub async fn hod_list_classrooms(db: &Database) -> Result<Vec<HodClassroomDto>, AppError> {
        let all = ClassroomRepo::list_all_classrooms(db).await?;
        let mut counts: HashMap<String, usize> = HashMap::new();
        for c in &all {
            if !c.archived {
                let key = format!("{}::{}", c.name.trim().to_lowercase(), c.semester.trim().to_lowercase());
                *counts.entry(key).or_insert(0) += 1;
            }
        }
        let mut out = Vec::with_capacity(all.len());
        for c in all {
            let key = format!("{}::{}", c.name.trim().to_lowercase(), c.semester.trim().to_lowercase());
            let dup = !c.archived && counts.get(&key).copied().unwrap_or(0) > 1;
            let asg_cnt = AssignmentRepo::count_assignments_for_classroom(db, &c.id)
                .await
                .unwrap_or(0);
            let pending_cnt = AssignmentRepo::count_ungraded_for_classroom(db, &c.id)
                .await
                .unwrap_or(0);
            out.push(HodClassroomDto {
                id: c.id,
                name: c.name,
                code: c.code,
                department: if c.department.is_empty() {
                    c.subject
                } else {
                    c.department
                },
                semester: c.semester,
                archived: c.archived,
                faculty_id: c.faculty_id,
                faculty_name: c.faculty_name,
                faculty_email: c.faculty_email,
                student_count: c.student_ids.len(),
                assignment_count: asg_cnt,
                pending_grading_count: pending_cnt,
                is_duplicate_name: dup,
            });
        }
        Ok(out)
    }

    pub async fn hod_reassign_faculty(
        db: &Database,
        classroom_id: &str,
        req: ReassignClassroomRequest,
    ) -> Result<ClassroomDto, AppError> {
        let faculty = UserRepo::find_by_id(db, req.faculty_id.trim())
            .await?
            .ok_or_else(|| AppError::NotFound("Target faculty not found".to_string()))?;
        let updated = ClassroomRepo::update_classroom_fields(
            db,
            classroom_id,
            doc! {
                "faculty_id": &faculty.id,
                "faculty_name": &faculty.name,
                "faculty_email": &faculty.email,
            },
        )
        .await?
        .ok_or_else(|| AppError::NotFound("Classroom not found".to_string()))?;
        Ok(Self::enrich_dto(db, updated, None).await)
    }

    pub async fn hod_set_archived(
        db: &Database,
        classroom_id: &str,
        archived: bool,
    ) -> Result<ClassroomDto, AppError> {
        let updated = ClassroomRepo::update_classroom_fields(
            db,
            classroom_id,
            doc! { "archived": archived },
        )
        .await?
        .ok_or_else(|| AppError::NotFound("Classroom not found".to_string()))?;
        Ok(Self::enrich_dto(db, updated, None).await)
    }
}

use std::collections::HashMap;

use mongodb::Database;

use crate::core::error::AppError;
use crate::models::faculty::InternalMarkDoc;
use crate::models::student_academics::{
    StudentAttendanceSummaryDto, StudentClassroomAttendanceDto,
};
use crate::repositories::{
    classroom_repo::ClassroomRepo, student_academics_repo::StudentAcademicsRepo,
};

pub struct StudentAcademicsService;

impl StudentAcademicsService {
    pub async fn attendance_summary(
        db: &Database,
        student_id: &str,
    ) -> Result<StudentAttendanceSummaryDto, AppError> {
        let enrolled = ClassroomRepo::list_for_student(db, student_id).await?;
        let name_by_id: HashMap<String, String> =
            enrolled.iter().map(|c| (c.id.clone(), c.name.clone())).collect();
        let ids: Vec<String> = enrolled.into_iter().map(|c| c.id).collect();
        let sessions = StudentAcademicsRepo::list_attendance_for_classrooms(db, &ids).await?;

        let mut counts: HashMap<String, (u64, u64)> = HashMap::new();
        for s in sessions {
            if let Some(entry) = s.entries.iter().find(|e| e.student_id == student_id) {
                let c = counts.entry(s.classroom_id).or_insert((0, 0));
                c.1 += 1;
                if entry.present {
                    c.0 += 1;
                }
            }
        }

        let mut overall_attended = 0u64;
        let mut overall_total = 0u64;
        let mut classrooms = Vec::new();

        for (cid, cname) in name_by_id {
            let (att, tot) = counts.get(&cid).copied().unwrap_or((0, 0));
            overall_attended += att;
            overall_total += tot;
            let pct = if tot == 0 {
                0.0
            } else {
                ((att as f64 / tot as f64) * 1000.0).round() / 10.0
            };
            classrooms.push(StudentClassroomAttendanceDto {
                classroom_id: cid,
                classroom_name: cname,
                attended: att,
                total: tot,
                percent: pct,
                status: if tot == 0 || pct >= 75.0 {
                    "SAFE".to_string()
                } else {
                    "LOW".to_string()
                },
            });
        }
        classrooms.sort_by(|a, b| a.classroom_name.cmp(&b.classroom_name));

        let overall_percent = if overall_total == 0 {
            0.0
        } else {
            ((overall_attended as f64 / overall_total as f64) * 1000.0).round() / 10.0
        };

        Ok(StudentAttendanceSummaryDto {
            overall_attended,
            overall_total,
            overall_percent,
            classrooms,
        })
    }

    pub async fn marks_for_student(
        db: &Database,
        student_id: &str,
    ) -> Result<Vec<InternalMarkDoc>, AppError> {
        StudentAcademicsRepo::list_marks_for_student(db, student_id).await
    }
}

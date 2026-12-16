use mongodb::{bson::doc, Database};

use crate::core::error::AppError;
use crate::models::hod::HodDashboardStatsDto;
use crate::repositories::{
    hod_approval_repo::HodApprovalRepo, hod_curriculum_repo::HodCurriculumRepo,
    hod_resource_repo::HodResourceRepo, user_repo::UserRepo,
};

pub struct HodReportService;

impl HodReportService {
    pub async fn dashboard_stats(db: &Database) -> Result<HodDashboardStatsDto, AppError> {
        let total_students = UserRepo::count_by_filter(db, doc! { "role": "STUDENT" }).await?;
        let total_faculty = UserRepo::count_by_filter(db, doc! { "role": "FACULTY" }).await?;
        let pending_approvals = HodApprovalRepo::count_pending(db).await?;
        let total_courses = HodCurriculumRepo::count_courses(db).await?;
        let total_resources = HodResourceRepo::count_resources(db).await?;
        let active_classrooms = db
            .collection::<mongodb::bson::Document>("classrooms")
            .count_documents(doc! {})
            .await?;

        Ok(HodDashboardStatsDto {
            total_students,
            total_faculty,
            pending_approvals,
            total_courses,
            total_resources,
            active_classrooms,
        })
    }

    pub async fn export_department_csv(db: &Database) -> Result<String, AppError> {
        let stats = Self::dashboard_stats(db).await?;
        Ok(format!(
            "metric,value\nstudents,{}\nfaculty,{}\npending_approvals,{}\ncourses,{}\nresources,{}\nclassrooms,{}\n",
            stats.total_students,
            stats.total_faculty,
            stats.pending_approvals,
            stats.total_courses,
            stats.total_resources,
            stats.active_classrooms
        ))
    }
}

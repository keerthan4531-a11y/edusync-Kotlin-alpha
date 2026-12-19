use mongodb::{bson::doc, Database};

use uuid::Uuid;

use crate::core::{error::AppError, time::now_utc};
use crate::models::hod::{
    AddSyllabusTopicRequest, CreateCourseRequest, CreateLicenseRequest, CreateMaintenanceRequest,
    CreateResourceRequest, HodCourseDoc, HodDashboardStatsDto, HodResourceDoc, MaintenanceLogDoc,
    SoftwareLicenseDoc, SyllabusTopicDoc,
};
use crate::repositories::{
    hod_approval_repo::HodApprovalRepo, hod_curriculum_repo::HodCurriculumRepo,
    hod_resource_repo::HodResourceRepo, user_repo::UserRepo,
};

pub struct HodReportService;

impl HodReportService {
    pub async fn list_courses(db: &Database) -> Result<Vec<HodCourseDoc>, AppError> {
        HodCurriculumRepo::list_courses(db).await
    }

    pub async fn create_course(
        db: &Database,
        req: CreateCourseRequest,
    ) -> Result<HodCourseDoc, AppError> {
        let course = HodCourseDoc {
            id: format!("crs-{}", Uuid::new_v4()),
            code: req.code.trim().to_uppercase(),
            title: req.title.trim().to_string(),
            credits: req.credits.clamp(1, 10),
            semester: req.semester.clamp(1, 8),
            course_type: req.course_type.trim().to_string(),
            faculty_name: req
                .faculty_name
                .unwrap_or_else(|| "Unassigned".to_string())
                .trim()
                .to_string(),
            status: "Active".to_string(),
        };
        HodCurriculumRepo::insert_course(db, &course).await?;
        Ok(course)
    }

    pub async fn list_syllabus(
        db: &Database,
        course_code: &str,
    ) -> Result<Vec<SyllabusTopicDoc>, AppError> {
        HodCurriculumRepo::list_syllabus(db, &course_code.to_uppercase()).await
    }

    pub async fn add_syllabus_topic(
        db: &Database,
        course_code: &str,
        req: AddSyllabusTopicRequest,
    ) -> Result<SyllabusTopicDoc, AppError> {
        let topic = SyllabusTopicDoc {
            id: format!("syl-{}", Uuid::new_v4()),
            course_code: course_code.trim().to_uppercase(),
            unit_number: req.unit_number.max(1),
            topic: req.topic.trim().to_string(),
            status: req.status.unwrap_or_else(|| "Upcoming".to_string()),
        };
        HodCurriculumRepo::insert_syllabus_topic(db, &topic).await?;
        Ok(topic)
    }

    pub async fn list_resources(db: &Database) -> Result<Vec<HodResourceDoc>, AppError> {
        HodResourceRepo::list_resources(db).await
    }

    pub async fn create_resource(
        db: &Database,
        req: CreateResourceRequest,
    ) -> Result<HodResourceDoc, AppError> {
        let res = HodResourceDoc {
            id: format!("res-{}", Uuid::new_v4()),
            name: req.name.trim().to_string(),
            specs: req.specs.trim().to_string(),
            asset_tag: req.asset_tag.trim().to_uppercase(),
            category: req.category.trim().to_string(),
            location: req.location.trim().to_string(),
            status: "Available".to_string(),
            updated_at: now_utc(),
        };
        HodResourceRepo::insert_resource(db, &res).await?;
        Ok(res)
    }

    pub async fn list_maintenance(db: &Database) -> Result<Vec<MaintenanceLogDoc>, AppError> {
        HodResourceRepo::list_maintenance(db).await
    }

    pub async fn create_maintenance(
        db: &Database,
        reporter_id: &str,
        req: CreateMaintenanceRequest,
    ) -> Result<MaintenanceLogDoc, AppError> {
        let log = MaintenanceLogDoc {
            id: format!("mnt-{}", Uuid::new_v4()),
            resource_id: req.resource_id,
            issue: req.issue.trim().to_string(),
            status: "OPEN".to_string(),
            reported_by: reporter_id.to_string(),
            created_at: now_utc(),
        };
        HodResourceRepo::insert_maintenance(db, &log).await?;
        Ok(log)
    }

    pub async fn list_licenses(db: &Database) -> Result<Vec<SoftwareLicenseDoc>, AppError> {
        HodResourceRepo::list_licenses(db).await
    }

    pub async fn create_license(
        db: &Database,
        req: CreateLicenseRequest,
    ) -> Result<SoftwareLicenseDoc, AppError> {
        let lic = SoftwareLicenseDoc {
            id: format!("lic-{}", Uuid::new_v4()),
            software_name: req.software_name.trim().to_string(),
            seats: req.seats.max(1),
            expiry_date: req.expiry_date.trim().to_string(),
            status: "Active".to_string(),
        };
        HodResourceRepo::insert_license(db, &lic).await?;
        Ok(lic)
    }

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

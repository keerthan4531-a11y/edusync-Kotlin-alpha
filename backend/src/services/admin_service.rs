use mongodb::{bson::doc, Database};
use uuid::Uuid;

use crate::core::{
    error::AppError,
    pagination::{PageQuery, Paginated},
    password::hash_password,
    rbac::UserRole,
    time::now_utc,
};
use crate::models::admin::{
    AdminCreateUserRequest, AdminStatsDto, AdminUserItemDto, AppControlConfigDoc,
    UpdateAppControlRequest,
};
use crate::models::user::UserDoc;
use crate::repositories::user_repo::UserRepo;
use crate::services::audit_service::AuditService;

#[derive(Debug, serde::Deserialize)]
pub struct BulkImportUsersRequest {
    pub users: Vec<AdminCreateUserRequest>,
}

#[derive(Debug, serde::Serialize)]
pub struct BulkImportUsersResponse {
    pub created_count: usize,
    pub skipped_count: usize,
    pub errors: Vec<String>,
}

pub struct AdminService;

impl AdminService {
    pub async fn create_user(
        db: &Database,
        req: AdminCreateUserRequest,
    ) -> Result<AdminUserItemDto, AppError> {
        let name = req.name.trim().to_string();
        let email = req.email.trim().to_lowercase();

        if name.len() < 2 || name.len() > 80 {
            return Err(AppError::BadRequest(
                "Name must be 2 to 80 characters".to_string(),
            ));
        }
        if !email.contains('@') || !email.contains('.') {
            return Err(AppError::BadRequest(
                "Enter a valid institutional email".to_string(),
            ));
        }
        if req.password.len() < 6 {
            return Err(AppError::BadRequest(
                "Password must be at least 6 characters".to_string(),
            ));
        }

        if UserRepo::find_by_email(db, &email).await?.is_some() {
            return Err(AppError::Conflict("Email is already registered".to_string()));
        }

        let prefix = match req.role {
            UserRole::Student => "stu",
            UserRole::Faculty => "fac",
            UserRole::Hod => "hod",
            UserRole::AiAdmin => "adm",
        };
        let now = now_utc();

        let user = UserDoc {
            id: format!("{prefix}-{}", Uuid::new_v4()),
            name,
            email,
            password_hash: hash_password(&req.password)?,
            role: req.role,
            xp: req.initial_xp.unwrap_or(0).max(0),
            coins: req.initial_coins.unwrap_or(0).max(0),
            current_streak: 0,
            longest_streak: 0,
            department_name: req
                .department_name
                .map(|d| d.trim().to_string())
                .filter(|d| !d.is_empty())
                .unwrap_or_else(|| "Computer Science".to_string()),
            register_number: None,
            year: None,
            phone: None,
            bio: None,
            skills: Vec::new(),
            github_url: None,
            linkedin_url: None,
            profile_share_slug: None,
            is_active: true,
            e2ee_public_key: None,
            token_version: 0,
            created_at: now,
            updated_at: now,
        };

        UserRepo::insert(db, &user).await?;
        Ok(AdminUserItemDto::from(user))
    }

    pub async fn bulk_import_users(
        db: &Database,
        actor_id: &str,
        req: BulkImportUsersRequest,
    ) -> Result<BulkImportUsersResponse, AppError> {
        if req.users.is_empty() || req.users.len() > 100 {
            return Err(AppError::BadRequest(
                "Provide between 1 and 100 users for bulk import".to_string(),
            ));
        }

        let mut created_count = 0usize;
        let mut skipped_count = 0usize;
        let mut errors = Vec::new();

        for (idx, item) in req.users.into_iter().enumerate() {
            let email_hint = item.email.clone();
            match Self::create_user(db, item).await {
                Ok(_) => created_count += 1,
                Err(err) => {
                    skipped_count += 1;
                    if errors.len() < 15 {
                        errors.push(format!("Row {} ({}): {}", idx + 1, email_hint, err));
                    }
                }
            }
        }

        AuditService::record_action(
            db,
            actor_id,
            "AI_ADMIN",
            "BULK_IMPORT_USERS",
            None,
            &format!("Created {}, skipped {}", created_count, skipped_count),
        )
        .await;

        Ok(BulkImportUsersResponse {
            created_count,
            skipped_count,
            errors,
        })
    }

    pub async fn list_users(
        db: &Database,
        role: Option<UserRole>,
        query: &str,
        page: PageQuery,
    ) -> Result<Paginated<AdminUserItemDto>, AppError> {
        let (p, limit, skip) = page.normalized();
        let role_str = role.map(|r| r.as_str());
        let (docs, total) =
            UserRepo::list_admin_users(db, role_str, query, skip, limit as i64).await?;

        Ok(Paginated {
            items: docs.into_iter().map(AdminUserItemDto::from).collect(),
            page: p,
            limit,
            total,
        })
    }

    pub async fn set_active(
        db: &Database,
        admin_id: &str,
        target_user_id: &str,
        is_active: bool,
    ) -> Result<AdminUserItemDto, AppError> {
        if !is_active && admin_id == target_user_id {
            return Err(AppError::BadRequest(
                "Admin cannot deactivate their own account".to_string(),
            ));
        }
        let updated = UserRepo::set_active(db, target_user_id, is_active)
            .await?
            .ok_or_else(|| AppError::NotFound("User not found".to_string()))?;
        Ok(AdminUserItemDto::from(updated))
    }

    pub async fn reset_password(
        db: &Database,
        target_user_id: &str,
        new_password: &str,
    ) -> Result<(), AppError> {
        if new_password.len() < 6 {
            return Err(AppError::BadRequest(
                "New password must be at least 6 characters".to_string(),
            ));
        }
        let hash = hash_password(new_password)?;
        let updated = UserRepo::update_password_hash(db, target_user_id, &hash).await?;
        if !updated {
            return Err(AppError::NotFound("User not found".to_string()));
        }
        Ok(())
    }

    pub async fn stats(db: &Database) -> Result<AdminStatsDto, AppError> {
        let total_users = UserRepo::count_all(db).await?;
        let active_users = UserRepo::count_by_filter(db, doc! { "is_active": true }).await?;
        let students = UserRepo::count_by_filter(db, doc! { "role": "STUDENT" }).await?;
        let faculty = UserRepo::count_by_filter(db, doc! { "role": "FACULTY" }).await?;
        let hods = UserRepo::count_by_filter(db, doc! { "role": "HOD" }).await?;
        let admins = UserRepo::count_by_filter(db, doc! { "role": "AI_ADMIN" }).await?;

        Ok(AdminStatsDto {
            total_users,
            active_users,
            students,
            faculty,
            hods,
            admins,
        })
    }

    pub async fn get_app_config(db: &Database) -> Result<AppControlConfigDoc, AppError> {
        let col = db.collection::<AppControlConfigDoc>("app_config");
        if let Some(cfg) = col.find_one(doc! { "_id": "global" }).await? {
            return Ok(cfg);
        }
        Ok(AppControlConfigDoc {
            id: "global".to_string(),
            maintenance_mode: false,
            maintenance_message: String::new(),
            allow_student_registration: true,
            global_announcement: "Welcome to EduSync!".to_string(),
            stage2_enabled: true,
            stage3_enabled: true,
            stage4_enabled: true,
            updated_at: now_utc(),
        })
    }

    pub async fn update_app_config(
        db: &Database,
        req: UpdateAppControlRequest,
    ) -> Result<AppControlConfigDoc, AppError> {
        let col = db.collection::<AppControlConfigDoc>("app_config");
        let cfg = AppControlConfigDoc {
            id: "global".to_string(),
            maintenance_mode: req.maintenance_mode,
            maintenance_message: req.maintenance_message.trim().to_string(),
            allow_student_registration: req.allow_student_registration,
            global_announcement: req.global_announcement.trim().to_string(),
            stage2_enabled: req.stage2_enabled,
            stage3_enabled: req.stage3_enabled,
            stage4_enabled: req.stage4_enabled,
            updated_at: now_utc(),
        };
        let opts = mongodb::options::ReplaceOptions::builder()
            .upsert(true)
            .build();
        col.replace_one(doc! { "_id": "global" }, &cfg)
            .with_options(opts)
            .await?;
        Ok(cfg)
    }
}

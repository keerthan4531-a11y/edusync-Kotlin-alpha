use mongodb::Database;

use crate::core::error::AppError;
use crate::models::student::{UpdateProfileRequest, UserDirectoryDto};
use crate::models::user::UserSessionDto;
use crate::repositories::user_repo::UserRepo;

pub struct UserService;

impl UserService {
    pub async fn update_profile(
        db: &Database,
        user_id: &str,
        req: UpdateProfileRequest,
    ) -> Result<UserSessionDto, AppError> {
        let name = req
            .name
            .map(|s| s.trim().to_string())
            .filter(|s| s.len() >= 2 && s.len() <= 80);
        let dept = req
            .department_name
            .map(|s| s.trim().to_string())
            .filter(|s| s.len() >= 2 && s.len() <= 80);

        if name.is_none() && dept.is_none() {
            return Err(AppError::BadRequest(
                "Provide a valid name or department_name (2-80 chars)".to_string(),
            ));
        }

        let updated = UserRepo::update_profile(db, user_id, name.as_deref(), dept.as_deref())
            .await?
            .ok_or_else(|| AppError::NotFound("User not found".to_string()))?;

        Ok(UserSessionDto::from(updated))
    }

    pub async fn search_directory(
        db: &Database,
        query: &str,
        limit: i64,
    ) -> Result<Vec<UserDirectoryDto>, AppError> {
        let users = UserRepo::search_directory(db, query, limit).await?;
        Ok(users
            .into_iter()
            .map(|u| UserDirectoryDto {
                id: u.id,
                name: u.name,
                email: u.email,
                role: u.role,
                department_name: u.department_name,
            })
            .collect())
    }
}

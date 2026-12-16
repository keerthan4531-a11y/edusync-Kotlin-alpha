use axum::{async_trait, extract::FromRequestParts, http::request::Parts};

use crate::core::{error::AppError, rbac::UserRole};
use crate::middleware::auth_extractor::AuthUser;
use crate::state::AppState;

pub struct FacultyOnly(pub AuthUser);
pub struct HodOnly(pub AuthUser);
pub struct AiAdminOnly(pub AuthUser);
pub struct StaffOnly(pub AuthUser);

#[async_trait]
impl FromRequestParts<AppState> for FacultyOnly {
    type Rejection = AppError;

    async fn from_request_parts(parts: &mut Parts, state: &AppState) -> Result<Self, Self::Rejection> {
        let user = AuthUser::from_request_parts(parts, state).await?;
        if user.role != UserRole::Faculty && user.role != UserRole::Hod {
            return Err(AppError::Forbidden("Faculty or HOD access required".to_string()));
        }
        Ok(Self(user))
    }
}

#[async_trait]
impl FromRequestParts<AppState> for HodOnly {
    type Rejection = AppError;

    async fn from_request_parts(parts: &mut Parts, state: &AppState) -> Result<Self, Self::Rejection> {
        let user = AuthUser::from_request_parts(parts, state).await?;
        if user.role != UserRole::Hod {
            return Err(AppError::Forbidden("HOD access required".to_string()));
        }
        Ok(Self(user))
    }
}

#[async_trait]
impl FromRequestParts<AppState> for AiAdminOnly {
    type Rejection = AppError;

    async fn from_request_parts(parts: &mut Parts, state: &AppState) -> Result<Self, Self::Rejection> {
        let user = AuthUser::from_request_parts(parts, state).await?;
        if user.role != UserRole::AiAdmin {
            return Err(AppError::Forbidden("AI Admin access required".to_string()));
        }
        Ok(Self(user))
    }
}

#[async_trait]
impl FromRequestParts<AppState> for StaffOnly {
    type Rejection = AppError;

    async fn from_request_parts(parts: &mut Parts, state: &AppState) -> Result<Self, Self::Rejection> {
        let user = AuthUser::from_request_parts(parts, state).await?;
        if !user.role.is_staff() {
            return Err(AppError::Forbidden("Staff access required".to_string()));
        }
        Ok(Self(user))
    }
}

use axum::{
    async_trait,
    extract::FromRequestParts,
    http::{header, request::Parts},
};

use crate::core::{error::AppError, jwt::decode_token, rbac::UserRole};
use crate::repositories::{token_repo::TokenRepo, user_repo::UserRepo};
use crate::state::AppState;

#[derive(Debug, Clone)]
pub struct AuthUser {
    pub user_id: String,
    pub email: String,
    pub role: UserRole,
    pub jti: Option<String>,
    pub exp: usize,
}

#[async_trait]
impl FromRequestParts<AppState> for AuthUser {
    type Rejection = AppError;

    async fn from_request_parts(
        parts: &mut Parts,
        state: &AppState,
    ) -> Result<Self, Self::Rejection> {
        let auth_header = parts
            .headers
            .get(header::AUTHORIZATION)
            .and_then(|v| v.to_str().ok())
            .ok_or_else(|| AppError::Unauthorized("Missing Authorization header".to_string()))?;

        let token = auth_header
            .strip_prefix("Bearer ")
            .or_else(|| auth_header.strip_prefix("bearer "))
            .map(str::trim)
            .filter(|t| !t.is_empty())
            .ok_or_else(|| AppError::Unauthorized("Invalid Bearer token format".to_string()))?;

        let claims = decode_token(token, &state.config.jwt_secret)?;
        if claims.token_type != "access" {
            return Err(AppError::Unauthorized(
                "Refresh token cannot be used for API access".to_string(),
            ));
        }
        if let Some(ref jti) = claims.jti {
            if TokenRepo::is_revoked(&state.db, jti).await? {
                return Err(AppError::Unauthorized("Token has been revoked".to_string()));
            }
        }
        // Global session invalidation on password reset/change or deactivation
        let user = UserRepo::find_by_id(&state.db, &claims.sub)
            .await?
            .ok_or_else(|| AppError::Unauthorized("User no longer exists".to_string()))?;
        if !user.is_active {
            return Err(AppError::Forbidden("Account is deactivated".to_string()));
        }
        if claims.token_version < user.token_version {
            return Err(AppError::Unauthorized(
                "Session expired due to security update. Please sign in again.".to_string(),
            ));
        }

        Ok(AuthUser {
            user_id: claims.sub,
            email: claims.email,
            role: user.role,
            jti: claims.jti,
            exp: claims.exp,
        })
    }
}

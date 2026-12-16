use chrono::Duration;
use uuid::Uuid;

use crate::config::env::AppConfig;
use crate::core::{
    error::AppError,
    jwt::{create_token, decode_token},
    password::{hash_password, verify_password},
    rbac::UserRole,
    time::now_utc,
};
use crate::models::user::{
    AuthResponse, LoginRequest, RefreshRequest, RegisterRequest, UserDoc, UserSessionDto,
};
use crate::repositories::user_repo::UserRepo;
use mongodb::Database;

pub struct AuthService;

impl AuthService {
    pub async fn register(
        db: &Database,
        config: &AppConfig,
        req: RegisterRequest,
    ) -> Result<AuthResponse, AppError> {
        let name = req.name.trim().to_string();
        let email = req.email.trim().to_lowercase();
        if name.len() < 2 {
            return Err(AppError::BadRequest("Name must be at least 2 characters".to_string()));
        }
        if !email.contains('@') || !email.contains('.') {
            return Err(AppError::BadRequest("Enter a valid institutional email".to_string()));
        }
        if req.password.len() < 6 {
            return Err(AppError::BadRequest("Password must be at least 6 characters".to_string()));
        }

        if UserRepo::find_by_email(db, &email).await?.is_some() {
            return Err(AppError::Conflict("Email is already registered".to_string()));
        }

        let now = now_utc();
        let user = UserDoc {
            id: format!("stu-{}", Uuid::new_v4()),
            name,
            email,
            password_hash: hash_password(&req.password)?,
            // Public registration always creates a Student; staff roles are provisioned by HOD/Admin
            role: UserRole::Student,
            xp: 0,
            coins: 50,
            current_streak: 0,
            longest_streak: 0,
            department_name: req
                .department_name
                .map(|d| d.trim().to_string())
                .filter(|d| !d.is_empty())
                .unwrap_or_else(|| "Computer Science".to_string()),
            is_active: true,
            e2ee_public_key: None,
            created_at: now,
            updated_at: now,
        };

        UserRepo::insert(db, &user).await?;
        Self::issue_tokens(user, config)
    }

    pub async fn login(
        db: &Database,
        config: &AppConfig,
        req: LoginRequest,
    ) -> Result<AuthResponse, AppError> {
        let email = req.email.trim().to_lowercase();
        let user = UserRepo::find_by_email(db, &email)
            .await?
            .ok_or_else(|| AppError::Unauthorized("Invalid email or password".to_string()))?;

        if !user.is_active {
            return Err(AppError::Forbidden("Account is deactivated".to_string()));
        }
        if !verify_password(&req.password, &user.password_hash)? {
            return Err(AppError::Unauthorized("Invalid email or password".to_string()));
        }

        Self::issue_tokens(user, config)
    }

    pub async fn refresh(
        db: &Database,
        config: &AppConfig,
        req: RefreshRequest,
    ) -> Result<AuthResponse, AppError> {
        let claims = decode_token(&req.refresh_token, &config.jwt_secret)?;
        if claims.token_type != "refresh" {
            return Err(AppError::Unauthorized("Invalid refresh token".to_string()));
        }

        let user = UserRepo::find_by_id(db, &claims.sub)
            .await?
            .ok_or_else(|| AppError::Unauthorized("User no longer exists".to_string()))?;

        if !user.is_active {
            return Err(AppError::Forbidden("Account is deactivated".to_string()));
        }

        Self::issue_tokens(user, config)
    }

    pub async fn me(db: &Database, user_id: &str) -> Result<UserSessionDto, AppError> {
        let user = UserRepo::find_by_id(db, user_id)
            .await?
            .ok_or_else(|| AppError::NotFound("User not found".to_string()))?;
        Ok(UserSessionDto::from(user))
    }

    fn issue_tokens(user: UserDoc, config: &AppConfig) -> Result<AuthResponse, AppError> {
        let access_token = create_token(
            &user.id,
            &user.email,
            user.role,
            "access",
            Duration::minutes(config.access_token_minutes),
            &config.jwt_secret,
        )?;

        let refresh_token = create_token(
            &user.id,
            &user.email,
            user.role,
            "refresh",
            Duration::days(config.refresh_token_days),
            &config.jwt_secret,
        )?;

        Ok(AuthResponse {
            access_token,
            refresh_token,
            token_type: "Bearer",
            user: UserSessionDto::from(user),
        })
    }
}

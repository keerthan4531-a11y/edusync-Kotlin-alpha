use chrono::{DateTime, Duration, Utc};
use uuid::Uuid;

use crate::config::env::AppConfig;
use crate::core::{
    crypto::sha256,
    error::AppError,
    jwt::{create_token_versioned, decode_token},
    password::{hash_password, verify_password},
    rbac::UserRole,
    time::now_utc,
};
use crate::models::user::{
    AuthResponse, ChangePasswordRequest, ForgotPasswordRequest, LoginRequest, LogoutRequest,
    RefreshRequest, RegisterRequest, ResetPasswordWithTokenRequest, UserDoc, UserSessionDto,
};
use crate::repositories::{token_repo::TokenRepo, user_repo::UserRepo};
use crate::services::{
    admin_service::AdminService,
    audit_service::AuditService,
    notif_service::{DispatchRequest, EmailContext, NotifService},
};
use mongodb::Database;

pub struct AuthService;

impl AuthService {
    pub async fn register(
        db: &Database,
        config: &AppConfig,
        req: RegisterRequest,
    ) -> Result<AuthResponse, AppError> {
        if let Ok(cfg) = AdminService::get_app_config(db).await {
            if !cfg.allow_student_registration {
                return Err(AppError::Forbidden(
                    "New student registration is currently disabled by administrator".to_string(),
                ));
            }
        }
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
        Self::issue_tokens(user, config)
    }

    pub async fn login(
        db: &Database,
        config: &AppConfig,
        req: LoginRequest,
    ) -> Result<AuthResponse, AppError> {
        let email = req.email.trim().to_lowercase();
        let user = match UserRepo::find_by_email(db, &email).await? {
            Some(u) => u,
            None => {
                AuditService::record_login(db, "unknown", &email, false, "user_not_found").await;
                return Err(AppError::Unauthorized("Invalid email or password".to_string()));
            }
        };

        if !user.is_active {
            AuditService::record_login(db, &user.id, &email, false, "account_inactive").await;
            return Err(AppError::Forbidden("Account is deactivated".to_string()));
        }
        if !verify_password(&req.password, &user.password_hash)? {
            AuditService::record_login(db, &user.id, &email, false, "bad_password").await;
            return Err(AppError::Unauthorized("Invalid email or password".to_string()));
        }

        AuditService::record_login(db, &user.id, &email, true, "login_ok").await;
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
        if let Some(ref jti) = claims.jti {
            if TokenRepo::is_revoked(db, jti).await? {
                return Err(AppError::Unauthorized(
                    "Refresh token has been revoked".to_string(),
                ));
            }
            let expires_at = DateTime::<Utc>::from_timestamp(claims.exp as i64, 0)
                .unwrap_or_else(now_utc);
            TokenRepo::revoke(db, jti, &claims.sub, expires_at).await?;
        }

        let user = UserRepo::find_by_id(db, &claims.sub)
            .await?
            .ok_or_else(|| AppError::Unauthorized("User no longer exists".to_string()))?;

        if !user.is_active {
            return Err(AppError::Forbidden("Account is deactivated".to_string()));
        }
        if claims.token_version < user.token_version {
            return Err(AppError::Unauthorized(
                "Refresh token invalidated due to security update".to_string(),
            ));
        }

        Self::issue_tokens(user, config)
    }

    pub async fn logout(
        db: &Database,
        config: &AppConfig,
        user_id: &str,
        access_jti: Option<&str>,
        access_exp: usize,
        req: LogoutRequest,
    ) -> Result<(), AppError> {
        if let Some(jti) = access_jti {
            let expires_at = DateTime::<Utc>::from_timestamp(access_exp as i64, 0)
                .unwrap_or_else(now_utc);
            TokenRepo::revoke(db, jti, user_id, expires_at).await?;
        }
        if let Some(ref refresh_tok) = req.refresh_token {
            if let Ok(claims) = decode_token(refresh_tok.trim(), &config.jwt_secret) {
                if claims.sub == user_id {
                    if let Some(jti) = claims.jti {
                        let expires_at = DateTime::<Utc>::from_timestamp(claims.exp as i64, 0)
                            .unwrap_or_else(now_utc);
                        TokenRepo::revoke(db, &jti, user_id, expires_at).await?;
                    }
                }
            }
        }
        Ok(())
    }

    pub async fn change_password(
        db: &Database,
        user_id: &str,
        access_jti: Option<&str>,
        access_exp: usize,
        req: ChangePasswordRequest,
    ) -> Result<(), AppError> {
        if req.new_password.len() < 6 {
            return Err(AppError::BadRequest(
                "New password must be at least 6 characters".to_string(),
            ));
        }
        if req.new_password == req.current_password {
            return Err(AppError::BadRequest(
                "New password must differ from current password".to_string(),
            ));
        }
        let user = UserRepo::find_by_id(db, user_id)
            .await?
            .ok_or_else(|| AppError::NotFound("User not found".to_string()))?;
        if !verify_password(&req.current_password, &user.password_hash)? {
            return Err(AppError::Unauthorized("Current password is incorrect".to_string()));
        }
        let hash = hash_password(&req.new_password)?;
        let updated = UserRepo::update_password_hash(db, user_id, &hash).await?;
        if !updated {
            return Err(AppError::NotFound("User not found".to_string()));
        }
        if let Some(jti) = access_jti {
            let expires_at = DateTime::<Utc>::from_timestamp(access_exp as i64, 0)
                .unwrap_or_else(now_utc);
            TokenRepo::revoke(db, jti, user_id, expires_at).await?;
        }
        AuditService::record_action(
            db,
            user_id,
            user.role.as_str(),
            "CHANGE_PASSWORD",
            Some(user_id.to_string()),
            "Password changed by user",
        )
        .await;
        Ok(())
    }

    pub async fn forgot_password(
        db: &Database,
        http: &reqwest::Client,
        config: &AppConfig,
        req: ForgotPasswordRequest,
    ) -> Result<(), AppError> {
        let email = req.email.trim().to_lowercase();
        if !email.contains('@') || !email.contains('.') {
            return Err(AppError::BadRequest("Enter a valid institutional email".to_string()));
        }
        let Some(user) = UserRepo::find_by_email(db, &email).await? else {
            // Always succeed silently to prevent account enumeration
            return Ok(());
        };
        if !user.is_active {
            return Ok(());
        }

        let raw_token = format!("{}{}", Uuid::new_v4().simple(), Uuid::new_v4().simple());
        let hash_bytes = sha256(raw_token.as_bytes());
        let mut token_hash = String::with_capacity(64);
        for b in hash_bytes {
            token_hash.push_str(&format!("{:02x}", b));
        }
        let expires_at = now_utc() + Duration::minutes(30);
        TokenRepo::store_password_reset(db, &token_hash, &user.id, expires_at).await?;

        if let Some(ref api_key) = config.resend_api_key {
            let payload = serde_json::json!({
                "from": config.resend_from_email,
                "to": [user.email],
                "subject": "EduSync Password Reset Code",
                "text": format!(
                    "Hello {},\n\nUse this one-time password reset token within 30 minutes:\n{}\n\nIf you did not request this, ignore this email.",
                    user.name, raw_token
                )
            });
            let _ = http
                .post("https://api.resend.com/emails")
                .bearer_auth(api_key)
                .json(&payload)
                .send()
                .await;
        } else {
            tracing::warn!(
                user_id = %user.id,
                "RESEND_API_KEY not configured; password reset token generated and stored (hashed) without email delivery"
            );
        }

        AuditService::record_action(
            db,
            &user.id,
            user.role.as_str(),
            "FORGOT_PASSWORD_REQUEST",
            Some(user.id.clone()),
            "Password reset token issued (30m TTL)",
        )
        .await;
        Ok(())
    }

    pub async fn reset_password_with_token(
        db: &Database,
        req: ResetPasswordWithTokenRequest,
    ) -> Result<(), AppError> {
        let raw = req.token.trim();
        if raw.len() < 16 {
            return Err(AppError::BadRequest("Invalid reset token".to_string()));
        }
        if req.new_password.len() < 6 {
            return Err(AppError::BadRequest(
                "New password must be at least 6 characters".to_string(),
            ));
        }
        let hash_bytes = sha256(raw.as_bytes());
        let mut token_hash = String::with_capacity(64);
        for b in hash_bytes {
            token_hash.push_str(&format!("{:02x}", b));
        }
        let user_id = TokenRepo::consume_password_reset(db, &token_hash)
            .await?
            .ok_or_else(|| AppError::Unauthorized("Invalid or expired reset token".to_string()))?;

        let new_hash = hash_password(&req.new_password)?;
        let updated = UserRepo::update_password_hash(db, &user_id, &new_hash).await?;
        if !updated {
            return Err(AppError::NotFound("User not found".to_string()));
        }
        AuditService::record_action(
            db,
            &user_id,
            "USER",
            "RESET_PASSWORD_WITH_TOKEN",
            Some(user_id.clone()),
            "Password reset via one-time token; all sessions invalidated",
        )
        .await;
        NotifService::dispatch_notification(
            db,
            None,
            DispatchRequest {
                recipient_ids: vec![user_id.clone()],
                exclude_user_id: None,
                event_type: "SECURITY_ACCOUNT_ALERT".to_string(),
                title: "Password Reset Completed".to_string(),
                body: "Your EduSync password was reset and active sessions were signed out. If this wasn't you, contact support immediately.".to_string(),
                target_type: "SECURITY".to_string(),
                target_id: user_id,
                actor: None,
                domain_event: "SECURITY_ACCOUNT_ALERT".to_string(),
                ws_payload: serde_json::json!({}),
                email_context: Some(EmailContext {
                    subject: Some("Security Alert: EduSync Password Reset".to_string()),
                    cta_label: Some("Review Account".to_string()),
                    cta_path: Some("/settings/security".to_string()),
                }),
            },
        )
        .await;
        Ok(())
    }

    pub async fn me(db: &Database, user_id: &str) -> Result<UserSessionDto, AppError> {
        let user = UserRepo::find_by_id(db, user_id)
            .await?
            .ok_or_else(|| AppError::NotFound("User not found".to_string()))?;
        Ok(UserSessionDto::from(user))
    }

    fn issue_tokens(user: UserDoc, config: &AppConfig) -> Result<AuthResponse, AppError> {
        let access_token = create_token_versioned(
            &user.id,
            &user.email,
            user.role,
            "access",
            user.token_version,
            Duration::minutes(config.access_token_minutes),
            &config.jwt_secret,
        )?;

        let refresh_token = create_token_versioned(
            &user.id,
            &user.email,
            user.role,
            "refresh",
            user.token_version,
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

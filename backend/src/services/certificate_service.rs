use mongodb::Database;
use uuid::Uuid;

use crate::config::constants::{
    STAGE_1_UNLOCK_XP, STAGE_2_UNLOCK_XP, STAGE_3_UNLOCK_XP, STAGE_4_UNLOCK_XP,
};
use crate::core::{
    crypto::{constant_time_eq, hmac_sha256_hex},
    error::AppError,
    time::now_utc,
};
use crate::models::certificates::{CertificateVerifyResponse, StageCertificateDoc};
use crate::repositories::{certificate_repo::CertificateRepo, user_repo::UserRepo};

pub struct CertificateService;

impl CertificateService {
    fn stage_meta(stage: i32) -> Result<(i64, &'static str), AppError> {
        match stage {
            1 => Ok((STAGE_1_UNLOCK_XP, "Stage 1: Communication & Fluency Mastery")),
            2 => Ok((STAGE_2_UNLOCK_XP, "Stage 2: Algorithms & Problem Solving")),
            3 => Ok((STAGE_3_UNLOCK_XP, "Stage 3: Collaborative Engineering")),
            4 => Ok((STAGE_4_UNLOCK_XP, "Stage 4: Career & Placement Readiness")),
            _ => Err(AppError::BadRequest("Stage must be 1..4".to_string())),
        }
    }

    fn sign_payload(
        secret: &str,
        token: &str,
        user_id: &str,
        stage: i32,
    ) -> String {
        let msg = format!("{}:{}:{}", token, user_id, stage);
        hmac_sha256_hex(secret, &msg)
    }

    pub async fn list_for_user(
        db: &Database,
        user_id: &str,
    ) -> Result<Vec<StageCertificateDoc>, AppError> {
        CertificateRepo::list_for_user(db, user_id).await
    }

    pub async fn list_all(db: &Database, limit: i64) -> Result<Vec<StageCertificateDoc>, AppError> {
        CertificateRepo::list_all(db, limit).await
    }

    pub async fn issue(
        db: &Database,
        signing_secret: &str,
        user_id: &str,
        stage: i32,
    ) -> Result<StageCertificateDoc, AppError> {
        let (required_xp, title) = Self::stage_meta(stage)?;
        if let Some(existing) = CertificateRepo::find_for_user_stage(db, user_id, stage).await? {
            return Ok(existing);
        }

        let user = UserRepo::find_by_id(db, user_id)
            .await?
            .ok_or_else(|| AppError::NotFound("User not found".to_string()))?;
        if user.xp < required_xp {
            return Err(AppError::Forbidden(format!(
                "Requires at least {} XP to unlock Stage {} certificate",
                required_xp, stage
            )));
        }

        let token = format!("EDUSYNC-{}-{}", stage, Uuid::new_v4().simple());
        let sig = Self::sign_payload(signing_secret, &token, &user.id, stage);
        let cert = StageCertificateDoc {
            id: Uuid::new_v4().to_string(),
            user_id: user.id,
            user_name: user.name,
            department: user.department_name,
            stage,
            title: title.to_string(),
            verification_token: token,
            hmac_signature: sig,
            issued_at: now_utc(),
        };
        CertificateRepo::insert(db, &cert).await?;
        Ok(cert)
    }

    pub async fn verify(
        db: &Database,
        jwt_secret: &str,
        token: &str,
    ) -> Result<CertificateVerifyResponse, AppError> {
        let Some(cert) = CertificateRepo::find_by_token(db, token.trim()).await? else {
            return Ok(CertificateVerifyResponse {
                valid: false,
                certificate: None,
            });
        };
        let expected = Self::sign_payload(
            jwt_secret,
            &cert.verification_token,
            &cert.user_id,
            cert.stage,
        );
        let valid = constant_time_eq(&expected, &cert.hmac_signature);
        Ok(CertificateVerifyResponse {
            valid,
            certificate: if valid { Some(cert) } else { None },
        })
    }
}

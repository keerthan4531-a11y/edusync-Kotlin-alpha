use axum::{
    extract::{Path, State},
    routing::{get, post},
    Json, Router,
};

use crate::core::{error::AppError, response::ApiResponse};
use crate::middleware::{auth_extractor::AuthUser, role_guard::AiAdminOnly};
use crate::models::certificates::{
    CertificateVerifyResponse, IssueCertificateRequest, StageCertificateDoc,
};
use crate::repositories::certificate_repo::CertificateRepo;
use crate::services::certificate_service::CertificateService;
use crate::state::AppState;

pub fn router() -> Router<AppState> {
    Router::new()
        .route("/api/certificates", get(my_certificates))
        .route("/api/certificates/issue", post(issue_certificate))
        .route("/api/certificates/verify/:token", get(verify_certificate))
        .route("/api/admin/certificates", get(admin_list_certificates))
}

async fn my_certificates(
    State(state): State<AppState>,
    auth: AuthUser,
) -> Result<ApiResponse<Vec<StageCertificateDoc>>, AppError> {
    let items = CertificateRepo::list_for_user(&state.db, &auth.user_id).await?;
    Ok(ApiResponse::ok(items))
}

async fn issue_certificate(
    State(state): State<AppState>,
    auth: AuthUser,
    Json(req): Json<IssueCertificateRequest>,
) -> Result<ApiResponse<StageCertificateDoc>, AppError> {
    let cert = CertificateService::issue(
        &state.db,
        &state.config.jwt_secret,
        &auth.user_id,
        req.stage,
    )
    .await?;
    Ok(ApiResponse::ok(cert))
}

async fn verify_certificate(
    State(state): State<AppState>,
    Path(token): Path<String>,
) -> Result<ApiResponse<CertificateVerifyResponse>, AppError> {
    let res = CertificateService::verify(&state.db, &state.config.jwt_secret, &token).await?;
    Ok(ApiResponse::ok(res))
}

async fn admin_list_certificates(
    State(state): State<AppState>,
    _admin: AiAdminOnly,
) -> Result<ApiResponse<Vec<StageCertificateDoc>>, AppError> {
    let items = CertificateRepo::list_all(&state.db, 100).await?;
    Ok(ApiResponse::ok(items))
}

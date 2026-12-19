use axum::{
    extract::{Path, State},
    response::Response,
    routing::{get, post},
    Json, Router,
};
use serde::Serialize;

use crate::core::{
    error::AppError,
    response::{created, ApiResponse},
};
use crate::middleware::auth_extractor::AuthUser;
use crate::models::storage::{
    RequestUploadUrlRequest, SignedUploadUrlResponse, UploadedFileDoc,
};
use crate::services::storage_service::StorageService;
use crate::state::AppState;

#[derive(Serialize)]
struct DeletedDto {
    deleted: bool,
}

pub fn router() -> Router<AppState> {
    Router::new()
        .route("/api/files", get(list_my_files))
        .route("/api/files/upload-url", post(request_upload_url))
        .route("/api/files/:id/download-url", get(download_url))
        .route("/api/files/:id", get(get_file).delete(delete_file))
}

async fn list_my_files(
    State(state): State<AppState>,
    auth: AuthUser,
) -> Result<ApiResponse<Vec<UploadedFileDoc>>, AppError> {
    let items = StorageService::list_my_files(&state.db, &auth.user_id).await?;
    Ok(ApiResponse::ok(items))
}

async fn request_upload_url(
    State(state): State<AppState>,
    auth: AuthUser,
    Json(req): Json<RequestUploadUrlRequest>,
) -> Result<Response, AppError> {
    let res =
        StorageService::create_upload_url(&state.db, &state.config, &auth.user_id, req).await?;
    Ok(created(res))
}

async fn download_url(
    State(state): State<AppState>,
    auth: AuthUser,
    Path(id): Path<String>,
) -> Result<ApiResponse<SignedUploadUrlResponse>, AppError> {
    let res = StorageService::get_download_url(
        &state.db,
        &state.config,
        &auth.user_id,
        auth.role.is_staff(),
        &id,
    )
    .await?;
    Ok(ApiResponse::ok(res))
}

async fn get_file(
    State(state): State<AppState>,
    auth: AuthUser,
    Path(id): Path<String>,
) -> Result<ApiResponse<UploadedFileDoc>, AppError> {
    let doc = StorageService::get_file(&state.db, &auth.user_id, auth.role.is_staff(), &id).await?;
    Ok(ApiResponse::ok(doc))
}

async fn delete_file(
    State(state): State<AppState>,
    auth: AuthUser,
    Path(id): Path<String>,
) -> Result<ApiResponse<DeletedDto>, AppError> {
    StorageService::delete_file(&state.db, &auth.user_id, &id).await?;
    Ok(ApiResponse::ok(DeletedDto { deleted: true }))
}

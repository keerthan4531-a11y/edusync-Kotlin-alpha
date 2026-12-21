use axum::{
    body::Bytes,
    extract::{DefaultBodyLimit, Path, Query, State},
    http::{header, HeaderValue, StatusCode},
    response::{IntoResponse, Response},
    routing::{get, post},
    Json, Router,
};
use serde::{Deserialize, Serialize};

use crate::core::{
    error::AppError,
    response::{created, ApiResponse},
};
use crate::middleware::auth_extractor::AuthUser;
use crate::models::storage::{
    RequestUploadUrlRequest, SignedUploadUrlResponse, UploadedFileDoc,
};
use crate::services::{
    attachment_service::{AttachmentService, MAX_INLINE_UPLOAD_BYTES},
    storage_service::StorageService,
};
use crate::state::AppState;

#[derive(Serialize)]
struct DeletedDto {
    deleted: bool,
}

#[derive(Deserialize)]
struct UploadQuery {
    filename: String,
    content_type: Option<String>,
}

pub fn router() -> Router<AppState> {
    let upload_route = Router::new()
        .route("/api/files/upload", post(upload_inline_blob))
        .layer(DefaultBodyLimit::max(MAX_INLINE_UPLOAD_BYTES + 256 * 1024));

    Router::new()
        .route("/api/files", get(list_my_files))
        .route("/api/files/upload-url", post(request_upload_url))
        .route("/api/files/:id/content", get(download_inline_blob))
        .route("/api/files/:id/download-url", get(download_url))
        .route("/api/files/:id", get(get_file).delete(delete_file))
        .merge(upload_route)
}

async fn upload_inline_blob(
    State(state): State<AppState>,
    auth: AuthUser,
    Query(query): Query<UploadQuery>,
    body: Bytes,
) -> Result<Response, AppError> {
    let ct = query
        .content_type
        .as_deref()
        .unwrap_or("application/octet-stream");
    let dto = AttachmentService::store_blob(
        &state.db,
        &auth.user_id,
        &query.filename,
        ct,
        body.to_vec(),
    )
    .await?;
    Ok(created(dto))
}

async fn download_inline_blob(
    State(state): State<AppState>,
    auth: AuthUser,
    Path(id): Path<String>,
) -> Result<Response, AppError> {
    let doc = AttachmentService::fetch_blob(
        &state.db,
        &auth.user_id,
        auth.role.is_staff(),
        &id,
    )
    .await?;

    let mut resp = (StatusCode::OK, doc.data.bytes).into_response();
    let headers = resp.headers_mut();
    if let Ok(ct) = HeaderValue::from_str(&doc.content_type) {
        headers.insert(header::CONTENT_TYPE, ct);
    }
    let disp = format!("inline; filename=\"{}\"", doc.safe_filename.replace('"', ""));
    if let Ok(hv) = HeaderValue::from_str(&disp) {
        headers.insert(header::CONTENT_DISPOSITION, hv);
    }
    headers.insert(
        header::X_CONTENT_TYPE_OPTIONS,
        HeaderValue::from_static("nosniff"),
    );
    Ok(resp)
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

use axum::{
    extract::{Path, Query, State},
    response::Response,
    routing::{get, post, put},
    Json, Router,
};
use serde::{Deserialize, Serialize};

use crate::core::{
    error::AppError,
    pagination::{PageQuery, Paginated},
    rbac::UserRole,
    response::{created, ApiResponse},
};
use crate::middleware::role_guard::AiAdminOnly;
use crate::models::admin::{
    AdminCreateUserRequest, AdminResetPasswordRequest, AdminStatsDto, AdminUserItemDto,
    AppControlConfigDoc, UpdateAppControlRequest,
};
use crate::services::admin_service::{
    AdminService, BulkImportUsersRequest, BulkImportUsersResponse,
};
use crate::services::audit_service::AuditService;
use crate::state::AppState;

#[derive(Deserialize)]
struct AdminUsersQuery {
    role: Option<UserRole>,
    q: Option<String>,
    page: Option<u64>,
    limit: Option<u64>,
}

#[derive(Serialize)]
struct MessageDto {
    message: &'static str,
}

pub fn router() -> Router<AppState> {
    Router::new()
        .route("/api/admin/stats", get(stats))
        .route("/api/admin/users", get(list_users))
        .route("/api/admin/users/create", post(create_user))
        .route("/api/admin/users/bulk-import", post(bulk_import_users))
        .route("/api/admin/users/:user_id/activate", post(activate_user))
        .route("/api/admin/users/:user_id/deactivate", post(deactivate_user))
        .route(
            "/api/admin/users/:user_id/reset-password",
            post(reset_password),
        )
        .route("/api/app-config", get(public_app_config))
        .route(
            "/api/admin/app-config",
            get(public_app_config).put(update_app_config),
        )
}

async fn stats(
    State(state): State<AppState>,
    AiAdminOnly(_admin): AiAdminOnly,
) -> Result<ApiResponse<AdminStatsDto>, AppError> {
    let data = AdminService::stats(&state.db).await?;
    Ok(ApiResponse::ok(data))
}

async fn list_users(
    State(state): State<AppState>,
    AiAdminOnly(_admin): AiAdminOnly,
    Query(query): Query<AdminUsersQuery>,
) -> Result<ApiResponse<Paginated<AdminUserItemDto>>, AppError> {
    let page = PageQuery {
        page: query.page,
        limit: query.limit,
    };
    let data =
        AdminService::list_users(&state.db, query.role, query.q.as_deref().unwrap_or(""), page)
            .await?;
    Ok(ApiResponse::ok(data))
}

async fn create_user(
    State(state): State<AppState>,
    AiAdminOnly(admin): AiAdminOnly,
    Json(req): Json<AdminCreateUserRequest>,
) -> Result<Response, AppError> {
    let user = AdminService::create_user(&state.db, req).await?;
    AuditService::record_action(
        &state.db,
        &admin.user_id,
        "AI_ADMIN",
        "CREATE_USER",
        Some(user.id.clone()),
        &format!("Created {} ({:?})", user.email, user.role),
    )
    .await;
    Ok(created(user))
}

async fn bulk_import_users(
    State(state): State<AppState>,
    AiAdminOnly(admin): AiAdminOnly,
    Json(req): Json<BulkImportUsersRequest>,
) -> Result<ApiResponse<BulkImportUsersResponse>, AppError> {
    let res = AdminService::bulk_import_users(&state.db, &admin.user_id, req).await?;
    Ok(ApiResponse::ok(res))
}

async fn activate_user(
    State(state): State<AppState>,
    AiAdminOnly(admin): AiAdminOnly,
    Path(user_id): Path<String>,
) -> Result<ApiResponse<AdminUserItemDto>, AppError> {
    let user = AdminService::set_active(&state.db, &admin.user_id, &user_id, true).await?;
    Ok(ApiResponse::ok(user))
}

async fn deactivate_user(
    State(state): State<AppState>,
    AiAdminOnly(admin): AiAdminOnly,
    Path(user_id): Path<String>,
) -> Result<ApiResponse<AdminUserItemDto>, AppError> {
    let user = AdminService::set_active(&state.db, &admin.user_id, &user_id, false).await?;
    Ok(ApiResponse::ok(user))
}

async fn reset_password(
    State(state): State<AppState>,
    AiAdminOnly(admin): AiAdminOnly,
    Path(user_id): Path<String>,
    Json(req): Json<AdminResetPasswordRequest>,
) -> Result<ApiResponse<MessageDto>, AppError> {
    AdminService::reset_password(&state.db, &user_id, &req.new_password).await?;
    AuditService::record_action(
        &state.db,
        &admin.user_id,
        "AI_ADMIN",
        "RESET_PASSWORD",
        Some(user_id),
        "Admin reset user password",
    )
    .await;
    Ok(ApiResponse::ok(MessageDto {
        message: "Password reset successfully",
    }))
}

async fn public_app_config(
    State(state): State<AppState>,
) -> Result<ApiResponse<AppControlConfigDoc>, AppError> {
    if let Some(cached) = state.app_config_cache.get("global").await {
        return Ok(ApiResponse::ok(cached));
    }
    let cfg = AdminService::get_app_config(&state.db).await?;
    state.app_config_cache.set("global", cfg.clone()).await;
    Ok(ApiResponse::ok(cfg))
}

async fn update_app_config(
    State(state): State<AppState>,
    AiAdminOnly(admin): AiAdminOnly,
    Json(req): Json<UpdateAppControlRequest>,
) -> Result<ApiResponse<AppControlConfigDoc>, AppError> {
    let cfg = AdminService::update_app_config(&state.db, req).await?;
    state.app_config_cache.set("global", cfg.clone()).await;
    AuditService::record_action(
        &state.db,
        &admin.user_id,
        "AI_ADMIN",
        "UPDATE_APP_CONFIG",
        Some("global".to_string()),
        &format!(
            "maintenance={} reg={} s2={} s3={} s4={}",
            cfg.maintenance_mode,
            cfg.allow_student_registration,
            cfg.stage2_enabled,
            cfg.stage3_enabled,
            cfg.stage4_enabled
        ),
    )
    .await;
    Ok(ApiResponse::ok(cfg))
}

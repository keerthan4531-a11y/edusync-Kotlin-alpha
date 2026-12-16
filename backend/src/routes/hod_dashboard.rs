use axum::{extract::State, routing::get, Router};

use crate::core::{error::AppError, pagination::PageQuery, rbac::UserRole, response::ApiResponse};
use crate::middleware::role_guard::HodOnly;
use crate::models::admin::AdminUserItemDto;
use crate::models::hod::HodDashboardStatsDto;
use crate::services::{admin_service::AdminService, hod_report_service::HodReportService};
use crate::state::AppState;

pub fn router() -> Router<AppState> {
    Router::new()
        .route("/api/hod/dashboard", get(dashboard))
        .route("/api/hod/faculty", get(faculty_directory))
}

async fn dashboard(
    State(state): State<AppState>,
    HodOnly(_hod): HodOnly,
) -> Result<ApiResponse<HodDashboardStatsDto>, AppError> {
    let stats = HodReportService::dashboard_stats(&state.db).await?;
    Ok(ApiResponse::ok(stats))
}

async fn faculty_directory(
    State(state): State<AppState>,
    HodOnly(_hod): HodOnly,
) -> Result<ApiResponse<Vec<AdminUserItemDto>>, AppError> {
    let page = PageQuery {
        page: Some(1),
        limit: Some(100),
    };
    let res = AdminService::list_users(&state.db, Some(UserRole::Faculty), "", page).await?;
    Ok(ApiResponse::ok(res.items))
}

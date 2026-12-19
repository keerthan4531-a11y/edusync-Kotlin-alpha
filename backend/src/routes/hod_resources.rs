use axum::{
    extract::State,
    response::Response,
    routing::get,
    Json, Router,
};

use crate::core::{
    error::AppError,
    response::{created, ApiResponse},
};
use crate::middleware::role_guard::{HodOnly, StaffOnly};
use crate::models::hod::{
    CreateLicenseRequest, CreateMaintenanceRequest, CreateResourceRequest, HodResourceDoc,
    MaintenanceLogDoc, SoftwareLicenseDoc,
};
use crate::services::hod_report_service::HodReportService;
use crate::state::AppState;

pub fn router() -> Router<AppState> {
    Router::new()
        .route("/api/hod/resources", get(list_resources).post(create_resource))
        .route(
            "/api/hod/maintenance",
            get(list_maintenance).post(create_maintenance),
        )
        .route(
            "/api/hod/software-licenses",
            get(list_licenses).post(create_license),
        )
}

async fn list_resources(
    State(state): State<AppState>,
    StaffOnly(_staff): StaffOnly,
) -> Result<ApiResponse<Vec<HodResourceDoc>>, AppError> {
    let list = HodReportService::list_resources(&state.db).await?;
    Ok(ApiResponse::ok(list))
}

async fn create_resource(
    State(state): State<AppState>,
    HodOnly(_hod): HodOnly,
    Json(req): Json<CreateResourceRequest>,
) -> Result<Response, AppError> {
    let res = HodReportService::create_resource(&state.db, req).await?;
    Ok(created(res))
}

async fn list_maintenance(
    State(state): State<AppState>,
    StaffOnly(_staff): StaffOnly,
) -> Result<ApiResponse<Vec<MaintenanceLogDoc>>, AppError> {
    let list = HodReportService::list_maintenance(&state.db).await?;
    Ok(ApiResponse::ok(list))
}

async fn create_maintenance(
    State(state): State<AppState>,
    StaffOnly(staff): StaffOnly,
    Json(req): Json<CreateMaintenanceRequest>,
) -> Result<Response, AppError> {
    let log = HodReportService::create_maintenance(&state.db, &staff.user_id, req).await?;
    Ok(created(log))
}

async fn list_licenses(
    State(state): State<AppState>,
    HodOnly(_hod): HodOnly,
) -> Result<ApiResponse<Vec<SoftwareLicenseDoc>>, AppError> {
    let list = HodReportService::list_licenses(&state.db).await?;
    Ok(ApiResponse::ok(list))
}

async fn create_license(
    State(state): State<AppState>,
    HodOnly(_hod): HodOnly,
    Json(req): Json<CreateLicenseRequest>,
) -> Result<Response, AppError> {
    let lic = HodReportService::create_license(&state.db, req).await?;
    Ok(created(lic))
}

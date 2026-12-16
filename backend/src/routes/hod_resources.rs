use axum::{
    extract::State,
    response::Response,
    routing::get,
    Json, Router,
};
use uuid::Uuid;

use crate::core::{
    error::AppError,
    response::{created, ApiResponse},
    time::now_utc,
};
use crate::middleware::role_guard::{HodOnly, StaffOnly};
use crate::models::hod::{
    CreateLicenseRequest, CreateMaintenanceRequest, CreateResourceRequest, HodResourceDoc,
    MaintenanceLogDoc, SoftwareLicenseDoc,
};
use crate::repositories::hod_resource_repo::HodResourceRepo;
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
    let list = HodResourceRepo::list_resources(&state.db).await?;
    Ok(ApiResponse::ok(list))
}

async fn create_resource(
    State(state): State<AppState>,
    HodOnly(_hod): HodOnly,
    Json(req): Json<CreateResourceRequest>,
) -> Result<Response, AppError> {
    let res = HodResourceDoc {
        id: format!("res-{}", Uuid::new_v4()),
        name: req.name.trim().to_string(),
        specs: req.specs.trim().to_string(),
        asset_tag: req.asset_tag.trim().to_uppercase(),
        category: req.category.trim().to_string(),
        location: req.location.trim().to_string(),
        status: "Available".to_string(),
        updated_at: now_utc(),
    };
    HodResourceRepo::insert_resource(&state.db, &res).await?;
    Ok(created(res))
}

async fn list_maintenance(
    State(state): State<AppState>,
    StaffOnly(_staff): StaffOnly,
) -> Result<ApiResponse<Vec<MaintenanceLogDoc>>, AppError> {
    let list = HodResourceRepo::list_maintenance(&state.db).await?;
    Ok(ApiResponse::ok(list))
}

async fn create_maintenance(
    State(state): State<AppState>,
    StaffOnly(staff): StaffOnly,
    Json(req): Json<CreateMaintenanceRequest>,
) -> Result<Response, AppError> {
    let log = MaintenanceLogDoc {
        id: format!("mnt-{}", Uuid::new_v4()),
        resource_id: req.resource_id,
        issue: req.issue.trim().to_string(),
        status: "OPEN".to_string(),
        reported_by: staff.user_id,
        created_at: now_utc(),
    };
    HodResourceRepo::insert_maintenance(&state.db, &log).await?;
    Ok(created(log))
}

async fn list_licenses(
    State(state): State<AppState>,
    HodOnly(_hod): HodOnly,
) -> Result<ApiResponse<Vec<SoftwareLicenseDoc>>, AppError> {
    let list = HodResourceRepo::list_licenses(&state.db).await?;
    Ok(ApiResponse::ok(list))
}

async fn create_license(
    State(state): State<AppState>,
    HodOnly(_hod): HodOnly,
    Json(req): Json<CreateLicenseRequest>,
) -> Result<Response, AppError> {
    let lic = SoftwareLicenseDoc {
        id: format!("lic-{}", Uuid::new_v4()),
        software_name: req.software_name.trim().to_string(),
        seats: req.seats.max(1),
        expiry_date: req.expiry_date.trim().to_string(),
        status: "Active".to_string(),
    };
    HodResourceRepo::insert_license(&state.db, &lic).await?;
    Ok(created(lic))
}

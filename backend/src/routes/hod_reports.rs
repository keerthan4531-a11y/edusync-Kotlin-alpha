use axum::{
    extract::State,
    http::{header, StatusCode},
    response::IntoResponse,
    routing::get,
    Router,
};

use crate::core::error::AppError;
use crate::middleware::role_guard::HodOnly;
use crate::services::hod_report_service::HodReportService;
use crate::state::AppState;

pub fn router() -> Router<AppState> {
    Router::new().route("/api/hod/reports/export.csv", get(export_csv))
}

async fn export_csv(
    State(state): State<AppState>,
    HodOnly(_hod): HodOnly,
) -> Result<impl IntoResponse, AppError> {
    let csv = HodReportService::export_department_csv(&state.db).await?;
    Ok((
        StatusCode::OK,
        [(header::CONTENT_TYPE, "text/csv; charset=utf-8")],
        csv,
    ))
}

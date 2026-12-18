use axum::{extract::State, routing::get, Router};

use crate::core::{error::AppError, response::ApiResponse};
use crate::middleware::role_guard::AiAdminOnly;
use crate::models::analytics::CampusAnalyticsOverviewDto;
use crate::services::analytics_service::AnalyticsService;
use crate::state::AppState;

pub fn router() -> Router<AppState> {
    Router::new().route("/api/analytics/overview", get(overview))
}

async fn overview(
    State(state): State<AppState>,
    _admin: AiAdminOnly,
) -> Result<ApiResponse<CampusAnalyticsOverviewDto>, AppError> {
    let data = AnalyticsService::overview(&state.db).await?;
    Ok(ApiResponse::ok(data))
}

use axum::{
    extract::{Path, Query, State},
    response::Response,
    routing::{get, post},
    Json, Router,
};
use serde::Deserialize;

use crate::core::{
    error::AppError,
    response::{created, ApiResponse},
};
use crate::middleware::{auth_extractor::AuthUser, role_guard::StaffOnly};
use crate::models::events::{
    CampusEventDoc, CreateEventRequest, EventRegistrationDoc, LeaderboardSnapshotDoc,
    RegisterEventRequest,
};
use crate::services::events_service::EventsService;
use crate::state::AppState;

#[derive(Deserialize)]
struct EventsQuery {
    kind: Option<String>,
}

#[derive(Deserialize)]
struct SnapshotQuery {
    period: Option<String>,
}

pub fn router() -> Router<AppState> {
    Router::new()
        .route("/api/events", get(list_events).post(create_event))
        .route("/api/hackathons", get(list_hackathons))
        .route("/api/events/my-registrations", get(my_registrations))
        .route("/api/events/:event_id/register", post(register_event))
        .route("/api/leaderboard/snapshots", get(list_snapshots))
}

async fn list_events(
    State(state): State<AppState>,
    _auth: AuthUser,
    Query(q): Query<EventsQuery>,
) -> Result<ApiResponse<Vec<CampusEventDoc>>, AppError> {
    let items = EventsService::list_events(&state.db, q.kind.as_deref()).await?;
    Ok(ApiResponse::ok(items))
}

async fn list_hackathons(
    State(state): State<AppState>,
    _auth: AuthUser,
) -> Result<ApiResponse<Vec<CampusEventDoc>>, AppError> {
    let items = EventsService::list_events(&state.db, Some("HACKATHON")).await?;
    Ok(ApiResponse::ok(items))
}

async fn create_event(
    State(state): State<AppState>,
    StaffOnly(staff): StaffOnly,
    Json(req): Json<CreateEventRequest>,
) -> Result<Response, AppError> {
    let evt = EventsService::create_event(&state.db, &state.ws_hub, &staff.user_id, req).await?;
    Ok(created(evt))
}

async fn register_event(
    State(state): State<AppState>,
    auth: AuthUser,
    Path(event_id): Path<String>,
    Json(req): Json<RegisterEventRequest>,
) -> Result<Response, AppError> {
    let reg = EventsService::register(&state.db, &auth.user_id, &event_id, req).await?;
    Ok(created(reg))
}

async fn my_registrations(
    State(state): State<AppState>,
    auth: AuthUser,
) -> Result<ApiResponse<Vec<EventRegistrationDoc>>, AppError> {
    let items = EventsService::my_registrations(&state.db, &auth.user_id).await?;
    Ok(ApiResponse::ok(items))
}

async fn list_snapshots(
    State(state): State<AppState>,
    _auth: AuthUser,
    Query(q): Query<SnapshotQuery>,
) -> Result<ApiResponse<Vec<LeaderboardSnapshotDoc>>, AppError> {
    let items = EventsService::list_snapshots(&state.db, q.period.as_deref()).await?;
    Ok(ApiResponse::ok(items))
}

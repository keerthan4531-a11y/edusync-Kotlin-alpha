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
use crate::models::feedback::{
    CourseSurveyDoc, CreatePollRequest, PollDoc, SubmitSurveyRequest, VotePollRequest,
};
use crate::services::feedback_service::FeedbackService;
use crate::state::AppState;

#[derive(Deserialize)]
struct SurveyQuery {
    classroom_id: Option<String>,
}

pub fn router() -> Router<AppState> {
    Router::new()
        .route("/api/polls", get(list_polls).post(create_poll))
        .route("/api/polls/:poll_id/vote", post(vote_poll))
        .route(
            "/api/feedback/surveys",
            get(list_surveys).post(submit_survey),
        )
}

async fn list_polls(
    State(state): State<AppState>,
    _auth: AuthUser,
) -> Result<ApiResponse<Vec<PollDoc>>, AppError> {
    let items = FeedbackService::list_polls(&state.db).await?;
    Ok(ApiResponse::ok(items))
}

async fn create_poll(
    State(state): State<AppState>,
    StaffOnly(staff): StaffOnly,
    Json(req): Json<CreatePollRequest>,
) -> Result<Response, AppError> {
    let poll = FeedbackService::create_poll(&state.db, &staff.user_id, req).await?;
    Ok(created(poll))
}

async fn vote_poll(
    State(state): State<AppState>,
    auth: AuthUser,
    Path(poll_id): Path<String>,
    Json(req): Json<VotePollRequest>,
) -> Result<ApiResponse<PollDoc>, AppError> {
    let updated =
        FeedbackService::vote_poll(&state.db, &auth.user_id, &poll_id, req.option_index).await?;
    Ok(ApiResponse::ok(updated))
}

async fn submit_survey(
    State(state): State<AppState>,
    auth: AuthUser,
    Json(req): Json<SubmitSurveyRequest>,
) -> Result<Response, AppError> {
    let survey = FeedbackService::submit_survey(&state.db, &auth.user_id, req).await?;
    Ok(created(survey))
}

async fn list_surveys(
    State(state): State<AppState>,
    StaffOnly(_staff): StaffOnly,
    Query(q): Query<SurveyQuery>,
) -> Result<ApiResponse<Vec<CourseSurveyDoc>>, AppError> {
    let items = FeedbackService::list_surveys(&state.db, q.classroom_id.as_deref()).await?;
    Ok(ApiResponse::ok(items))
}

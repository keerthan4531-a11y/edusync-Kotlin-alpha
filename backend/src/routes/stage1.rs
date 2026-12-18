use axum::{
    extract::{Query, State},
    routing::{get, post},
    Json, Router,
};
use serde::Deserialize;

use crate::core::{error::AppError, response::ApiResponse};
use crate::middleware::auth_extractor::AuthUser;
use crate::models::stage1::{
    Stage1ChallengeDoc, Stage1SubmissionDoc, SubmitStage1Request, UpdateVocabRequest, VocabSrsDoc,
};
use crate::repositories::stage1_repo::Stage1Repo;
use crate::services::stage1_service::Stage1Service;
use crate::state::AppState;

#[derive(Deserialize)]
struct Stage1Query {
    kind: Option<String>,
}

pub fn router() -> Router<AppState> {
    Router::new()
        .route("/api/stage1/challenges", get(list_challenges))
        .route("/api/stage1/submit", post(submit))
        .route("/api/stage1/vocab", get(list_vocab).post(update_vocab))
}

async fn list_challenges(
    State(state): State<AppState>,
    _auth_user: AuthUser,
    Query(q): Query<Stage1Query>,
) -> Result<ApiResponse<Vec<Stage1ChallengeDoc>>, AppError> {
    let list = Stage1Service::list_challenges(&state.db, q.kind.as_deref()).await?;
    Ok(ApiResponse::ok(list))
}

async fn submit(
    State(state): State<AppState>,
    auth_user: AuthUser,
    Json(req): Json<SubmitStage1Request>,
) -> Result<ApiResponse<Stage1SubmissionDoc>, AppError> {
    let sub = Stage1Service::submit(&state.db, &auth_user.user_id, req).await?;
    Ok(ApiResponse::ok(sub))
}

async fn list_vocab(
    State(state): State<AppState>,
    auth_user: AuthUser,
) -> Result<ApiResponse<Vec<VocabSrsDoc>>, AppError> {
    let list = Stage1Repo::list_vocab(&state.db, &auth_user.user_id).await?;
    Ok(ApiResponse::ok(list))
}

async fn update_vocab(
    State(state): State<AppState>,
    auth_user: AuthUser,
    Json(req): Json<UpdateVocabRequest>,
) -> Result<ApiResponse<VocabSrsDoc>, AppError> {
    let doc_item = Stage1Service::update_vocab(&state.db, &auth_user.user_id, req).await?;
    Ok(ApiResponse::ok(doc_item))
}

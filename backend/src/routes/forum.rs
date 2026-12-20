use axum::{
    extract::{Path, Query, State},
    response::Response,
    routing::{get, post},
    Json, Router,
};
use serde::Deserialize;

use crate::core::{
    error::AppError,
    pagination::{PageQuery, Paginated},
    response::{created, ApiResponse},
};
use crate::middleware::auth_extractor::AuthUser;
use crate::models::forum::{
    CreateForumPostRequest, CreateForumReplyRequest, ForumPostDoc, ForumReplyDoc,
};
use crate::services::forum_service::ForumService;
use crate::state::AppState;

#[derive(Deserialize)]
struct UpvoteRequest {
    upvote: bool,
}

pub fn router() -> Router<AppState> {
    Router::new()
        .route("/api/forum/posts", get(list_posts).post(create_post))
        .route(
            "/api/forum/posts/:post_id/replies",
            get(list_replies).post(add_reply),
        )
        .route("/api/forum/posts/:post_id/upvote", post(toggle_upvote))
}

async fn list_posts(
    State(state): State<AppState>,
    _auth_user: AuthUser,
    Query(page): Query<PageQuery>,
) -> Result<ApiResponse<Paginated<ForumPostDoc>>, AppError> {
    let data = ForumService::list_posts(&state.db, page).await?;
    Ok(ApiResponse::ok(data))
}

async fn create_post(
    State(state): State<AppState>,
    auth_user: AuthUser,
    Json(req): Json<CreateForumPostRequest>,
) -> Result<Response, AppError> {
    let post = ForumService::create_post(&state.db, &state.ws_hub, &auth_user.user_id, req).await?;
    Ok(created(post))
}

async fn list_replies(
    State(state): State<AppState>,
    _auth_user: AuthUser,
    Path(post_id): Path<String>,
) -> Result<ApiResponse<Vec<ForumReplyDoc>>, AppError> {
    let list = ForumService::list_replies(&state.db, &post_id).await?;
    Ok(ApiResponse::ok(list))
}

async fn add_reply(
    State(state): State<AppState>,
    auth_user: AuthUser,
    Path(post_id): Path<String>,
    Json(req): Json<CreateForumReplyRequest>,
) -> Result<Response, AppError> {
    let reply = ForumService::add_reply(
        &state.db,
        &state.ws_hub,
        &auth_user.user_id,
        &post_id,
        req,
    )
    .await?;
    Ok(created(reply))
}

async fn toggle_upvote(
    State(state): State<AppState>,
    auth_user: AuthUser,
    Path(post_id): Path<String>,
    Json(req): Json<UpvoteRequest>,
) -> Result<ApiResponse<ForumPostDoc>, AppError> {
    let post = ForumService::toggle_upvote(&state.db, &post_id, &auth_user.user_id, req.upvote).await?;
    Ok(ApiResponse::ok(post))
}

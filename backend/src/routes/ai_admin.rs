use axum::{
    extract::{Path, State},
    routing::{delete, get, post, put},
    Json, Router,
};
use serde::Serialize;

use crate::core::{error::AppError, response::ApiResponse};
use crate::middleware::{auth_extractor::AuthUser, role_guard::AiAdminOnly};
use crate::models::ai_admin::{
    AiClientBundleDto, AiGuardrailPolicyDoc, AiRouteAttemptDoc, AiRoutingRuleDoc,
    AiTelemetrySummaryDto, AiTierDoc, RecordAiTelemetryRequest, UpdateAiGuardrailsRequest,
    UpsertAiRoutingRuleRequest, UpsertAiTierRequest,
};
use crate::repositories::ai_config_repo::AiConfigRepo;
use crate::services::ai_admin_service::AiAdminService;
use crate::state::AppState;

#[derive(Serialize)]
struct DeletedFlag {
    deleted: bool,
}

pub fn router() -> Router<AppState> {
    Router::new()
        .route("/api/ai-admin/client-bundle", get(client_bundle))
        .route("/api/ai-admin/telemetry", post(record_telemetry))
        .route("/api/ai-admin/tiers", get(list_tiers).post(upsert_tier))
        .route("/api/ai-admin/tiers/:id", delete(delete_tier))
        .route(
            "/api/ai-admin/routing",
            get(list_routing).post(upsert_routing),
        )
        .route(
            "/api/ai-admin/guardrails",
            get(get_guardrails).put(update_guardrails),
        )
        .route("/api/ai-admin/telemetry/summary", get(telemetry_summary))
}

async fn client_bundle(
    State(state): State<AppState>,
    _auth_user: AuthUser,
) -> Result<ApiResponse<AiClientBundleDto>, AppError> {
    let bundle = AiAdminService::client_bundle(&state.db).await?;
    Ok(ApiResponse::ok(bundle))
}

async fn record_telemetry(
    State(state): State<AppState>,
    auth_user: AuthUser,
    Json(req): Json<RecordAiTelemetryRequest>,
) -> Result<ApiResponse<AiRouteAttemptDoc>, AppError> {
    let doc = AiAdminService::record_telemetry(&state.db, &auth_user.user_id, req).await?;
    Ok(ApiResponse::ok(doc))
}

async fn list_tiers(
    State(state): State<AppState>,
    _admin: AiAdminOnly,
) -> Result<ApiResponse<Vec<AiTierDoc>>, AppError> {
    let items = AiConfigRepo::list_tiers(&state.db).await?;
    Ok(ApiResponse::ok(items))
}

async fn upsert_tier(
    State(state): State<AppState>,
    _admin: AiAdminOnly,
    Json(req): Json<UpsertAiTierRequest>,
) -> Result<ApiResponse<AiTierDoc>, AppError> {
    let doc = AiAdminService::upsert_tier(&state.db, req).await?;
    Ok(ApiResponse::ok(doc))
}

async fn delete_tier(
    State(state): State<AppState>,
    _admin: AiAdminOnly,
    Path(id): Path<String>,
) -> Result<ApiResponse<DeletedFlag>, AppError> {
    let deleted = AiConfigRepo::delete_tier(&state.db, &id).await?;
    Ok(ApiResponse::ok(DeletedFlag { deleted }))
}

async fn list_routing(
    State(state): State<AppState>,
    _admin: AiAdminOnly,
) -> Result<ApiResponse<Vec<AiRoutingRuleDoc>>, AppError> {
    let items = AiConfigRepo::list_routing_rules(&state.db).await?;
    Ok(ApiResponse::ok(items))
}

async fn upsert_routing(
    State(state): State<AppState>,
    _admin: AiAdminOnly,
    Json(req): Json<UpsertAiRoutingRuleRequest>,
) -> Result<ApiResponse<AiRoutingRuleDoc>, AppError> {
    let doc = AiAdminService::upsert_routing_rule(&state.db, req).await?;
    Ok(ApiResponse::ok(doc))
}

async fn get_guardrails(
    State(state): State<AppState>,
    _admin: AiAdminOnly,
) -> Result<ApiResponse<AiGuardrailPolicyDoc>, AppError> {
    let doc = AiConfigRepo::get_guardrails(&state.db).await?;
    Ok(ApiResponse::ok(doc))
}

async fn update_guardrails(
    State(state): State<AppState>,
    _admin: AiAdminOnly,
    Json(req): Json<UpdateAiGuardrailsRequest>,
) -> Result<ApiResponse<AiGuardrailPolicyDoc>, AppError> {
    let doc = AiAdminService::update_guardrails(&state.db, req).await?;
    Ok(ApiResponse::ok(doc))
}

async fn telemetry_summary(
    State(state): State<AppState>,
    _admin: AiAdminOnly,
) -> Result<ApiResponse<AiTelemetrySummaryDto>, AppError> {
    let summary = AiAdminService::telemetry_summary(&state.db).await?;
    Ok(ApiResponse::ok(summary))
}

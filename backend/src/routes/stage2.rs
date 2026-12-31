use axum::{
    extract::{Query, State},
    routing::{get, post, put},
    Json, Router,
};

use crate::core::{error::AppError, feature_flags::require_stage_enabled, response::ApiResponse};
use crate::middleware::auth_extractor::AuthUser;
use crate::models::stage2::{
    ArenaJudgeRequest, ArenaJudgeResponse, ArenaProblemDto,
    BossBattleActionRequest, BossBattleActionResponse, BossBattleDto, BossBattleDraftRequest,
    BugHunterTicketDto, BugHunterVerifyRequest, BugHunterVerifyResponse,
    CoachDrillDto, CoachHintRequest, CoachHintResponse, CoachRunRequest, CoachRunResponse,
    CodeBattleConfigResponse, CodeBattleEvalRequest, CodeBattleEvalResponse,
    CodeBattleForfeitRequest, CodeBattleStartRequest, CodeBattleStartResponse,
    CodeQuestCatalogResponse, CodeQuestDraftRequest, CodeQuestRunRequest, CodeQuestRunResponse,
    CodeRunHistoryDoc, CodeRunRequest, CodeRunResponse, CodingChallengeDoc,
    CourseModuleCompleteRequest, CourseModuleCompleteResponse, DevPathRunRequest,
    DevPathRunResponse, DevPathTrackDto, LanguageCourseDto, PlaygroundRunRequest,
    PlaygroundRunResponse, PredictorNextQuery,
    PredictorNextResponse, PredictorSkipRequest, PredictorSkipResponse,
    PredictorSubmitRequest, PredictorSubmitResponse, PuzzleDoorDto, PuzzleRunRequest,
    PuzzleRunResponse,
};
use crate::services::stage2_service::Stage2Service;
use crate::state::AppState;

pub fn router() -> Router<AppState> {
    Router::new()
        .route("/api/stage2/challenges", get(list_challenges))
        .route("/api/compiler/execute", post(execute_code))
        .route("/api/compiler/history", get(run_history))
        .route("/api/code-quest/missions", get(list_code_quest_missions))
        .route("/api/code-quest/run", post(run_code_quest))
        .route("/api/code-quest/draft", put(save_code_quest_draft))
        .route("/api/code-battle/config", get(code_battle_config))
        .route("/api/code-battle/start", post(start_code_battle))
        .route("/api/code-battle/run", post(run_code_battle))
        .route("/api/code-battle/submit", post(submit_code_battle))
        .route("/api/code-battle/forfeit", post(forfeit_code_battle))
        .route("/api/bug-hunter/tickets", get(list_bug_tickets))
        .route("/api/bug-hunter/verify", post(verify_bug_fix))
        .route("/api/boss-battle/bosses", get(list_bosses))
        .route("/api/boss-battle/run-sample", post(run_boss_sample))
        .route("/api/boss-battle/attack", post(attack_boss))
        .route("/api/boss-battle/draft", put(save_boss_draft))
        .route("/api/arena/problems", get(list_arena_problems))
        .route("/api/arena/run-sample", post(run_arena_sample))
        .route("/api/arena/submit", post(submit_arena_problem))
        .route("/api/stage2/courses", get(list_courses))
        .route("/api/stage2/courses/complete", post(complete_course_module))
        .route("/api/code-coach/drills", get(list_coach_drills))
        .route("/api/code-coach/hint", post(get_coach_hint))
        .route("/api/code-coach/run", post(run_coach_drill))
        .route("/api/dev-paths", get(list_dev_paths))
        .route("/api/dev-paths/run", post(run_dev_path_milestone))
        .route("/api/code-puzzle/doors", get(list_puzzle_doors))
        .route("/api/code-puzzle/test", post(test_puzzle_door))
        .route("/api/code-puzzle/unlock", post(unlock_puzzle_door))
        .route("/api/output-predictor/next", get(next_predictor_snippet))
        .route("/api/output-predictor/submit", post(submit_predictor_answer))
        .route("/api/output-predictor/skip", post(skip_predictor_snippet))
        .route("/api/playground/run", post(run_playground_code))
}

async fn run_playground_code(
    State(state): State<AppState>,
    auth_user: AuthUser,
    Json(req): Json<PlaygroundRunRequest>,
) -> Result<ApiResponse<PlaygroundRunResponse>, AppError> {
    require_stage_enabled(&state, 2, auth_user.role).await?;
    let res = Stage2Service::run_playground(
        &state.db,
        &state.http_client,
        &state.config.piston_url,
        &auth_user.user_id,
        req,
    )
    .await?;
    Ok(ApiResponse::ok(res))
}

async fn next_predictor_snippet(
    State(state): State<AppState>,
    auth_user: AuthUser,
    Query(q): Query<PredictorNextQuery>,
) -> Result<ApiResponse<PredictorNextResponse>, AppError> {
    require_stage_enabled(&state, 2, auth_user.role).await?;
    let res = Stage2Service::next_predictor_snippet(
        &state.db,
        &auth_user.user_id,
        q.difficulty.as_deref(),
        q.exclude_id.as_deref(),
    )
    .await?;
    Ok(ApiResponse::ok(res))
}

async fn submit_predictor_answer(
    State(state): State<AppState>,
    auth_user: AuthUser,
    Json(req): Json<PredictorSubmitRequest>,
) -> Result<ApiResponse<PredictorSubmitResponse>, AppError> {
    require_stage_enabled(&state, 2, auth_user.role).await?;
    let res = Stage2Service::submit_predictor_answer(&state.db, &auth_user.user_id, req).await?;
    Ok(ApiResponse::ok(res))
}

async fn skip_predictor_snippet(
    State(state): State<AppState>,
    auth_user: AuthUser,
    Json(req): Json<PredictorSkipRequest>,
) -> Result<ApiResponse<PredictorSkipResponse>, AppError> {
    require_stage_enabled(&state, 2, auth_user.role).await?;
    let res = Stage2Service::skip_predictor_snippet(&state.db, &auth_user.user_id, req).await?;
    Ok(ApiResponse::ok(res))
}

async fn list_puzzle_doors(
    State(state): State<AppState>,
    auth_user: AuthUser,
) -> Result<ApiResponse<Vec<PuzzleDoorDto>>, AppError> {
    require_stage_enabled(&state, 2, auth_user.role).await?;
    let list = Stage2Service::list_puzzle_doors(&state.db, &auth_user.user_id).await?;
    Ok(ApiResponse::ok(list))
}

async fn test_puzzle_door(
    State(state): State<AppState>,
    auth_user: AuthUser,
    Json(req): Json<PuzzleRunRequest>,
) -> Result<ApiResponse<PuzzleRunResponse>, AppError> {
    require_stage_enabled(&state, 2, auth_user.role).await?;
    let res = Stage2Service::run_puzzle_door(
        &state.db,
        &state.http_client,
        &state.config.piston_url,
        &auth_user.user_id,
        req,
        false,
    )
    .await?;
    Ok(ApiResponse::ok(res))
}

async fn unlock_puzzle_door(
    State(state): State<AppState>,
    auth_user: AuthUser,
    Json(req): Json<PuzzleRunRequest>,
) -> Result<ApiResponse<PuzzleRunResponse>, AppError> {
    require_stage_enabled(&state, 2, auth_user.role).await?;
    let res = Stage2Service::run_puzzle_door(
        &state.db,
        &state.http_client,
        &state.config.piston_url,
        &auth_user.user_id,
        req,
        true,
    )
    .await?;
    Ok(ApiResponse::ok(res))
}

async fn list_dev_paths(
    State(state): State<AppState>,
    auth_user: AuthUser,
) -> Result<ApiResponse<Vec<DevPathTrackDto>>, AppError> {
    require_stage_enabled(&state, 2, auth_user.role).await?;
    let list = Stage2Service::list_dev_paths(&state.db, &auth_user.user_id).await?;
    Ok(ApiResponse::ok(list))
}

async fn run_dev_path_milestone(
    State(state): State<AppState>,
    auth_user: AuthUser,
    Json(req): Json<DevPathRunRequest>,
) -> Result<ApiResponse<DevPathRunResponse>, AppError> {
    require_stage_enabled(&state, 2, auth_user.role).await?;
    let res = Stage2Service::run_dev_path_milestone(
        &state.db,
        &state.http_client,
        &state.config.piston_url,
        &auth_user.user_id,
        req,
    )
    .await?;
    Ok(ApiResponse::ok(res))
}

async fn list_coach_drills(
    State(state): State<AppState>,
    auth_user: AuthUser,
) -> Result<ApiResponse<Vec<CoachDrillDto>>, AppError> {
    require_stage_enabled(&state, 2, auth_user.role).await?;
    let list = Stage2Service::list_coach_drills(&state.db, &auth_user.user_id).await?;
    Ok(ApiResponse::ok(list))
}

async fn get_coach_hint(
    State(state): State<AppState>,
    auth_user: AuthUser,
    Json(req): Json<CoachHintRequest>,
) -> Result<ApiResponse<CoachHintResponse>, AppError> {
    require_stage_enabled(&state, 2, auth_user.role).await?;
    let res = Stage2Service::get_coach_hint(&state.db, &auth_user.user_id, req).await?;
    Ok(ApiResponse::ok(res))
}

async fn run_coach_drill(
    State(state): State<AppState>,
    auth_user: AuthUser,
    Json(req): Json<CoachRunRequest>,
) -> Result<ApiResponse<CoachRunResponse>, AppError> {
    require_stage_enabled(&state, 2, auth_user.role).await?;
    let res = Stage2Service::run_coach_drill(
        &state.db,
        &state.http_client,
        &state.config.piston_url,
        &auth_user.user_id,
        req,
    )
    .await?;
    Ok(ApiResponse::ok(res))
}

async fn list_courses(
    State(state): State<AppState>,
    auth_user: AuthUser,
) -> Result<ApiResponse<Vec<LanguageCourseDto>>, AppError> {
    require_stage_enabled(&state, 2, auth_user.role).await?;
    let list = Stage2Service::list_courses(&state.db, &auth_user.user_id).await?;
    Ok(ApiResponse::ok(list))
}

async fn complete_course_module(
    State(state): State<AppState>,
    auth_user: AuthUser,
    Json(req): Json<CourseModuleCompleteRequest>,
) -> Result<ApiResponse<CourseModuleCompleteResponse>, AppError> {
    require_stage_enabled(&state, 2, auth_user.role).await?;
    let res = Stage2Service::complete_course_module(&state.db, &auth_user.user_id, req).await?;
    Ok(ApiResponse::ok(res))
}

async fn list_arena_problems(
    State(state): State<AppState>,
    auth_user: AuthUser,
) -> Result<ApiResponse<Vec<ArenaProblemDto>>, AppError> {
    require_stage_enabled(&state, 2, auth_user.role).await?;
    let list = Stage2Service::list_arena_problems(&state.db, &auth_user.user_id).await?;
    Ok(ApiResponse::ok(list))
}

async fn run_arena_sample(
    State(state): State<AppState>,
    auth_user: AuthUser,
    Json(req): Json<ArenaJudgeRequest>,
) -> Result<ApiResponse<ArenaJudgeResponse>, AppError> {
    require_stage_enabled(&state, 2, auth_user.role).await?;
    let res = Stage2Service::judge_arena_problem(
        &state.db,
        &state.http_client,
        &state.config.piston_url,
        &auth_user.user_id,
        req,
        true,
    )
    .await?;
    Ok(ApiResponse::ok(res))
}

async fn submit_arena_problem(
    State(state): State<AppState>,
    auth_user: AuthUser,
    Json(req): Json<ArenaJudgeRequest>,
) -> Result<ApiResponse<ArenaJudgeResponse>, AppError> {
    require_stage_enabled(&state, 2, auth_user.role).await?;
    let res = Stage2Service::judge_arena_problem(
        &state.db,
        &state.http_client,
        &state.config.piston_url,
        &auth_user.user_id,
        req,
        false,
    )
    .await?;
    Ok(ApiResponse::ok(res))
}

async fn list_bosses(
    State(state): State<AppState>,
    auth_user: AuthUser,
) -> Result<ApiResponse<Vec<BossBattleDto>>, AppError> {
    require_stage_enabled(&state, 2, auth_user.role).await?;
    let list = Stage2Service::list_bosses(&state.db, &auth_user.user_id).await?;
    Ok(ApiResponse::ok(list))
}

async fn run_boss_sample(
    State(state): State<AppState>,
    auth_user: AuthUser,
    Json(req): Json<BossBattleActionRequest>,
) -> Result<ApiResponse<BossBattleActionResponse>, AppError> {
    require_stage_enabled(&state, 2, auth_user.role).await?;
    let res = Stage2Service::execute_boss_action(
        &state.db,
        &state.http_client,
        &state.config.piston_url,
        &auth_user.user_id,
        req,
        true,
    )
    .await?;
    Ok(ApiResponse::ok(res))
}

async fn attack_boss(
    State(state): State<AppState>,
    auth_user: AuthUser,
    Json(req): Json<BossBattleActionRequest>,
) -> Result<ApiResponse<BossBattleActionResponse>, AppError> {
    require_stage_enabled(&state, 2, auth_user.role).await?;
    let res = Stage2Service::execute_boss_action(
        &state.db,
        &state.http_client,
        &state.config.piston_url,
        &auth_user.user_id,
        req,
        false,
    )
    .await?;
    Ok(ApiResponse::ok(res))
}

async fn save_boss_draft(
    State(state): State<AppState>,
    auth_user: AuthUser,
    Json(req): Json<BossBattleDraftRequest>,
) -> Result<ApiResponse<serde_json::Value>, AppError> {
    require_stage_enabled(&state, 2, auth_user.role).await?;
    Stage2Service::save_boss_draft(&state.db, &auth_user.user_id, req).await?;
    Ok(ApiResponse::ok(serde_json::json!({ "saved": true })))
}

async fn list_bug_tickets(
    State(state): State<AppState>,
    auth_user: AuthUser,
) -> Result<ApiResponse<Vec<BugHunterTicketDto>>, AppError> {
    require_stage_enabled(&state, 2, auth_user.role).await?;
    let tickets = Stage2Service::list_bug_tickets(&state.db, &auth_user.user_id).await?;
    Ok(ApiResponse::ok(tickets))
}

async fn verify_bug_fix(
    State(state): State<AppState>,
    auth_user: AuthUser,
    Json(req): Json<BugHunterVerifyRequest>,
) -> Result<ApiResponse<BugHunterVerifyResponse>, AppError> {
    require_stage_enabled(&state, 2, auth_user.role).await?;
    let res = Stage2Service::verify_bug_fix(
        &state.db,
        &state.http_client,
        &state.config.piston_url,
        &auth_user.user_id,
        req,
    )
    .await?;
    Ok(ApiResponse::ok(res))
}

async fn code_battle_config(
    State(state): State<AppState>,
    auth_user: AuthUser,
) -> Result<ApiResponse<CodeBattleConfigResponse>, AppError> {
    require_stage_enabled(&state, 2, auth_user.role).await?;
    let cfg = Stage2Service::code_battle_config(&state.db, &auth_user.user_id).await?;
    Ok(ApiResponse::ok(cfg))
}

async fn start_code_battle(
    State(state): State<AppState>,
    auth_user: AuthUser,
    Json(req): Json<CodeBattleStartRequest>,
) -> Result<ApiResponse<CodeBattleStartResponse>, AppError> {
    require_stage_enabled(&state, 2, auth_user.role).await?;
    let res = Stage2Service::start_code_battle(&state.db, &auth_user.user_id, req).await?;
    Ok(ApiResponse::ok(res))
}

async fn run_code_battle(
    State(state): State<AppState>,
    auth_user: AuthUser,
    Json(req): Json<CodeBattleEvalRequest>,
) -> Result<ApiResponse<CodeBattleEvalResponse>, AppError> {
    require_stage_enabled(&state, 2, auth_user.role).await?;
    let res = Stage2Service::eval_code_battle(
        &state.db,
        &state.http_client,
        &state.config.piston_url,
        &auth_user.user_id,
        req,
        false,
    )
    .await?;
    Ok(ApiResponse::ok(res))
}

async fn submit_code_battle(
    State(state): State<AppState>,
    auth_user: AuthUser,
    Json(req): Json<CodeBattleEvalRequest>,
) -> Result<ApiResponse<CodeBattleEvalResponse>, AppError> {
    require_stage_enabled(&state, 2, auth_user.role).await?;
    let res = Stage2Service::eval_code_battle(
        &state.db,
        &state.http_client,
        &state.config.piston_url,
        &auth_user.user_id,
        req,
        true,
    )
    .await?;
    Ok(ApiResponse::ok(res))
}

async fn forfeit_code_battle(
    State(state): State<AppState>,
    auth_user: AuthUser,
    Json(req): Json<CodeBattleForfeitRequest>,
) -> Result<ApiResponse<serde_json::Value>, AppError> {
    require_stage_enabled(&state, 2, auth_user.role).await?;
    let res = Stage2Service::forfeit_code_battle(&state.db, &auth_user.user_id, req).await?;
    Ok(ApiResponse::ok(res))
}

async fn list_code_quest_missions(
    State(state): State<AppState>,
    auth_user: AuthUser,
) -> Result<ApiResponse<CodeQuestCatalogResponse>, AppError> {
    require_stage_enabled(&state, 2, auth_user.role).await?;
    let catalog = Stage2Service::list_code_quest_missions(&state.db, &auth_user.user_id).await?;
    Ok(ApiResponse::ok(catalog))
}

async fn run_code_quest(
    State(state): State<AppState>,
    auth_user: AuthUser,
    Json(req): Json<CodeQuestRunRequest>,
) -> Result<ApiResponse<CodeQuestRunResponse>, AppError> {
    require_stage_enabled(&state, 2, auth_user.role).await?;
    let res = Stage2Service::run_code_quest(
        &state.db,
        &state.http_client,
        &state.config.piston_url,
        &auth_user.user_id,
        req,
    )
    .await?;
    Ok(ApiResponse::ok(res))
}

async fn save_code_quest_draft(
    State(state): State<AppState>,
    auth_user: AuthUser,
    Json(req): Json<CodeQuestDraftRequest>,
) -> Result<ApiResponse<serde_json::Value>, AppError> {
    require_stage_enabled(&state, 2, auth_user.role).await?;
    Stage2Service::save_code_quest_draft(&state.db, &auth_user.user_id, req).await?;
    Ok(ApiResponse::ok(serde_json::json!({ "saved": true })))
}

async fn list_challenges(
    State(state): State<AppState>,
    _auth_user: AuthUser,
) -> Result<ApiResponse<Vec<CodingChallengeDoc>>, AppError> {
    let list = Stage2Service::list_challenges(&state.db).await?;
    Ok(ApiResponse::ok(list))
}

async fn execute_code(
    State(state): State<AppState>,
    auth_user: AuthUser,
    Json(req): Json<CodeRunRequest>,
) -> Result<ApiResponse<CodeRunResponse>, AppError> {
    require_stage_enabled(&state, 2, auth_user.role).await?;
    let res = Stage2Service::execute_code(
        &state.db,
        &state.http_client,
        &state.config.piston_url,
        &auth_user.user_id,
        req,
    )
    .await?;
    Ok(ApiResponse::ok(res))
}

async fn run_history(
    State(state): State<AppState>,
    auth_user: AuthUser,
) -> Result<ApiResponse<Vec<CodeRunHistoryDoc>>, AppError> {
    let list = Stage2Service::list_history(&state.db, &auth_user.user_id).await?;
    Ok(ApiResponse::ok(list))
}

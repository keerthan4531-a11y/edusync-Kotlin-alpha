use axum::{
    extract::{Path, State},
    response::Response,
    routing::{delete, get, patch, post},
    Json, Router,
};
use serde::{Deserialize, Serialize};

use crate::core::{
    error::AppError,
    response::{created, ApiResponse},
};
use crate::middleware::{auth_extractor::AuthUser, role_guard::FacultyOnly};
use crate::models::classroom::{
    AnnouncementDoc, AssignmentDoc, ClassroomDto, ClassroomInviteDoc, ClassroomMaterialDoc,
    ClassroomMessageDoc, ClassroomPersonDto, CreateAnnouncementRequest, CreateAssignmentRequest,
    CreateClassroomRequest, GradeSubmissionRequest, JoinClassroomRequest, ReactAnnouncementRequest,
    ReplyAnnouncementRequest, SendClassroomMessageRequest, SubmissionDoc, SubmitAssignmentRequest,
    UpdateAnnouncementRequest, UpdateAssignmentRequest, UpdateClassroomRequest,
};
use crate::services::classroom_mgmt_service::ClassroomMgmtService;
use crate::services::classroom_service::ClassroomService;
use crate::state::AppState;

#[derive(Deserialize)]
struct InviteRespondRequest {
    accept: bool,
}

#[derive(Serialize)]
struct OkMessage {
    message: &'static str,
}

pub fn router() -> Router<AppState> {
    Router::new()
        .route("/api/classrooms", get(student_classrooms))
        .route("/api/classrooms/join", post(join_by_code))
        .route("/api/classrooms/invites", get(list_invites))
        .route("/api/classrooms/invites/:invite_id/respond", post(respond_invite))
        .route("/api/classrooms/:classroom_id/leave", post(leave_classroom))
        .route("/api/classrooms/:classroom_id/people", get(list_people))
        .route("/api/classrooms/:classroom_id/materials", get(list_member_materials))
        .route(
            "/api/classrooms/announcements/:announcement_id/react",
            post(react_announcement),
        )
        .route(
            "/api/classrooms/announcements/:announcement_id/reply",
            post(reply_announcement),
        )
        .route(
            "/api/classrooms/:classroom_id/messages",
            get(list_messages).post(send_message),
        )
        .route("/api/classrooms/announcements", get(student_announcements))
        .route("/api/classrooms/assignments", get(student_assignments))
        .route("/api/classrooms/submissions", get(student_submissions))
        .route(
            "/api/assignments/:assignment_id/submit",
            post(submit_assignment),
        )
        .route(
            "/api/assignments/:assignment_id/submission",
            delete(unsubmit_assignment),
        )
        .route(
            "/api/faculty/classrooms",
            get(faculty_classrooms).post(create_classroom),
        )
        .route(
            "/api/faculty/classrooms/:classroom_id",
            patch(update_classroom).delete(delete_classroom),
        )
        .route(
            "/api/faculty/classrooms/:classroom_id/regenerate-code",
            post(regenerate_code),
        )
        .route(
            "/api/faculty/announcements/:announcement_id",
            patch(update_announcement).delete(delete_announcement),
        )
        .route(
            "/api/faculty/assignments/:assignment_id",
            patch(update_assignment).delete(delete_assignment),
        )
        .route(
            "/api/faculty/classrooms/:classroom_id/announcements",
            get(list_faculty_announcements).post(post_announcement),
        )
        .route(
            "/api/faculty/classrooms/:classroom_id/assignments",
            get(list_faculty_assignments).post(create_assignment),
        )
        .route(
            "/api/faculty/assignments/:assignment_id/submissions",
            get(assignment_submissions),
        )
        .route("/api/faculty/submissions/:submission_id/grade", post(grade_submission))
}

async fn student_classrooms(
    State(state): State<AppState>,
    auth_user: AuthUser,
) -> Result<ApiResponse<Vec<ClassroomDto>>, AppError> {
    let items = ClassroomService::list_for_student(&state.db, &auth_user.user_id).await?;
    Ok(ApiResponse::ok(items))
}

async fn join_by_code(
    State(state): State<AppState>,
    auth_user: AuthUser,
    Json(req): Json<JoinClassroomRequest>,
) -> Result<ApiResponse<ClassroomDto>, AppError> {
    let cls = ClassroomService::join_by_code(
        &state.db,
        &state.ws_hub,
        &auth_user.user_id,
        &req.code,
    )
    .await?;
    Ok(ApiResponse::ok(cls))
}

async fn list_invites(
    State(state): State<AppState>,
    auth_user: AuthUser,
) -> Result<ApiResponse<Vec<ClassroomInviteDoc>>, AppError> {
    let list = ClassroomService::list_invites(&state.db, &auth_user.user_id).await?;
    Ok(ApiResponse::ok(list))
}

async fn respond_invite(
    State(state): State<AppState>,
    auth_user: AuthUser,
    Path(invite_id): Path<String>,
    Json(req): Json<InviteRespondRequest>,
) -> Result<ApiResponse<OkMessage>, AppError> {
    ClassroomService::respond_invite(
        &state.db,
        &state.ws_hub,
        &auth_user.user_id,
        &invite_id,
        req.accept,
    )
    .await?;
    Ok(ApiResponse::ok(OkMessage {
        message: "Invite processed",
    }))
}

async fn list_messages(
    State(state): State<AppState>,
    auth_user: AuthUser,
    Path(classroom_id): Path<String>,
) -> Result<ApiResponse<Vec<ClassroomMessageDoc>>, AppError> {
    let items =
        ClassroomService::list_messages(&state.db, &auth_user.user_id, &classroom_id).await?;
    Ok(ApiResponse::ok(items))
}

async fn send_message(
    State(state): State<AppState>,
    auth_user: AuthUser,
    Path(classroom_id): Path<String>,
    Json(req): Json<SendClassroomMessageRequest>,
) -> Result<Response, AppError> {
    let msg = ClassroomService::send_message(
        &state.db,
        &state.ws_hub,
        &auth_user.user_id,
        &classroom_id,
        req,
    )
    .await?;
    Ok(created(msg))
}

async fn student_announcements(
    State(state): State<AppState>,
    auth_user: AuthUser,
) -> Result<ApiResponse<Vec<AnnouncementDoc>>, AppError> {
    let list = ClassroomService::list_announcements_for_student(&state.db, &auth_user.user_id).await?;
    Ok(ApiResponse::ok(list))
}

async fn student_assignments(
    State(state): State<AppState>,
    auth_user: AuthUser,
) -> Result<ApiResponse<Vec<AssignmentDoc>>, AppError> {
    let list = ClassroomService::list_assignments_for_student(&state.db, &auth_user.user_id).await?;
    Ok(ApiResponse::ok(list))
}

async fn student_submissions(
    State(state): State<AppState>,
    auth_user: AuthUser,
) -> Result<ApiResponse<Vec<SubmissionDoc>>, AppError> {
    let list = ClassroomService::list_submissions_for_student(&state.db, &auth_user.user_id).await?;
    Ok(ApiResponse::ok(list))
}

async fn submit_assignment(
    State(state): State<AppState>,
    auth_user: AuthUser,
    Path(assignment_id): Path<String>,
    Json(req): Json<SubmitAssignmentRequest>,
) -> Result<Response, AppError> {
    let sub = ClassroomService::submit_assignment(
        &state.db,
        &state.ws_hub,
        &auth_user.user_id,
        &assignment_id,
        req,
    )
    .await?;
    Ok(created(sub))
}

async fn faculty_classrooms(
    State(state): State<AppState>,
    FacultyOnly(faculty): FacultyOnly,
) -> Result<ApiResponse<Vec<ClassroomDto>>, AppError> {
    let list = ClassroomService::list_for_faculty(&state.db, &faculty.user_id).await?;
    Ok(ApiResponse::ok(list))
}

async fn create_classroom(
    State(state): State<AppState>,
    FacultyOnly(faculty): FacultyOnly,
    Json(req): Json<CreateClassroomRequest>,
) -> Result<Response, AppError> {
    let cls = ClassroomService::create_classroom(&state.db, &faculty.user_id, req).await?;
    Ok(created(cls))
}

async fn list_faculty_announcements(
    State(state): State<AppState>,
    FacultyOnly(faculty): FacultyOnly,
    Path(classroom_id): Path<String>,
) -> Result<ApiResponse<Vec<AnnouncementDoc>>, AppError> {
    let list = ClassroomService::list_announcements_for_faculty(
        &state.db,
        &faculty.user_id,
        &classroom_id,
    )
    .await?;
    Ok(ApiResponse::ok(list))
}

async fn post_announcement(
    State(state): State<AppState>,
    FacultyOnly(faculty): FacultyOnly,
    Path(classroom_id): Path<String>,
    Json(req): Json<CreateAnnouncementRequest>,
) -> Result<Response, AppError> {
    let ann = ClassroomService::post_announcement(
        &state.db,
        &state.ws_hub,
        &faculty.user_id,
        &classroom_id,
        req,
    )
    .await?;
    Ok(created(ann))
}

async fn list_faculty_assignments(
    State(state): State<AppState>,
    FacultyOnly(faculty): FacultyOnly,
    Path(classroom_id): Path<String>,
) -> Result<ApiResponse<Vec<AssignmentDoc>>, AppError> {
    let list = ClassroomService::list_assignments_for_faculty(
        &state.db,
        &faculty.user_id,
        &classroom_id,
    )
    .await?;
    Ok(ApiResponse::ok(list))
}

async fn create_assignment(
    State(state): State<AppState>,
    FacultyOnly(faculty): FacultyOnly,
    Path(classroom_id): Path<String>,
    Json(req): Json<CreateAssignmentRequest>,
) -> Result<Response, AppError> {
    let asg = ClassroomService::create_assignment(
        &state.db,
        &state.ws_hub,
        &faculty.user_id,
        &classroom_id,
        req,
    )
    .await?;
    Ok(created(asg))
}

async fn assignment_submissions(
    State(state): State<AppState>,
    FacultyOnly(faculty): FacultyOnly,
    Path(assignment_id): Path<String>,
) -> Result<ApiResponse<Vec<SubmissionDoc>>, AppError> {
    let list =
        ClassroomService::list_submissions_for_assignment(&state.db, &faculty.user_id, &assignment_id)
            .await?;
    Ok(ApiResponse::ok(list))
}

async fn grade_submission(
    State(state): State<AppState>,
    FacultyOnly(faculty): FacultyOnly,
    Path(submission_id): Path<String>,
    Json(req): Json<GradeSubmissionRequest>,
) -> Result<ApiResponse<SubmissionDoc>, AppError> {
    let graded = ClassroomService::grade_submission(
        &state.db,
        &state.ws_hub,
        &faculty.user_id,
        &submission_id,
        req,
    )
    .await?;
    Ok(ApiResponse::ok(graded))
}

async fn leave_classroom(
    State(state): State<AppState>,
    auth_user: AuthUser,
    Path(classroom_id): Path<String>,
) -> Result<ApiResponse<OkMessage>, AppError> {
    ClassroomMgmtService::leave_classroom(&state.db, &auth_user.user_id, &classroom_id).await?;
    Ok(ApiResponse::ok(OkMessage {
        message: "Left classroom",
    }))
}

async fn list_people(
    State(state): State<AppState>,
    auth_user: AuthUser,
    Path(classroom_id): Path<String>,
) -> Result<ApiResponse<Vec<ClassroomPersonDto>>, AppError> {
    let items =
        ClassroomMgmtService::list_people_for_member(&state.db, &auth_user.user_id, &classroom_id)
            .await?;
    Ok(ApiResponse::ok(items))
}

async fn list_member_materials(
    State(state): State<AppState>,
    auth_user: AuthUser,
    Path(classroom_id): Path<String>,
) -> Result<ApiResponse<Vec<ClassroomMaterialDoc>>, AppError> {
    let items = ClassroomMgmtService::list_materials_for_member(
        &state.db,
        &auth_user.user_id,
        &classroom_id,
    )
    .await?;
    Ok(ApiResponse::ok(items))
}

async fn react_announcement(
    State(state): State<AppState>,
    auth_user: AuthUser,
    Path(announcement_id): Path<String>,
    Json(req): Json<ReactAnnouncementRequest>,
) -> Result<ApiResponse<AnnouncementDoc>, AppError> {
    let ann = ClassroomMgmtService::toggle_reaction(
        &state.db,
        &state.ws_hub,
        &auth_user.user_id,
        &announcement_id,
        req,
    )
    .await?;
    Ok(ApiResponse::ok(ann))
}

async fn reply_announcement(
    State(state): State<AppState>,
    auth_user: AuthUser,
    Path(announcement_id): Path<String>,
    Json(req): Json<ReplyAnnouncementRequest>,
) -> Result<ApiResponse<AnnouncementDoc>, AppError> {
    let ann = ClassroomMgmtService::reply_announcement(
        &state.db,
        &state.ws_hub,
        &auth_user.user_id,
        &announcement_id,
        req,
    )
    .await?;
    Ok(ApiResponse::ok(ann))
}

async fn unsubmit_assignment(
    State(state): State<AppState>,
    auth_user: AuthUser,
    Path(assignment_id): Path<String>,
) -> Result<ApiResponse<OkMessage>, AppError> {
    ClassroomMgmtService::unsubmit_assignment(&state.db, &auth_user.user_id, &assignment_id)
        .await?;
    Ok(ApiResponse::ok(OkMessage {
        message: "Submission withdrawn",
    }))
}

async fn update_classroom(
    State(state): State<AppState>,
    FacultyOnly(faculty): FacultyOnly,
    Path(classroom_id): Path<String>,
    Json(req): Json<UpdateClassroomRequest>,
) -> Result<ApiResponse<ClassroomDto>, AppError> {
    let updated =
        ClassroomMgmtService::update_classroom(&state.db, &faculty.user_id, &classroom_id, req)
            .await?;
    Ok(ApiResponse::ok(updated))
}

async fn delete_classroom(
    State(state): State<AppState>,
    FacultyOnly(faculty): FacultyOnly,
    Path(classroom_id): Path<String>,
) -> Result<ApiResponse<OkMessage>, AppError> {
    ClassroomMgmtService::delete_classroom(&state.db, &faculty.user_id, &classroom_id).await?;
    Ok(ApiResponse::ok(OkMessage {
        message: "Classroom deleted",
    }))
}

async fn regenerate_code(
    State(state): State<AppState>,
    FacultyOnly(faculty): FacultyOnly,
    Path(classroom_id): Path<String>,
) -> Result<ApiResponse<ClassroomDto>, AppError> {
    let updated =
        ClassroomMgmtService::regenerate_code(&state.db, &faculty.user_id, &classroom_id).await?;
    Ok(ApiResponse::ok(updated))
}

async fn update_announcement(
    State(state): State<AppState>,
    FacultyOnly(faculty): FacultyOnly,
    Path(announcement_id): Path<String>,
    Json(req): Json<UpdateAnnouncementRequest>,
) -> Result<ApiResponse<AnnouncementDoc>, AppError> {
    let updated = ClassroomMgmtService::update_announcement(
        &state.db,
        &faculty.user_id,
        &announcement_id,
        req,
    )
    .await?;
    Ok(ApiResponse::ok(updated))
}

async fn delete_announcement(
    State(state): State<AppState>,
    FacultyOnly(faculty): FacultyOnly,
    Path(announcement_id): Path<String>,
) -> Result<ApiResponse<OkMessage>, AppError> {
    ClassroomMgmtService::delete_announcement(&state.db, &faculty.user_id, &announcement_id)
        .await?;
    Ok(ApiResponse::ok(OkMessage {
        message: "Announcement deleted",
    }))
}

async fn update_assignment(
    State(state): State<AppState>,
    FacultyOnly(faculty): FacultyOnly,
    Path(assignment_id): Path<String>,
    Json(req): Json<UpdateAssignmentRequest>,
) -> Result<ApiResponse<AssignmentDoc>, AppError> {
    let updated =
        ClassroomMgmtService::update_assignment(&state.db, &faculty.user_id, &assignment_id, req)
            .await?;
    Ok(ApiResponse::ok(updated))
}

async fn delete_assignment(
    State(state): State<AppState>,
    FacultyOnly(faculty): FacultyOnly,
    Path(assignment_id): Path<String>,
) -> Result<ApiResponse<OkMessage>, AppError> {
    ClassroomMgmtService::delete_assignment(&state.db, &faculty.user_id, &assignment_id).await?;
    Ok(ApiResponse::ok(OkMessage {
        message: "Assignment deleted",
    }))
}

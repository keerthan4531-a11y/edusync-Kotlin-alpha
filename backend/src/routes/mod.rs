pub mod admin;
pub mod auth;
pub mod classrooms;
pub mod credits;
pub mod faculty_academics;
pub mod forum;
pub mod health;
pub mod hod_approvals;
pub mod hod_curriculum;
pub mod hod_dashboard;
pub mod hod_reports;
pub mod hod_resources;
pub mod mail;
pub mod notifications;
pub mod stage1;
pub mod stage2;
pub mod stage3;
pub mod stage4;
pub mod student;
pub mod users;

use axum::Router;

use crate::state::AppState;

pub fn build_router() -> Router<AppState> {
    Router::new()
        .merge(health::router())
        .merge(auth::router())
        .merge(users::router())
        .merge(credits::router())
        .merge(student::router())
        .merge(classrooms::router())
        .merge(mail::router())
        .merge(notifications::router())
        .merge(forum::router())
        .merge(faculty_academics::router())
        .merge(hod_dashboard::router())
        .merge(hod_approvals::router())
        .merge(hod_curriculum::router())
        .merge(hod_resources::router())
        .merge(hod_reports::router())
        .merge(stage1::router())
        .merge(stage2::router())
        .merge(stage3::router())
        .merge(stage4::router())
        .merge(admin::router())
}

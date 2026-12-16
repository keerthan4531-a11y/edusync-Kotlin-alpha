pub mod admin;
pub mod auth;
pub mod classrooms;
pub mod credits;
pub mod forum;
pub mod health;
pub mod mail;
pub mod notifications;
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
        .merge(admin::router())
}

pub mod admin;
pub mod auth;
pub mod credits;
pub mod health;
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
        .merge(admin::router())
}

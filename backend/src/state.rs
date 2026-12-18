use mongodb::Database;

use crate::config::env::AppConfig;
use crate::core::cache::TtlCache;
use crate::models::{admin::AppControlConfigDoc, student::LeaderboardEntryDto};
use crate::ws::hub::WsHub;

#[derive(Clone)]
pub struct AppState {
    pub config: AppConfig,
    pub db: Database,
    pub ws_hub: WsHub,
    pub http_client: reqwest::Client,
    pub app_config_cache: TtlCache<AppControlConfigDoc>,
    pub leaderboard_cache: TtlCache<Vec<LeaderboardEntryDto>>,
}

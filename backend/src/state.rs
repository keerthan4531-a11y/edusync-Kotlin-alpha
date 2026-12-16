use mongodb::Database;

use crate::config::env::AppConfig;
use crate::ws::hub::WsHub;

#[derive(Clone)]
pub struct AppState {
    pub config: AppConfig,
    pub db: Database,
    pub ws_hub: WsHub,
}

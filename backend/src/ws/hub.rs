use serde::Serialize;
use std::collections::HashMap;
use std::sync::Arc;
use tokio::sync::{broadcast, RwLock};

#[derive(Debug, Clone, Serialize)]
pub struct WsEvent {
    pub event_type: String,
    pub payload: serde_json::Value,
}

/// Real-time broadcast hub for per-user notifications/mail and global/classroom events
#[derive(Clone)]
pub struct WsHub {
    user_channels: Arc<RwLock<HashMap<String, broadcast::Sender<String>>>>,
    room_channels: Arc<RwLock<HashMap<String, broadcast::Sender<String>>>>,
    global_tx: broadcast::Sender<String>,
}

impl WsHub {
    pub fn new() -> Self {
        let (global_tx, _) = broadcast::channel(256);
        Self {
            user_channels: Arc::new(RwLock::new(HashMap::new())),
            room_channels: Arc::new(RwLock::new(HashMap::new())),
            global_tx,
        }
    }

    pub async fn subscribe_room(&self, room_id: &str) -> broadcast::Receiver<String> {
        let mut map = self.room_channels.write().await;
        let tx = map.entry(room_id.to_string()).or_insert_with(|| {
            let (tx, _) = broadcast::channel(64);
            tx
        });
        tx.subscribe()
    }

    pub async fn send_to_room(&self, room_id: &str, event: WsEvent) {
        if let Ok(json) = serde_json::to_string(&event) {
            let map = self.room_channels.read().await;
            if let Some(tx) = map.get(room_id) {
                let _ = tx.send(json);
            }
        }
    }

    pub async fn subscribe_user(&self, user_id: &str) -> broadcast::Receiver<String> {
        let mut map = self.user_channels.write().await;
        let tx = map.entry(user_id.to_string()).or_insert_with(|| {
            let (tx, _) = broadcast::channel(64);
            tx
        });
        tx.subscribe()
    }

    pub fn subscribe_global(&self) -> broadcast::Receiver<String> {
        self.global_tx.subscribe()
    }

    pub async fn send_to_user(&self, user_id: &str, event: WsEvent) {
        if let Ok(json) = serde_json::to_string(&event) {
            let map = self.user_channels.read().await;
            if let Some(tx) = map.get(user_id) {
                let _ = tx.send(json);
            }
        }
    }

    pub fn broadcast_global(&self, event: WsEvent) {
        if let Ok(json) = serde_json::to_string(&event) {
            let _ = self.global_tx.send(json);
        }
    }
}

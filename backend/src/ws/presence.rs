use axum::{
    extract::{
        ws::{Message, WebSocket, WebSocketUpgrade},
        Query, State,
    },
    response::Response,
    routing::get,
    Router,
};
use serde::Deserialize;

use crate::core::error::AppError;
use crate::state::AppState;
use crate::ws::hub::{verify_ws_access, WsEvent};

#[derive(Deserialize)]
struct PresenceQuery {
    token: String,
    room: Option<String>,
}

#[derive(Deserialize)]
struct ClientPresenceFrame {
    event_type: Option<String>, // typing | heartbeat
}

pub fn router() -> Router<AppState> {
    Router::new().route("/ws/presence", get(ws_handler))
}

async fn ws_handler(
    ws: WebSocketUpgrade,
    State(state): State<AppState>,
    Query(query): Query<PresenceQuery>,
) -> Result<Response, AppError> {
    let (user_id, _role) = verify_ws_access(&state, &query.token).await?;
    let room = query
        .room
        .as_deref()
        .map(str::trim)
        .filter(|r| !r.is_empty() && r.len() <= 64)
        .unwrap_or("campus")
        .to_string();
    Ok(ws.on_upgrade(move |socket| handle_socket(socket, state, user_id, room)))
}

async fn handle_socket(mut socket: WebSocket, state: AppState, user_id: String, room: String) {
    let room_key = format!("presence:{room}");
    let mut room_rx = state.ws_hub.subscribe_room(&room_key).await;

    state
        .ws_hub
        .send_to_room(
            &room_key,
            WsEvent {
                event_type: "USER_ONLINE".to_string(),
                payload: serde_json::json!({ "user_id": user_id, "room": room }),
            },
        )
        .await;

    loop {
        tokio::select! {
            res = room_rx.recv() => {
                match res {
                    Ok(msg) => {
                        if socket.send(Message::Text(msg)).await.is_err() {
                            break;
                        }
                    }
                    Err(tokio::sync::broadcast::error::RecvError::Lagged(skipped)) => {
                        tracing::debug!(%user_id, %room, skipped, "Presence WS client lagged");
                    }
                    Err(tokio::sync::broadcast::error::RecvError::Closed) => break,
                }
            }
            incoming = socket.recv() => {
                match incoming {
                    Some(Ok(Message::Text(txt))) => {
                        if txt == "ping" {
                            if socket.send(Message::Text("pong".to_string())).await.is_err() {
                                break;
                            }
                        } else if let Ok(frame) = serde_json::from_str::<ClientPresenceFrame>(&txt) {
                            if frame.event_type.as_deref() == Some("typing") {
                                state
                                    .ws_hub
                                    .send_to_room(
                                        &room_key,
                                        WsEvent {
                                            event_type: "USER_TYPING".to_string(),
                                            payload: serde_json::json!({ "user_id": user_id, "room": room }),
                                        },
                                    )
                                    .await;
                            }
                        }
                    }
                    Some(Ok(Message::Ping(p))) => {
                        if socket.send(Message::Pong(p)).await.is_err() {
                            break;
                        }
                    }
                    Some(Ok(Message::Close(_))) | None | Some(Err(_)) => break,
                    _ => {}
                }
            }
        }
    }

    state
        .ws_hub
        .send_to_room(
            &room_key,
            WsEvent {
                event_type: "USER_OFFLINE".to_string(),
                payload: serde_json::json!({ "user_id": user_id, "room": room }),
            },
        )
        .await;
}

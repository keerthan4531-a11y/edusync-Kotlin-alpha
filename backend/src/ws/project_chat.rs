use axum::{
    extract::{
        ws::{Message, WebSocket, WebSocketUpgrade},
        Path, Query, State,
    },
    response::Response,
    routing::get,
    Router,
};
use serde::Deserialize;

use crate::core::error::AppError;
use crate::models::stage3::SendTeamMessageRequest;
use crate::services::stage3_service::Stage3Service;
use crate::state::AppState;
use crate::ws::hub::verify_ws_access;

#[derive(Deserialize)]
struct WsQuery {
    token: String,
}

#[derive(Deserialize)]
struct IncomingChatFrame {
    message: Option<String>,
    content: Option<String>,
}

pub fn router() -> Router<AppState> {
    Router::new().route("/ws/projects/:project_id", get(ws_handler))
}

async fn ws_handler(
    ws: WebSocketUpgrade,
    State(state): State<AppState>,
    Path(project_id): Path<String>,
    Query(query): Query<WsQuery>,
) -> Result<Response, AppError> {
    let (user_id, role) = verify_ws_access(&state, &query.token).await?;
    Stage3Service::require_access(&state.db, &user_id, role.is_staff(), &project_id).await?;
    Ok(ws.on_upgrade(move |socket| handle_socket(socket, state, user_id, project_id)))
}

async fn handle_socket(
    mut socket: WebSocket,
    state: AppState,
    user_id: String,
    project_id: String,
) {
    let mut room_rx = state.ws_hub.subscribe_room(&format!("project:{project_id}")).await;
    let _ = socket
        .send(Message::Text(
            r#"{"event_type":"PROJECT_CONNECTED","payload":{"status":"live"}}"#.to_string(),
        ))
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
                        tracing::debug!(%project_id, skipped, "Project WS client lagged");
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
                            continue;
                        }
                        if let Ok(frame) = serde_json::from_str::<IncomingChatFrame>(&txt) {
                            let body = frame.message.or(frame.content).unwrap_or_default();
                            let trimmed = body.trim();
                            if !trimmed.is_empty() && trimmed.len() <= 2000 {
                                let _ = Stage3Service::send_message(
                                    &state.db,
                                    &state.ws_hub,
                                    &user_id,
                                    &project_id,
                                    SendTeamMessageRequest {
                                        message: trimmed.to_string(),
                                    },
                                )
                                .await;
                            }
                        }
                    }
                    Some(Ok(Message::Ping(p))) => {
                        if socket.send(Message::Pong(p)).await.is_err() { break; }
                    }
                    Some(Ok(Message::Close(_))) | None | Some(Err(_)) => break,
                    _ => {}
                }
            }
        }
    }
}

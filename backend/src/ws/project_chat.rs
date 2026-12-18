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

use crate::core::{error::AppError, jwt::decode_token};
use crate::state::AppState;

#[derive(Deserialize)]
struct WsQuery {
    token: String,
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
    let claims = decode_token(query.token.trim(), &state.config.jwt_secret)?;
    if claims.token_type != "access" {
        return Err(AppError::Unauthorized("Access token required".to_string()));
    }
    Ok(ws.on_upgrade(move |socket| handle_socket(socket, state, project_id)))
}

async fn handle_socket(mut socket: WebSocket, state: AppState, project_id: String) {
    let mut room_rx = state.ws_hub.subscribe_room(&format!("project:{project_id}")).await;
    let _ = socket
        .send(Message::Text(
            r#"{"event_type":"PROJECT_CONNECTED","payload":{"status":"live"}}"#.to_string(),
        ))
        .await;

    loop {
        tokio::select! {
            Ok(msg) = room_rx.recv() => {
                if socket.send(Message::Text(msg)).await.is_err() {
                    break;
                }
            }
            incoming = socket.recv() => {
                match incoming {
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

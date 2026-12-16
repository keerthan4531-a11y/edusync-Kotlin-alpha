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

use crate::core::{error::AppError, jwt::decode_token};
use crate::state::AppState;

#[derive(Deserialize)]
struct WsQuery {
    token: String,
}

pub fn router() -> Router<AppState> {
    Router::new().route("/ws/notifications", get(ws_handler))
}

async fn ws_handler(
    ws: WebSocketUpgrade,
    State(state): State<AppState>,
    Query(query): Query<WsQuery>,
) -> Result<Response, AppError> {
    let claims = decode_token(query.token.trim(), &state.config.jwt_secret)?;
    if claims.token_type != "access" {
        return Err(AppError::Unauthorized("Access token required".to_string()));
    }
    let user_id = claims.sub;
    Ok(ws.on_upgrade(move |socket| handle_socket(socket, state, user_id)))
}

async fn handle_socket(mut socket: WebSocket, state: AppState, user_id: String) {
    let mut user_rx = state.ws_hub.subscribe_user(&user_id).await;
    let mut global_rx = state.ws_hub.subscribe_global();

    let _ = socket
        .send(Message::Text(
            r#"{"event_type":"CONNECTED","payload":{"status":"live"}}"#.to_string(),
        ))
        .await;

    loop {
        tokio::select! {
            Ok(msg) = user_rx.recv() => {
                if socket.send(Message::Text(msg)).await.is_err() {
                    break;
                }
            }
            Ok(msg) = global_rx.recv() => {
                if socket.send(Message::Text(msg)).await.is_err() {
                    break;
                }
            }
            incoming = socket.recv() => {
                match incoming {
                    Some(Ok(Message::Ping(p))) => {
                        if socket.send(Message::Pong(p)).await.is_err() {
                            break;
                        }
                    }
                    Some(Ok(Message::Text(txt))) if txt == "ping" => {
                        if socket.send(Message::Text("pong".to_string())).await.is_err() {
                            break;
                        }
                    }
                    Some(Ok(Message::Close(_))) | None | Some(Err(_)) => break,
                    _ => {}
                }
            }
        }
    }
}

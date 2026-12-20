use axum::http::{header, HeaderMap, HeaderValue};

pub const REFRESH_COOKIE_NAME: &str = "edusync_refresh";

/// Builds a hardened persistent HttpOnly session cookie (Instagram/Facebook style).
pub fn build_refresh_cookie(refresh_token: &str, max_age_secs: i64) -> HeaderValue {
    let val = format!(
        "{}={}; HttpOnly; Secure; SameSite=Lax; Path=/api/auth; Max-Age={}",
        REFRESH_COOKIE_NAME, refresh_token, max_age_secs
    );
    HeaderValue::from_str(&val).unwrap_or_else(|_| HeaderValue::from_static(""))
}

/// Clears the HttpOnly refresh cookie immediately on logout.
pub fn clear_refresh_cookie() -> HeaderValue {
    HeaderValue::from_static(
        "edusync_refresh=; HttpOnly; Secure; SameSite=Lax; Path=/api/auth; Max-Age=0",
    )
}

/// Extracts `edusync_refresh` token value from incoming `Cookie` header if present.
pub fn extract_refresh_cookie(headers: &HeaderMap) -> Option<String> {
    let raw = headers.get(header::COOKIE)?.to_str().ok()?;
    for part in raw.split(';') {
        let trimmed = part.trim();
        if let Some(rest) = trimmed.strip_prefix(&format!("{}=", REFRESH_COOKIE_NAME)) {
            if !rest.is_empty() {
                return Some(rest.to_string());
            }
        }
    }
    None
}

/// Infers a readable device label from User-Agent header.
pub fn device_label_from_headers(headers: &HeaderMap) -> (String, String) {
    let ua = headers
        .get(header::USER_AGENT)
        .and_then(|v| v.to_str().ok())
        .unwrap_or("Unknown Client")
        .chars()
        .take(120)
        .collect::<String>();
    let label = if ua.contains("EduSync-Android") || ua.contains("Android") {
        "Android Phone".to_string()
    } else if ua.contains("iPhone") || ua.contains("iOS") {
        "iPhone".to_string()
    } else if ua.contains("Windows") {
        "Windows Browser".to_string()
    } else if ua.contains("Mac") {
        "Mac Browser".to_string()
    } else {
        "Web / Mobile Client".to_string()
    };
    (label, ua)
}

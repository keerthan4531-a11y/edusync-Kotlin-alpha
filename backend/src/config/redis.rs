use std::time::Duration;

use serde::Deserialize;

/// Optional Upstash Redis REST client with graceful in-memory fallback.
/// Uses existing `reqwest::Client` so zero extra TLS/Redis crates are required.
#[derive(Clone, Debug)]
pub struct RedisClient {
    rest_url: Option<String>,
    rest_token: Option<String>,
    http: reqwest::Client,
}

#[derive(Deserialize)]
struct UpstashPipelineItem {
    result: Option<serde_json::Value>,
}

impl RedisClient {
    pub fn from_env_values(redis_url: Option<&str>, redis_token: Option<&str>) -> Self {
        let rest_url = redis_url
            .map(str::trim)
            .filter(|u| !u.is_empty() && (u.starts_with("https://") || u.starts_with("http://")))
            .map(|u| u.trim_end_matches('/').to_string());
        let rest_token = redis_token
            .map(str::trim)
            .filter(|t| !t.is_empty())
            .map(str::to_string);
        let http = reqwest::Client::builder()
            .timeout(Duration::from_secs(2))
            .build()
            .unwrap_or_else(|_| reqwest::Client::new());
        Self {
            rest_url,
            rest_token,
            http,
        }
    }

    pub fn is_enabled(&self) -> bool {
        self.rest_url.is_some() && self.rest_token.is_some()
    }

    /// Fixed-window atomic counter via Upstash REST `/pipeline` (`INCR` + `EXPIRE NX`).
    /// Returns `None` when Redis is disabled or temporarily unreachable so callers
    /// can transparently fall back to the local in-memory limiter.
    pub async fn incr_window(&self, key: &str, window_secs: u64) -> Option<u64> {
        let (base, token) = (self.rest_url.as_ref()?, self.rest_token.as_ref()?);
        let url = format!("{base}/pipeline");
        let cmds = serde_json::json!([
            ["INCR", key],
            ["EXPIRE", key, window_secs.to_string(), "NX"]
        ]);
        let res = self
            .http
            .post(url)
            .bearer_auth(token)
            .json(&cmds)
            .send()
            .await
            .ok()?;
        if !res.status().is_success() {
            return None;
        }
        let items: Vec<UpstashPipelineItem> = res.json().await.ok()?;
        items.first()?.result.as_ref()?.as_u64()
    }

    pub async fn get_string(&self, key: &str) -> Option<String> {
        let (base, token) = (self.rest_url.as_ref()?, self.rest_token.as_ref()?);
        let url = format!("{base}/pipeline");
        let cmds = serde_json::json!([["GET", key]]);
        let res = self
            .http
            .post(url)
            .bearer_auth(token)
            .json(&cmds)
            .send()
            .await
            .ok()?;
        if !res.status().is_success() {
            return None;
        }
        let items: Vec<UpstashPipelineItem> = res.json().await.ok()?;
        items.first()?.result.as_ref()?.as_str().map(str::to_string)
    }

    pub async fn set_ex(&self, key: &str, value: &str, ttl_secs: u64) -> bool {
        let (Some(base), Some(token)) = (self.rest_url.as_ref(), self.rest_token.as_ref()) else {
            return false;
        };
        let url = format!("{base}/pipeline");
        let cmds = serde_json::json!([["SET", key, value, "EX", ttl_secs.to_string()]]);
        match self
            .http
            .post(url)
            .bearer_auth(token)
            .json(&cmds)
            .send()
            .await
        {
            Ok(res) => res.status().is_success(),
            Err(_) => false,
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn enables_only_with_http_url_and_token() {
        assert!(!RedisClient::from_env_values(None, None).is_enabled());
        assert!(!RedisClient::from_env_values(Some("https://x.upstash.io"), None).is_enabled());
        assert!(!RedisClient::from_env_values(Some("redis://localhost:6379"), Some("tok")).is_enabled());
        assert!(RedisClient::from_env_values(Some("https://x.upstash.io"), Some("tok")).is_enabled());
    }
}

use chrono::{DateTime, Utc};
use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct AiTierDoc {
    #[serde(rename = "_id")]
    pub id: String,
    pub tier_name: String,
    pub provider: String,
    pub model_id: String,
    pub priority: i32,
    pub enabled: bool,
    pub max_tokens: i32,
    pub rate_limit_rpm: i32,
    pub updated_at: DateTime<Utc>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct AiRoutingRuleDoc {
    #[serde(rename = "_id")]
    pub id: String,
    pub feature_key: String,
    pub preferred_tier: String,
    pub fallback_tier: String,
    pub system_prompt_hint: String,
    pub enabled: bool,
    pub updated_at: DateTime<Utc>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct AiGuardrailPolicyDoc {
    #[serde(rename = "_id")]
    pub id: String,
    pub max_prompt_chars: usize,
    pub block_pii: bool,
    pub require_academic_context: bool,
    pub blocked_keywords: Vec<String>,
    pub updated_at: DateTime<Utc>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct AiRouteAttemptDoc {
    #[serde(rename = "_id")]
    pub id: String,
    pub user_id: String,
    pub feature_key: String,
    pub tier_used: String,
    pub provider: String,
    pub model_id: String,
    pub latency_ms: u64,
    pub success: bool,
    pub error_code: Option<String>,
    pub created_at: DateTime<Utc>,
}

#[derive(Debug, Clone, Serialize)]
pub struct AiClientBundleDto {
    pub tiers: Vec<AiTierDoc>,
    pub routing_rules: Vec<AiRoutingRuleDoc>,
    pub guardrails: AiGuardrailPolicyDoc,
}

#[derive(Debug, Deserialize)]
pub struct UpsertAiTierRequest {
    pub id: Option<String>,
    pub tier_name: String,
    pub provider: String,
    pub model_id: String,
    pub priority: i32,
    pub enabled: bool,
    pub max_tokens: Option<i32>,
    pub rate_limit_rpm: Option<i32>,
}

#[derive(Debug, Deserialize)]
pub struct UpsertAiRoutingRuleRequest {
    pub id: Option<String>,
    pub feature_key: String,
    pub preferred_tier: String,
    pub fallback_tier: String,
    pub system_prompt_hint: Option<String>,
    pub enabled: bool,
}

#[derive(Debug, Deserialize)]
pub struct UpdateAiGuardrailsRequest {
    pub max_prompt_chars: usize,
    pub block_pii: bool,
    pub require_academic_context: bool,
    pub blocked_keywords: Vec<String>,
}

#[derive(Debug, Deserialize)]
pub struct RecordAiTelemetryRequest {
    pub feature_key: String,
    pub tier_used: String,
    pub provider: String,
    pub model_id: String,
    pub latency_ms: u64,
    pub success: bool,
    pub error_code: Option<String>,
}

#[derive(Debug, Clone, Serialize)]
pub struct AiTelemetrySummaryDto {
    pub total_attempts: u64,
    pub success_count: u64,
    pub failure_count: u64,
    pub average_latency_ms: u64,
    pub recent_attempts: Vec<AiRouteAttemptDoc>,
}

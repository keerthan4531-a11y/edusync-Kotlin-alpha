use mongodb::Database;
use uuid::Uuid;

use crate::core::{error::AppError, time::now_utc};
use crate::models::ai_admin::{
    AiClientBundleDto, AiGuardrailPolicyDoc, AiRouteAttemptDoc, AiRoutingRuleDoc,
    AiTelemetrySummaryDto, AiTierDoc, RecordAiTelemetryRequest, UpdateAiGuardrailsRequest,
    UpsertAiRoutingRuleRequest, UpsertAiTierRequest,
};
use crate::repositories::{ai_config_repo::AiConfigRepo, telemetry_repo::TelemetryRepo};

pub struct AiAdminService;

impl AiAdminService {
    pub async fn client_bundle(db: &Database) -> Result<AiClientBundleDto, AppError> {
        let tiers: Vec<AiTierDoc> = AiConfigRepo::list_tiers(db)
            .await?
            .into_iter()
            .filter(|t| t.enabled)
            .collect();
        let routing_rules: Vec<AiRoutingRuleDoc> = AiConfigRepo::list_routing_rules(db)
            .await?
            .into_iter()
            .filter(|r| r.enabled)
            .collect();
        let guardrails = AiConfigRepo::get_guardrails(db).await?;
        Ok(AiClientBundleDto {
            tiers,
            routing_rules,
            guardrails,
        })
    }

    pub async fn upsert_tier(
        db: &Database,
        req: UpsertAiTierRequest,
    ) -> Result<AiTierDoc, AppError> {
        if req.tier_name.trim().is_empty() || req.model_id.trim().is_empty() {
            return Err(AppError::BadRequest(
                "tier_name and model_id are required".to_string(),
            ));
        }
        let doc = AiTierDoc {
            id: req.id.unwrap_or_else(|| Uuid::new_v4().to_string()),
            tier_name: req.tier_name.trim().to_string(),
            provider: req.provider.trim().to_string(),
            model_id: req.model_id.trim().to_string(),
            priority: req.priority,
            enabled: req.enabled,
            max_tokens: req.max_tokens.unwrap_or(2048).clamp(128, 32768),
            rate_limit_rpm: req.rate_limit_rpm.unwrap_or(30).clamp(1, 1000),
            updated_at: now_utc(),
        };
        AiConfigRepo::upsert_tier(db, &doc).await?;
        Ok(doc)
    }

    pub async fn upsert_routing_rule(
        db: &Database,
        req: UpsertAiRoutingRuleRequest,
    ) -> Result<AiRoutingRuleDoc, AppError> {
        if req.feature_key.trim().is_empty() || req.preferred_tier.trim().is_empty() {
            return Err(AppError::BadRequest(
                "feature_key and preferred_tier are required".to_string(),
            ));
        }
        let doc = AiRoutingRuleDoc {
            id: req.id.unwrap_or_else(|| req.feature_key.trim().to_lowercase()),
            feature_key: req.feature_key.trim().to_lowercase(),
            preferred_tier: req.preferred_tier.trim().to_string(),
            fallback_tier: req.fallback_tier.trim().to_string(),
            system_prompt_hint: req.system_prompt_hint.unwrap_or_default().trim().to_string(),
            enabled: req.enabled,
            updated_at: now_utc(),
        };
        AiConfigRepo::upsert_routing_rule(db, &doc).await?;
        Ok(doc)
    }

    pub async fn update_guardrails(
        db: &Database,
        req: UpdateAiGuardrailsRequest,
    ) -> Result<AiGuardrailPolicyDoc, AppError> {
        let doc = AiGuardrailPolicyDoc {
            id: "default".to_string(),
            max_prompt_chars: req.max_prompt_chars.clamp(256, 32000),
            block_pii: req.block_pii,
            require_academic_context: req.require_academic_context,
            blocked_keywords: req
                .blocked_keywords
                .into_iter()
                .map(|k| k.trim().to_lowercase())
                .filter(|k| !k.is_empty())
                .take(100)
                .collect(),
            updated_at: now_utc(),
        };
        AiConfigRepo::upsert_guardrails(db, &doc).await?;
        Ok(doc)
    }

    pub async fn record_telemetry(
        db: &Database,
        user_id: &str,
        req: RecordAiTelemetryRequest,
    ) -> Result<AiRouteAttemptDoc, AppError> {
        let doc = AiRouteAttemptDoc {
            id: Uuid::new_v4().to_string(),
            user_id: user_id.to_string(),
            feature_key: req.feature_key.trim().to_string(),
            tier_used: req.tier_used.trim().to_string(),
            provider: req.provider.trim().to_string(),
            model_id: req.model_id.trim().to_string(),
            latency_ms: req.latency_ms,
            success: req.success,
            error_code: req.error_code,
            created_at: now_utc(),
        };
        TelemetryRepo::record_attempt(db, &doc).await?;
        Ok(doc)
    }

    pub async fn telemetry_summary(db: &Database) -> Result<AiTelemetrySummaryDto, AppError> {
        let total = TelemetryRepo::count_all(db).await?;
        let success_count = TelemetryRepo::count_success(db).await?;
        let failure_count = total.saturating_sub(success_count);
        let recent_attempts = TelemetryRepo::list_recent(db, 30).await?;
        let avg_latency = if recent_attempts.is_empty() {
            0
        } else {
            let sum: u64 = recent_attempts.iter().map(|a| a.latency_ms).sum();
            sum / (recent_attempts.len() as u64)
        };
        Ok(AiTelemetrySummaryDto {
            total_attempts: total,
            success_count,
            failure_count,
            average_latency_ms: avg_latency,
            recent_attempts,
        })
    }

    pub async fn list_tiers(db: &Database) -> Result<Vec<AiTierDoc>, AppError> {
        AiConfigRepo::list_tiers(db).await
    }

    pub async fn delete_tier(db: &Database, id: &str) -> Result<bool, AppError> {
        AiConfigRepo::delete_tier(db, id).await
    }

    pub async fn list_routing_rules(db: &Database) -> Result<Vec<AiRoutingRuleDoc>, AppError> {
        AiConfigRepo::list_routing_rules(db).await
    }

    pub async fn get_guardrails(db: &Database) -> Result<AiGuardrailPolicyDoc, AppError> {
        AiConfigRepo::get_guardrails(db).await
    }
}

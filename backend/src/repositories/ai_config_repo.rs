use mongodb::{
    bson::doc,
    options::{FindOptions, ReplaceOptions},
    Collection, Database,
};

use crate::core::{error::AppError, time::now_utc};
use crate::models::ai_admin::{AiGuardrailPolicyDoc, AiRoutingRuleDoc, AiTierDoc};

pub struct AiConfigRepo;

impl AiConfigRepo {
    fn tiers(db: &Database) -> Collection<AiTierDoc> {
        db.collection::<AiTierDoc>("ai_tiers")
    }

    fn rules(db: &Database) -> Collection<AiRoutingRuleDoc> {
        db.collection::<AiRoutingRuleDoc>("ai_routing_rules")
    }

    fn guardrails(db: &Database) -> Collection<AiGuardrailPolicyDoc> {
        db.collection::<AiGuardrailPolicyDoc>("ai_guardrails")
    }

    pub async fn list_tiers(db: &Database) -> Result<Vec<AiTierDoc>, AppError> {
        let opts = FindOptions::builder().sort(doc! { "priority": 1 }).build();
        let mut cursor = Self::tiers(db).find(doc! {}).with_options(opts).await?;
        let mut items = Vec::new();
        while cursor.advance().await? {
            items.push(cursor.deserialize_current()?);
        }
        Ok(items)
    }

    pub async fn upsert_tier(db: &Database, tier: &AiTierDoc) -> Result<(), AppError> {
        let opts = ReplaceOptions::builder().upsert(true).build();
        Self::tiers(db)
            .replace_one(doc! { "_id": &tier.id }, tier)
            .with_options(opts)
            .await?;
        Ok(())
    }

    pub async fn delete_tier(db: &Database, id: &str) -> Result<bool, AppError> {
        let res = Self::tiers(db).delete_one(doc! { "_id": id }).await?;
        Ok(res.deleted_count > 0)
    }

    pub async fn list_routing_rules(db: &Database) -> Result<Vec<AiRoutingRuleDoc>, AppError> {
        let opts = FindOptions::builder().sort(doc! { "feature_key": 1 }).build();
        let mut cursor = Self::rules(db).find(doc! {}).with_options(opts).await?;
        let mut items = Vec::new();
        while cursor.advance().await? {
            items.push(cursor.deserialize_current()?);
        }
        Ok(items)
    }

    pub async fn upsert_routing_rule(
        db: &Database,
        rule: &AiRoutingRuleDoc,
    ) -> Result<(), AppError> {
        let opts = ReplaceOptions::builder().upsert(true).build();
        Self::rules(db)
            .replace_one(doc! { "_id": &rule.id }, rule)
            .with_options(opts)
            .await?;
        Ok(())
    }

    pub async fn get_guardrails(db: &Database) -> Result<AiGuardrailPolicyDoc, AppError> {
        if let Some(doc) = Self::guardrails(db).find_one(doc! { "_id": "default" }).await? {
            return Ok(doc);
        }
        let default_policy = AiGuardrailPolicyDoc {
            id: "default".to_string(),
            max_prompt_chars: 4000,
            block_pii: true,
            require_academic_context: true,
            blocked_keywords: vec!["exploit".to_string(), "sqlmap".to_string()],
            updated_at: now_utc(),
        };
        let _ = Self::upsert_guardrails(db, &default_policy).await;
        Ok(default_policy)
    }

    pub async fn upsert_guardrails(
        db: &Database,
        policy: &AiGuardrailPolicyDoc,
    ) -> Result<(), AppError> {
        let opts = ReplaceOptions::builder().upsert(true).build();
        Self::guardrails(db)
            .replace_one(doc! { "_id": &policy.id }, policy)
            .with_options(opts)
            .await?;
        Ok(())
    }
}

use mongodb::{bson::doc, options::FindOptions, Collection, Database};

use crate::core::error::AppError;
use crate::models::audit_log::{AuditLogDoc, LoginHistoryDoc};

pub struct AuditRepo;

impl AuditRepo {
    fn audit_col(db: &Database) -> Collection<AuditLogDoc> {
        db.collection::<AuditLogDoc>("audit_logs")
    }

    fn login_col(db: &Database) -> Collection<LoginHistoryDoc> {
        db.collection::<LoginHistoryDoc>("login_history")
    }

    pub async fn insert_audit(db: &Database, entry: &AuditLogDoc) -> Result<(), AppError> {
        Self::audit_col(db).insert_one(entry).await?;
        Ok(())
    }

    pub async fn list_recent_audits(
        db: &Database,
        limit: i64,
    ) -> Result<Vec<AuditLogDoc>, AppError> {
        let opts = FindOptions::builder()
            .sort(doc! { "created_at": -1 })
            .limit(limit.clamp(1, 200))
            .build();
        let mut cursor = Self::audit_col(db).find(doc! {}).with_options(opts).await?;
        let mut items = Vec::new();
        while cursor.advance().await? {
            items.push(cursor.deserialize_current()?);
        }
        Ok(items)
    }

    pub async fn insert_login(db: &Database, entry: &LoginHistoryDoc) -> Result<(), AppError> {
        Self::login_col(db).insert_one(entry).await?;
        Ok(())
    }

    pub async fn list_login_history(
        db: &Database,
        user_id: &str,
        limit: i64,
    ) -> Result<Vec<LoginHistoryDoc>, AppError> {
        let opts = FindOptions::builder()
            .sort(doc! { "created_at": -1 })
            .limit(limit.clamp(1, 100))
            .build();
        let mut cursor = Self::login_col(db)
            .find(doc! { "user_id": user_id })
            .with_options(opts)
            .await?;
        let mut items = Vec::new();
        while cursor.advance().await? {
            items.push(cursor.deserialize_current()?);
        }
        Ok(items)
    }

    pub async fn prune_older_than(
        db: &Database,
        cutoff: chrono::DateTime<chrono::Utc>,
    ) -> Result<u64, AppError> {
        let cutoff_str = cutoff.to_rfc3339();
        let cutoff_dt = bson::DateTime::from_chrono(cutoff);
        let filter = doc! {
            "$or": [
                { "created_at": { "$type": "date", "$lt": cutoff_dt } },
                { "created_at": { "$type": "string", "$lt": cutoff_str } }
            ]
        };
        let a = Self::audit_col(db).delete_many(filter.clone()).await?;
        let l = Self::login_col(db).delete_many(filter).await?;
        Ok(a.deleted_count + l.deleted_count)
    }
}

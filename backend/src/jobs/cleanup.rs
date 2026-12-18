use std::time::Duration;

use chrono::{Duration as ChronoDuration, Utc};
use mongodb::Database;

use crate::repositories::{audit_repo::AuditRepo, telemetry_repo::TelemetryRepo};

/// Periodically prunes old telemetry (>14 days) and audit/login logs (>30 days)
/// to stay well under MongoDB Atlas M0 512 MB storage limits.
pub fn spawn_cleanup_job(db: Database) {
    tokio::spawn(async move {
        let mut interval = tokio::time::interval(Duration::from_secs(12 * 3600));
        loop {
            interval.tick().await;
            let telemetry_cutoff = Utc::now() - ChronoDuration::days(14);
            let audit_cutoff = Utc::now() - ChronoDuration::days(30);

            if let Ok(pruned) = TelemetryRepo::prune_older_than(&db, telemetry_cutoff).await {
                if pruned > 0 {
                    tracing::info!(pruned, "Pruned old AI telemetry records");
                }
            }
            if let Ok(pruned) = AuditRepo::prune_older_than(&db, audit_cutoff).await {
                if pruned > 0 {
                    tracing::info!(pruned, "Pruned old audit/login records");
                }
            }
        }
    });
}

use std::time::Duration;

use chrono::{Duration as ChronoDuration, Utc};
use mongodb::{bson::doc, Database};

/// Periodically resets stale streaks for users whose `updated_at` BSON timestamp
/// is older than 48 hours.
pub fn spawn_daily_reset_job(db: Database) {
    tokio::spawn(async move {
        let mut interval = tokio::time::interval(Duration::from_secs(6 * 3600));
        loop {
            interval.tick().await;
            let cutoff = mongodb::bson::DateTime::from_chrono(Utc::now() - ChronoDuration::hours(48));

            let res = db
                .collection::<mongodb::bson::Document>("users")
                .update_many(
                    doc! {
                        "current_streak": { "$gt": 0 },
                        "updated_at": { "$type": "date", "$lt": cutoff }
                    },
                    doc! { "$set": { "current_streak": 0 } },
                )
                .await;

            match res {
                Ok(u) if u.modified_count > 0 => {
                    tracing::info!(reset_count = u.modified_count, "Daily streak rollover completed");
                }
                Err(err) => {
                    tracing::warn!(error = %err, "Daily streak rollover error");
                }
                _ => {}
            }
        }
    });
}

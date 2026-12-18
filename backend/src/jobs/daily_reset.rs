use std::time::Duration;

use chrono::{Duration as ChronoDuration, Utc};
use mongodb::{bson::doc, Database};

use crate::core::time::ist_today;

/// Periodically resets stale streaks for users who have not been active since before yesterday (IST).
pub fn spawn_daily_reset_job(db: Database) {
    tokio::spawn(async move {
        let mut interval = tokio::time::interval(Duration::from_secs(6 * 3600));
        loop {
            interval.tick().await;
            let yesterday_ist = (Utc::now() + ChronoDuration::hours(5) + ChronoDuration::minutes(30)
                - ChronoDuration::days(1))
            .format("%Y-%m-%d")
            .to_string();
            let today_ist = ist_today();

            let res = db
                .collection::<mongodb::bson::Document>("users")
                .update_many(
                    doc! {
                        "current_streak": { "$gt": 0 },
                        "last_active_date": { "$nin": [today_ist, yesterday_ist] }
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

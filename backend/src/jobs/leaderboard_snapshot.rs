use std::time::Duration;

use mongodb::Database;
use uuid::Uuid;

use crate::core::time::now_utc;
use crate::models::events::{LeaderboardSnapshotDoc, SnapshotEntryDto};
use crate::repositories::{events_repo::EventsRepo, user_repo::UserRepo};

/// Periodically archives weekly (`YYYY-Www`) and monthly (`YYYY-MM`) leaderboard
/// snapshots so historical rankings remain viewable with zero heavy runtime queries.
pub fn spawn_leaderboard_snapshot_job(db: Database) {
    tokio::spawn(async move {
        let mut interval = tokio::time::interval(Duration::from_secs(6 * 3600));
        loop {
            interval.tick().await;
            let now = now_utc();
            let top = match UserRepo::top_students_by_xp(&db, 50).await {
                Ok(list) => list,
                Err(err) => {
                    tracing::warn!(error = %err, "Failed to query top students for snapshot");
                    continue;
                }
            };
            if top.is_empty() {
                continue;
            }
            let entries: Vec<SnapshotEntryDto> = top
                .into_iter()
                .enumerate()
                .map(|(i, u)| SnapshotEntryDto {
                    rank: i + 1,
                    user_id: u.id,
                    name: u.name,
                    department_name: u.department_name,
                    xp: u.xp,
                })
                .collect();

            let weekly_key = now.format("%G-W%V").to_string();
            let monthly_key = now.format("%Y-%m").to_string();

            for (period, period_key) in [("WEEKLY", weekly_key), ("MONTHLY", monthly_key)] {
                let snap = LeaderboardSnapshotDoc {
                    id: format!("lbs-{}", Uuid::new_v4()),
                    period: period.to_string(),
                    period_key: period_key.clone(),
                    entries: entries.clone(),
                    created_at: now,
                };
                match EventsRepo::insert_snapshot_if_new(&db, &snap).await {
                    Ok(true) => {
                        tracing::info!(period, %period_key, "Archived leaderboard snapshot");
                    }
                    Ok(false) => {}
                    Err(err) => {
                        tracing::warn!(period, %period_key, error = %err, "Snapshot insert failed");
                    }
                }
            }
        }
    });
}

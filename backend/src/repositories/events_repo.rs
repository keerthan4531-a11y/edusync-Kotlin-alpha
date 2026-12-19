use mongodb::{bson::doc, options::FindOptions, Collection, Database};

use crate::core::error::AppError;
use crate::models::events::{CampusEventDoc, EventRegistrationDoc, LeaderboardSnapshotDoc};

pub struct EventsRepo;

impl EventsRepo {
    fn events(db: &Database) -> Collection<CampusEventDoc> {
        db.collection::<CampusEventDoc>("campus_events")
    }

    fn registrations(db: &Database) -> Collection<EventRegistrationDoc> {
        db.collection::<EventRegistrationDoc>("event_registrations")
    }

    fn snapshots(db: &Database) -> Collection<LeaderboardSnapshotDoc> {
        db.collection::<LeaderboardSnapshotDoc>("leaderboard_snapshots")
    }

    pub async fn insert_event(db: &Database, event: &CampusEventDoc) -> Result<(), AppError> {
        Self::events(db).insert_one(event).await?;
        Ok(())
    }

    pub async fn find_event(
        db: &Database,
        event_id: &str,
    ) -> Result<Option<CampusEventDoc>, AppError> {
        Ok(Self::events(db).find_one(doc! { "_id": event_id }).await?)
    }

    pub async fn list_events(
        db: &Database,
        kind: Option<&str>,
    ) -> Result<Vec<CampusEventDoc>, AppError> {
        let filter = match kind {
            Some(k) if !k.trim().is_empty() => doc! { "active": true, "kind": k.trim().to_uppercase() },
            _ => doc! { "active": true },
        };
        let opts = FindOptions::builder()
            .sort(doc! { "starts_at": 1 })
            .limit(100)
            .build();
        let mut cursor = Self::events(db).find(filter).with_options(opts).await?;
        let mut items = Vec::new();
        while cursor.advance().await? {
            items.push(cursor.deserialize_current()?);
        }
        Ok(items)
    }

    pub async fn insert_registration_if_new(
        db: &Database,
        reg: &EventRegistrationDoc,
    ) -> Result<bool, AppError> {
        match Self::registrations(db).insert_one(reg).await {
            Ok(_) => Ok(true),
            Err(err) if err.to_string().contains("E11000") => Ok(false),
            Err(err) => Err(AppError::Database(err)),
        }
    }

    pub async fn increment_registered_count(
        db: &Database,
        event_id: &str,
    ) -> Result<(), AppError> {
        Self::events(db)
            .update_one(
                doc! { "_id": event_id },
                doc! { "$inc": { "registered_count": 1 } },
            )
            .await?;
        Ok(())
    }

    pub async fn list_registrations_for_user(
        db: &Database,
        user_id: &str,
    ) -> Result<Vec<EventRegistrationDoc>, AppError> {
        let opts = FindOptions::builder()
            .sort(doc! { "registered_at": -1 })
            .limit(100)
            .build();
        let mut cursor = Self::registrations(db)
            .find(doc! { "user_id": user_id })
            .with_options(opts)
            .await?;
        let mut items = Vec::new();
        while cursor.advance().await? {
            items.push(cursor.deserialize_current()?);
        }
        Ok(items)
    }

    pub async fn insert_snapshot_if_new(
        db: &Database,
        snapshot: &LeaderboardSnapshotDoc,
    ) -> Result<bool, AppError> {
        match Self::snapshots(db).insert_one(snapshot).await {
            Ok(_) => Ok(true),
            Err(err) if err.to_string().contains("E11000") => Ok(false),
            Err(err) => Err(AppError::Database(err)),
        }
    }

    pub async fn list_snapshots(
        db: &Database,
        period: Option<&str>,
    ) -> Result<Vec<LeaderboardSnapshotDoc>, AppError> {
        let filter = match period {
            Some(p) if !p.trim().is_empty() => doc! { "period": p.trim().to_uppercase() },
            _ => doc! {},
        };
        let opts = FindOptions::builder()
            .sort(doc! { "created_at": -1 })
            .limit(24)
            .build();
        let mut cursor = Self::snapshots(db).find(filter).with_options(opts).await?;
        let mut items = Vec::new();
        while cursor.advance().await? {
            items.push(cursor.deserialize_current()?);
        }
        Ok(items)
    }
}

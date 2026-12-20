use mongodb::Database;
use uuid::Uuid;

use crate::core::{error::AppError, rbac::UserRole, sanitizer::clamp_text, time::now_utc};
use crate::models::events::{
    CampusEventDoc, CreateEventRequest, EventRegistrationDoc, LeaderboardSnapshotDoc,
    RegisterEventRequest,
};
use crate::repositories::{events_repo::EventsRepo, user_repo::UserRepo};
use crate::services::gamification_service::GamificationService;
use crate::services::notif_service::NotifService;
use crate::ws::hub::WsHub;

pub struct EventsService;

impl EventsService {
    pub async fn list_events(
        db: &Database,
        kind: Option<&str>,
    ) -> Result<Vec<CampusEventDoc>, AppError> {
        EventsRepo::list_events(db, kind).await
    }

    pub async fn create_event(
        db: &Database,
        ws_hub: &WsHub,
        organizer_id: &str,
        req: CreateEventRequest,
    ) -> Result<CampusEventDoc, AppError> {
        let title = clamp_text(&req.title, 120);
        let location = clamp_text(&req.location, 120);
        if title.len() < 3 || location.is_empty() {
            return Err(AppError::BadRequest(
                "Event title (>=3 chars) and location are required".to_string(),
            ));
        }
        let kind = match req.kind.trim().to_uppercase().as_str() {
            "HACKATHON" => "HACKATHON",
            "WORKSHOP" => "WORKSHOP",
            _ => "EVENT",
        }
        .to_string();
        let organizer = UserRepo::find_by_id(db, organizer_id)
            .await?
            .ok_or_else(|| AppError::NotFound("Organizer not found".to_string()))?;

        let event = CampusEventDoc {
            id: format!("evt-{}", Uuid::new_v4()),
            title,
            description: clamp_text(&req.description, 2000),
            kind,
            location,
            organizer_id: organizer.id,
            organizer_name: organizer.name,
            starts_at: req.starts_at,
            ends_at: req.ends_at,
            max_participants: req.max_participants.filter(|m| *m > 0),
            registered_count: 0,
            reward_xp: req.reward_xp.unwrap_or(50).clamp(0, 500),
            reward_coins: req.reward_coins.unwrap_or(25).clamp(0, 300),
            active: true,
            created_at: now_utc(),
        };
        EventsRepo::insert_event(db, &event).await?;
        NotifService::notify_role(
            db,
            ws_hub,
            UserRole::Student,
            Some(&event.organizer_id),
            format!("New {}: {}", event.kind, event.title),
            format!("{} hosted at {} by {}.", event.kind, event.location, event.organizer_name),
            "EVENT",
            "EVENT_NEW",
            serde_json::json!({ "event_id": event.id, "kind": event.kind }),
        )
        .await;
        Ok(event)
    }

    pub async fn register(
        db: &Database,
        user_id: &str,
        event_id: &str,
        req: RegisterEventRequest,
    ) -> Result<EventRegistrationDoc, AppError> {
        let event = EventsRepo::find_event(db, event_id)
            .await?
            .ok_or_else(|| AppError::NotFound("Event not found".to_string()))?;
        if !event.active {
            return Err(AppError::BadRequest("Event registration is closed".to_string()));
        }
        if let Some(cap) = event.max_participants {
            if event.registered_count >= cap {
                return Err(AppError::BadRequest("Event has reached maximum capacity".to_string()));
            }
        }
        let user = UserRepo::find_by_id(db, user_id)
            .await?
            .ok_or_else(|| AppError::NotFound("User not found".to_string()))?;

        let reg = EventRegistrationDoc {
            id: format!("ereg-{}", Uuid::new_v4()),
            event_id: event.id.clone(),
            user_id: user.id,
            user_name: user.name,
            team_name: req
                .team_name
                .map(|t| clamp_text(&t, 80))
                .filter(|t| !t.is_empty()),
            status: "REGISTERED".to_string(),
            registered_at: now_utc(),
        };

        let inserted = EventsRepo::insert_registration_if_new(db, &reg).await?;
        if !inserted {
            return Err(AppError::Conflict("Already registered for this event".to_string()));
        }
        EventsRepo::increment_registered_count(db, &event.id).await?;

        if event.reward_xp > 0 || event.reward_coins > 0 {
            let _ = GamificationService::award(
                db,
                user_id,
                event.reward_xp,
                event.reward_coins,
                &format!("Registered for {}", event.title),
                Some(event.id),
            )
            .await;
        }
        Ok(reg)
    }

    pub async fn my_registrations(
        db: &Database,
        user_id: &str,
    ) -> Result<Vec<EventRegistrationDoc>, AppError> {
        EventsRepo::list_registrations_for_user(db, user_id).await
    }

    pub async fn list_snapshots(
        db: &Database,
        period: Option<&str>,
    ) -> Result<Vec<LeaderboardSnapshotDoc>, AppError> {
        EventsRepo::list_snapshots(db, period).await
    }
}

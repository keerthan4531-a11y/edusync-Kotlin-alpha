use mongodb::{bson::doc, Database};

use crate::config::constants::{
    STAGE_1_UNLOCK_XP, STAGE_2_UNLOCK_XP, STAGE_3_UNLOCK_XP, STAGE_4_UNLOCK_XP,
};
use crate::core::error::AppError;
use crate::models::analytics::{CampusAnalyticsOverviewDto, StageFunnelDto};
use crate::repositories::{analytics_repo::AnalyticsRepo, user_repo::UserRepo};

pub struct AnalyticsService;

impl AnalyticsService {
    pub async fn overview(db: &Database) -> Result<CampusAnalyticsOverviewDto, AppError> {
        let total_users = UserRepo::count_all(db).await?;
        let active_users = UserRepo::count_by_filter(db, doc! { "is_active": true }).await?;
        let total_classrooms = AnalyticsRepo::count_collection(db, "classrooms").await?;
        let total_submissions = AnalyticsRepo::count_collection(db, "submissions").await?;
        let total_certificates = AnalyticsRepo::count_collection(db, "certificates").await?;
        let total_ai_calls = AnalyticsRepo::count_collection(db, "ai_route_attempts").await?;

        let stage1_unlocked = AnalyticsRepo::count_users_min_xp(db, STAGE_1_UNLOCK_XP).await?;
        let stage2_unlocked = AnalyticsRepo::count_users_min_xp(db, STAGE_2_UNLOCK_XP).await?;
        let stage3_unlocked = AnalyticsRepo::count_users_min_xp(db, STAGE_3_UNLOCK_XP).await?;
        let stage4_unlocked = AnalyticsRepo::count_users_min_xp(db, STAGE_4_UNLOCK_XP).await?;

        Ok(CampusAnalyticsOverviewDto {
            total_users,
            active_users,
            total_classrooms,
            total_submissions,
            total_certificates,
            total_ai_calls,
            funnel: StageFunnelDto {
                stage1_unlocked,
                stage2_unlocked,
                stage3_unlocked,
                stage4_unlocked,
            },
        })
    }
}

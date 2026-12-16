use mongodb::Database;

use crate::config::constants::level_for_xp;
use crate::core::error::AppError;
use crate::models::student::LeaderboardEntryDto;
use crate::repositories::user_repo::UserRepo;

pub struct LeaderboardService;

impl LeaderboardService {
    pub async fn top_students(
        db: &Database,
        limit: i64,
    ) -> Result<Vec<LeaderboardEntryDto>, AppError> {
        let users = UserRepo::top_students_by_xp(db, limit).await?;
        Ok(users
            .into_iter()
            .enumerate()
            .map(|(idx, u)| LeaderboardEntryDto {
                user_id: u.id,
                rank: idx + 1,
                name: u.name,
                department: u.department_name,
                level: level_for_xp(u.xp),
                xp: u.xp,
            })
            .collect())
    }
}

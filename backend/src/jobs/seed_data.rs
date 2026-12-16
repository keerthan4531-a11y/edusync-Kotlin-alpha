use mongodb::Database;

use crate::core::{password::hash_password, rbac::UserRole, time::now_utc};
use crate::models::user::UserDoc;
use crate::repositories::user_repo::UserRepo;

/// Seeds default demo accounts on an empty database so mobile & web clients can test Day-1.
pub async fn ensure_seed_users(db: &Database) {
    let count = match UserRepo::count_all(db).await {
        Ok(c) => c,
        Err(e) => {
            tracing::warn!(error = %e, "Skipping user seed check");
            return;
        }
    };
    if count > 0 {
        return;
    }

    let default_hash = match hash_password("EduSync@2026") {
        Ok(h) => h,
        Err(e) => {
            tracing::error!(error = %e, "Failed to hash seed password");
            return;
        }
    };

    let now = now_utc();
    let seeds = vec![
        UserDoc {
            id: "stu-1".to_string(),
            name: "Aarav Kumar".to_string(),
            email: "student@edusync.edu".to_string(),
            password_hash: default_hash.clone(),
            role: UserRole::Student,
            xp: 1450,
            coins: 320,
            current_streak: 7,
            longest_streak: 14,
            department_name: "Computer Science".to_string(),
            is_active: true,
            created_at: now,
            updated_at: now,
        },
        UserDoc {
            id: "fac-1".to_string(),
            name: "Dr. Priya Nair".to_string(),
            email: "faculty@edusync.edu".to_string(),
            password_hash: default_hash.clone(),
            role: UserRole::Faculty,
            xp: 0,
            coins: 0,
            current_streak: 0,
            longest_streak: 0,
            department_name: "Computer Science".to_string(),
            is_active: true,
            created_at: now,
            updated_at: now,
        },
        UserDoc {
            id: "hod-1".to_string(),
            name: "Prof. Karthik Raj".to_string(),
            email: "hod@edusync.edu".to_string(),
            password_hash: default_hash.clone(),
            role: UserRole::Hod,
            xp: 0,
            coins: 0,
            current_streak: 0,
            longest_streak: 0,
            department_name: "Computer Science".to_string(),
            is_active: true,
            created_at: now,
            updated_at: now,
        },
        UserDoc {
            id: "adm-1".to_string(),
            name: "INIXA Admin".to_string(),
            email: "admin@edusync.edu".to_string(),
            password_hash: default_hash,
            role: UserRole::AiAdmin,
            xp: 0,
            coins: 0,
            current_streak: 0,
            longest_streak: 0,
            department_name: "AI Platform".to_string(),
            is_active: true,
            created_at: now,
            updated_at: now,
        },
    ];

    for user in seeds {
        if let Err(e) = UserRepo::insert(db, &user).await {
            tracing::warn!(email = %user.email, error = %e, "Seed insert skipped");
        }
    }
    tracing::info!("Seeded initial demo accounts (password: EduSync@2026)");
}

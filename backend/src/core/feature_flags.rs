use crate::core::{error::AppError, rbac::UserRole};
use crate::models::admin::AppControlConfigDoc;
use crate::services::admin_service::AdminService;
use crate::state::AppState;

/// Pure evaluation helper for dynamic platform & stage feature gates.
pub fn is_stage_enabled_in_config(cfg: &AppControlConfigDoc, stage: i32) -> bool {
    match stage {
        1 => true,
        2 => cfg.stage2_enabled,
        3 => cfg.stage3_enabled,
        4 => cfg.stage4_enabled,
        _ => false,
    }
}

pub fn is_blocked_by_maintenance(cfg: &AppControlConfigDoc, role: Option<UserRole>) -> bool {
    cfg.maintenance_mode && role != Some(UserRole::AiAdmin)
}

pub async fn get_cached_app_config(state: &AppState) -> Result<AppControlConfigDoc, AppError> {
    if let Some(cached) = state.app_config_cache.get("global").await {
        return Ok(cached);
    }
    let cfg = AdminService::get_app_config(&state.db).await?;
    state.app_config_cache.set("global", cfg.clone()).await;
    Ok(cfg)
}

pub async fn require_stage_enabled(state: &AppState, stage: i32, role: UserRole) -> Result<(), AppError> {
    if role == UserRole::AiAdmin {
        return Ok(());
    }
    let cfg = get_cached_app_config(state).await?;
    if !is_stage_enabled_in_config(&cfg, stage) {
        return Err(AppError::Forbidden(format!(
            "Stage {stage} is currently disabled by administrator"
        )));
    }
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::core::time::now_utc;

    fn sample_cfg(maintenance: bool, s2: bool, s3: bool, s4: bool) -> AppControlConfigDoc {
        AppControlConfigDoc {
            id: "global".to_string(),
            maintenance_mode: maintenance,
            maintenance_message: "Scheduled maintenance".to_string(),
            allow_student_registration: true,
            global_announcement: String::new(),
            stage2_enabled: s2,
            stage3_enabled: s3,
            stage4_enabled: s4,
            updated_at: now_utc(),
        }
    }

    #[test]
    fn stage_gating_respects_config() {
        let cfg = sample_cfg(false, true, false, true);
        assert!(is_stage_enabled_in_config(&cfg, 1));
        assert!(is_stage_enabled_in_config(&cfg, 2));
        assert!(!is_stage_enabled_in_config(&cfg, 3));
        assert!(is_stage_enabled_in_config(&cfg, 4));
        assert!(!is_stage_enabled_in_config(&cfg, 99));
    }

    #[test]
    fn maintenance_blocks_non_admins_only() {
        let cfg = sample_cfg(true, true, true, true);
        assert!(is_blocked_by_maintenance(&cfg, None));
        assert!(is_blocked_by_maintenance(&cfg, Some(UserRole::Student)));
        assert!(is_blocked_by_maintenance(&cfg, Some(UserRole::Faculty)));
        assert!(!is_blocked_by_maintenance(&cfg, Some(UserRole::AiAdmin)));
    }
}

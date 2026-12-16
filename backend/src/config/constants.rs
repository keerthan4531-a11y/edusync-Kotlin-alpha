/// XP required per level (matches SessionRepository.levelForXp in Android :core:data)
pub const XP_PER_LEVEL: i64 = 500;

/// Stage unlock XP thresholds (matches LearningStage enum in Android :core:model)
pub const STAGE_1_UNLOCK_XP: i64 = 0;
pub const STAGE_2_UNLOCK_XP: i64 = 1000;
pub const STAGE_3_UNLOCK_XP: i64 = 3000;
pub const STAGE_4_UNLOCK_XP: i64 = 6000;

/// Computes level from total XP, matching `(xp.coerceAtLeast(0) / 500) + 1`
pub fn level_for_xp(xp: i64) -> i64 {
    (xp.max(0) / XP_PER_LEVEL) + 1
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn level_calculation_matches_android() {
        assert_eq!(level_for_xp(-10), 1);
        assert_eq!(level_for_xp(0), 1);
        assert_eq!(level_for_xp(499), 1);
        assert_eq!(level_for_xp(500), 2);
        assert_eq!(level_for_xp(1450), 3);
    }
}

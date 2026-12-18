use serde::Serialize;

#[derive(Debug, Clone, Serialize)]
pub struct StageFunnelDto {
    pub stage1_unlocked: u64,
    pub stage2_unlocked: u64,
    pub stage3_unlocked: u64,
    pub stage4_unlocked: u64,
}

#[derive(Debug, Clone, Serialize)]
pub struct CampusAnalyticsOverviewDto {
    pub total_users: u64,
    pub active_users: u64,
    pub total_classrooms: u64,
    pub total_submissions: u64,
    pub total_certificates: u64,
    pub total_ai_calls: u64,
    pub funnel: StageFunnelDto,
}

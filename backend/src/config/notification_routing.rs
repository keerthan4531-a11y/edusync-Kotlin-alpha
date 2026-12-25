/// Centralized Dual-Channel Notification Routing Matrix (`NOTIFICATION_ROUTING_CONFIG`).
///
/// Single source of truth controlling which events send targeted individual email vs
/// strictly in-app notifications. Never scatter `if send_email` checks inside route handlers.

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum NotificationCategory {
    Academic,
    Notices,
    Activity,
    System,
}

impl NotificationCategory {
    pub fn as_str(&self) -> &'static str {
        match self {
            Self::Academic => "ACADEMIC",
            Self::Notices => "NOTICES",
            Self::Activity => "ACTIVITY",
            Self::System => "SYSTEM",
        }
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum NotificationPriority {
    High,
    Routine,
}

impl NotificationPriority {
    pub fn as_str(&self) -> &'static str {
        match self {
            Self::High => "HIGH",
            Self::Routine => "ROUTINE",
        }
    }
}

#[derive(Debug, Clone, Copy)]
pub struct NotificationRoute {
    pub event_type: &'static str,
    pub category: NotificationCategory,
    pub priority: NotificationPriority,
    pub email_required: bool,
    pub default_target_type: &'static str,
    pub group_prefix: Option<&'static str>,
}

/// Complete single-source-of-truth routing matrix.
pub const NOTIFICATION_ROUTING_CONFIG: &[NotificationRoute] = &[
    // A) IN-APP + TARGETED INDIVIDUAL EMAIL (email_required = true, priority = HIGH)
    NotificationRoute {
        event_type: "ASSIGNMENT_POSTED",
        category: NotificationCategory::Academic,
        priority: NotificationPriority::High,
        email_required: true,
        default_target_type: "ASSIGNMENT",
        group_prefix: None,
    },
    NotificationRoute {
        event_type: "ASSIGNMENT_DUE_REMINDER",
        category: NotificationCategory::Academic,
        priority: NotificationPriority::High,
        email_required: true,
        default_target_type: "ASSIGNMENT",
        group_prefix: None,
    },
    NotificationRoute {
        event_type: "SUBMISSION_RESUBMIT_REQUIRED",
        category: NotificationCategory::Academic,
        priority: NotificationPriority::High,
        email_required: true,
        default_target_type: "ASSIGNMENT",
        group_prefix: None,
    },
    NotificationRoute {
        event_type: "EXAM_SCHEDULE_UPDATE",
        category: NotificationCategory::Academic,
        priority: NotificationPriority::High,
        email_required: true,
        default_target_type: "NOTICE",
        group_prefix: None,
    },
    NotificationRoute {
        event_type: "OFFICIAL_NOTICE",
        category: NotificationCategory::Notices,
        priority: NotificationPriority::High,
        email_required: true,
        default_target_type: "NOTICE",
        group_prefix: None,
    },
    NotificationRoute {
        event_type: "PLACEMENT_ALERT",
        category: NotificationCategory::Notices,
        priority: NotificationPriority::High,
        email_required: true,
        default_target_type: "NOTICE",
        group_prefix: None,
    },
    NotificationRoute {
        event_type: "DIRECT_FACULTY_MESSAGE",
        category: NotificationCategory::Academic,
        priority: NotificationPriority::High,
        email_required: true,
        default_target_type: "MESSAGE",
        group_prefix: None,
    },
    NotificationRoute {
        event_type: "SECURITY_ACCOUNT_ALERT",
        category: NotificationCategory::System,
        priority: NotificationPriority::High,
        email_required: true,
        default_target_type: "SECURITY",
        group_prefix: None,
    },
    // B) IN-APP ONLY — NO EMAIL (email_required = false, priority = ROUTINE)
    NotificationRoute {
        event_type: "ASSIGNMENT_GRADED",
        category: NotificationCategory::Academic,
        priority: NotificationPriority::Routine,
        email_required: false,
        default_target_type: "GRADE",
        group_prefix: None,
    },
    NotificationRoute {
        event_type: "STUDENT_JOINED_CLASS",
        category: NotificationCategory::Academic,
        priority: NotificationPriority::Routine,
        email_required: false,
        default_target_type: "NOTICE",
        group_prefix: None,
    },
    NotificationRoute {
        event_type: "INVITE_ACCEPTED",
        category: NotificationCategory::Academic,
        priority: NotificationPriority::Routine,
        email_required: false,
        default_target_type: "NOTICE",
        group_prefix: None,
    },
    NotificationRoute {
        event_type: "INVITE_DECLINED",
        category: NotificationCategory::Academic,
        priority: NotificationPriority::Routine,
        email_required: false,
        default_target_type: "NOTICE",
        group_prefix: None,
    },
    NotificationRoute {
        event_type: "XP_POINTS_EARNED",
        category: NotificationCategory::Activity,
        priority: NotificationPriority::Routine,
        email_required: false,
        default_target_type: "LEADERBOARD",
        group_prefix: Some("xp_activity"),
    },
    NotificationRoute {
        event_type: "DAILY_QUEST_COMPLETE",
        category: NotificationCategory::Activity,
        priority: NotificationPriority::Routine,
        email_required: false,
        default_target_type: "LEADERBOARD",
        group_prefix: Some("daily_quests"),
    },
    NotificationRoute {
        event_type: "BADGE_UNLOCKED",
        category: NotificationCategory::Activity,
        priority: NotificationPriority::Routine,
        email_required: false,
        default_target_type: "LEADERBOARD",
        group_prefix: Some("badges"),
    },
    NotificationRoute {
        event_type: "LEVEL_UP",
        category: NotificationCategory::Activity,
        priority: NotificationPriority::Routine,
        email_required: false,
        default_target_type: "LEADERBOARD",
        group_prefix: Some("level_up"),
    },
    NotificationRoute {
        event_type: "STREAK_UPDATE",
        category: NotificationCategory::Activity,
        priority: NotificationPriority::Routine,
        email_required: false,
        default_target_type: "LEADERBOARD",
        group_prefix: Some("streak"),
    },
    NotificationRoute {
        event_type: "LEADERBOARD_RANK_CHANGE",
        category: NotificationCategory::Activity,
        priority: NotificationPriority::Routine,
        email_required: false,
        default_target_type: "LEADERBOARD",
        group_prefix: Some("rank_change"),
    },
    NotificationRoute {
        event_type: "COMMENT_OR_REACTION",
        category: NotificationCategory::Activity,
        priority: NotificationPriority::Routine,
        email_required: false,
        default_target_type: "NOTICE",
        group_prefix: Some("social_activity"),
    },
    // Backwards-compatible legacy aliases (never trigger unexpected emails)
    NotificationRoute {
        event_type: "CLASSROOM",
        category: NotificationCategory::Academic,
        priority: NotificationPriority::Routine,
        email_required: false,
        default_target_type: "NOTICE",
        group_prefix: None,
    },
    NotificationRoute {
        event_type: "MAIL",
        category: NotificationCategory::Academic,
        priority: NotificationPriority::Routine,
        email_required: false,
        default_target_type: "MESSAGE",
        group_prefix: None,
    },
    NotificationRoute {
        event_type: "ATTENDANCE",
        category: NotificationCategory::Academic,
        priority: NotificationPriority::Routine,
        email_required: false,
        default_target_type: "NOTICE",
        group_prefix: None,
    },
    NotificationRoute {
        event_type: "MARKS",
        category: NotificationCategory::Academic,
        priority: NotificationPriority::Routine,
        email_required: false,
        default_target_type: "GRADE",
        group_prefix: None,
    },
    NotificationRoute {
        event_type: "EVENT",
        category: NotificationCategory::Notices,
        priority: NotificationPriority::Routine,
        email_required: false,
        default_target_type: "NOTICE",
        group_prefix: None,
    },
    NotificationRoute {
        event_type: "APPROVAL",
        category: NotificationCategory::Notices,
        priority: NotificationPriority::Routine,
        email_required: false,
        default_target_type: "NOTICE",
        group_prefix: None,
    },
    NotificationRoute {
        event_type: "LEAVE",
        category: NotificationCategory::Notices,
        priority: NotificationPriority::Routine,
        email_required: false,
        default_target_type: "NOTICE",
        group_prefix: None,
    },
    NotificationRoute {
        event_type: "FORUM",
        category: NotificationCategory::Activity,
        priority: NotificationPriority::Routine,
        email_required: false,
        default_target_type: "NOTICE",
        group_prefix: Some("forum"),
    },
    NotificationRoute {
        event_type: "BADGE",
        category: NotificationCategory::Activity,
        priority: NotificationPriority::Routine,
        email_required: false,
        default_target_type: "LEADERBOARD",
        group_prefix: Some("badges"),
    },
    NotificationRoute {
        event_type: "CHALLENGE",
        category: NotificationCategory::Activity,
        priority: NotificationPriority::Routine,
        email_required: false,
        default_target_type: "LEADERBOARD",
        group_prefix: Some("daily_quests"),
    },
    NotificationRoute {
        event_type: "STAGE",
        category: NotificationCategory::Activity,
        priority: NotificationPriority::Routine,
        email_required: false,
        default_target_type: "LEADERBOARD",
        group_prefix: Some("level_up"),
    },
    NotificationRoute {
        event_type: "PROFILE",
        category: NotificationCategory::System,
        priority: NotificationPriority::Routine,
        email_required: false,
        default_target_type: "SECURITY",
        group_prefix: None,
    },
];

/// Fallback routine route when an unknown legacy type string is supplied.
const DEFAULT_ROUTINE_ROUTE: NotificationRoute = NotificationRoute {
    event_type: "SYSTEM",
    category: NotificationCategory::System,
    priority: NotificationPriority::Routine,
    email_required: false,
    default_target_type: "NOTICE",
    group_prefix: None,
};

pub fn route_for(event_type: &str) -> NotificationRoute {
    let key = event_type.trim().to_uppercase();
    NOTIFICATION_ROUTING_CONFIG
        .iter()
        .copied()
        .find(|r| r.event_type == key)
        .unwrap_or(DEFAULT_ROUTINE_ROUTE)
}

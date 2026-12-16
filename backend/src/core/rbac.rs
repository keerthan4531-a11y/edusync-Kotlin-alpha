use serde::{Deserialize, Serialize};

/// Matches `UserRole` in `core/model/Models.kt`
#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum UserRole {
    Student,
    Faculty,
    Hod,
    AiAdmin,
}

impl UserRole {
    pub fn as_str(&self) -> &'static str {
        match self {
            UserRole::Student => "STUDENT",
            UserRole::Faculty => "FACULTY",
            UserRole::Hod => "HOD",
            UserRole::AiAdmin => "AI_ADMIN",
        }
    }

    pub fn is_staff(&self) -> bool {
        matches!(self, UserRole::Faculty | UserRole::Hod | UserRole::AiAdmin)
    }
}

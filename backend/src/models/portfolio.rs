use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct OtherCertificateDoc {
    #[serde(rename = "_id")]
    pub id: String,
    pub user_id: String,
    pub title: String,
    pub issuer: String,
    #[serde(default)]
    pub issue_date: String,
    #[serde(default)]
    pub credential_url: String,
    pub created_at: String,
}

#[derive(Debug, Deserialize)]
pub struct SaveOtherCertificateRequest {
    pub title: String,
    pub issuer: String,
    pub issue_date: Option<String>,
    pub credential_url: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct ExperienceDoc {
    #[serde(rename = "_id")]
    pub id: String,
    pub user_id: String,
    pub role_title: String,
    pub organization: String,
    #[serde(default)]
    pub duration: String,
    #[serde(default)]
    pub description: String,
    pub created_at: String,
}

#[derive(Debug, Deserialize)]
pub struct SaveExperienceRequest {
    pub role_title: String,
    pub organization: String,
    pub duration: Option<String>,
    pub description: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct StudentProjectDoc {
    #[serde(rename = "_id")]
    pub id: String,
    pub user_id: String,
    pub title: String,
    #[serde(default)]
    pub tech_stack: String,
    #[serde(default)]
    pub summary: String,
    #[serde(default)]
    pub project_url: String,
    pub created_at: String,
}

#[derive(Debug, Deserialize)]
pub struct SaveStudentProjectRequest {
    pub title: String,
    pub tech_stack: Option<String>,
    pub summary: Option<String>,
    pub project_url: Option<String>,
}

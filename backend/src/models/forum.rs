use chrono::{DateTime, Utc};
use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct ForumPostDoc {
    #[serde(rename = "_id")]
    pub id: String,
    pub author_id: String,
    pub author_name: String,
    pub author_role: String,
    pub title: String,
    pub body: String,
    pub tag: String,
    pub upvoted_by: Vec<String>,
    pub reply_count: usize,
    pub created_at: DateTime<Utc>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct ForumReplyDoc {
    #[serde(rename = "_id")]
    pub id: String,
    pub post_id: String,
    pub author_id: String,
    pub author_name: String,
    pub body: String,
    pub created_at: DateTime<Utc>,
}

#[derive(Debug, Deserialize)]
pub struct CreateForumPostRequest {
    pub title: String,
    pub body: String,
    pub tag: Option<String>,
}

#[derive(Debug, Deserialize)]
pub struct CreateForumReplyRequest {
    pub body: String,
}

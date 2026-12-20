use mongodb::Database;
use uuid::Uuid;

use crate::core::{
    error::AppError,
    pagination::{PageQuery, Paginated},
    time::now_utc,
};
use crate::models::forum::{
    CreateForumPostRequest, CreateForumReplyRequest, ForumPostDoc, ForumReplyDoc,
};
use crate::repositories::{forum_repo::ForumRepo, user_repo::UserRepo};
use crate::services::notif_service::NotifService;
use crate::ws::hub::{WsEvent, WsHub};

pub struct ForumService;

impl ForumService {
    pub async fn create_post(
        db: &Database,
        ws_hub: &WsHub,
        author_id: &str,
        req: CreateForumPostRequest,
    ) -> Result<ForumPostDoc, AppError> {
        if req.title.trim().len() < 3 || req.body.trim().is_empty() {
            return Err(AppError::BadRequest(
                "Post title and body are required".to_string(),
            ));
        }
        let user = UserRepo::find_by_id(db, author_id)
            .await?
            .ok_or_else(|| AppError::NotFound("User not found".to_string()))?;

        let post = ForumPostDoc {
            id: format!("fp-{}", Uuid::new_v4()),
            author_id: user.id,
            author_name: user.name,
            author_role: user.role.as_str().to_string(),
            title: req.title.trim().to_string(),
            body: req.body.trim().to_string(),
            tag: req
                .tag
                .map(|t| t.trim().to_string())
                .filter(|t| !t.is_empty())
                .unwrap_or_else(|| "General".to_string()),
            upvoted_by: Vec::new(),
            reply_count: 0,
            created_at: now_utc(),
        };

        ForumRepo::insert_post(db, &post).await?;
        ws_hub.broadcast_global(WsEvent {
            event_type: "FORUM_POST_NEW".to_string(),
            payload: serde_json::json!({ "post_id": post.id, "title": post.title }),
        });
        Ok(post)
    }

    pub async fn list_posts(
        db: &Database,
        page: PageQuery,
    ) -> Result<Paginated<ForumPostDoc>, AppError> {
        let (p, limit, skip) = page.normalized();
        let (items, total) = ForumRepo::list_posts(db, skip, limit as i64).await?;
        Ok(Paginated {
            items,
            page: p,
            limit,
            total,
        })
    }

    pub async fn add_reply(
        db: &Database,
        ws_hub: &WsHub,
        author_id: &str,
        post_id: &str,
        req: CreateForumReplyRequest,
    ) -> Result<ForumReplyDoc, AppError> {
        if req.body.trim().is_empty() {
            return Err(AppError::BadRequest("Reply cannot be empty".to_string()));
        }
        let post = ForumRepo::find_post(db, post_id)
            .await?
            .ok_or_else(|| AppError::NotFound("Forum post not found".to_string()))?;
        let user = UserRepo::find_by_id(db, author_id)
            .await?
            .ok_or_else(|| AppError::NotFound("User not found".to_string()))?;

        let reply = ForumReplyDoc {
            id: format!("fr-{}", Uuid::new_v4()),
            post_id: post_id.to_string(),
            author_id: user.id.clone(),
            author_name: user.name.clone(),
            body: req.body.trim().to_string(),
            created_at: now_utc(),
        };
        ForumRepo::insert_reply(db, &reply).await?;

        if post.author_id != user.id {
            NotifService::notify_user(
                db,
                ws_hub,
                &post.author_id,
                format!("New reply on '{}'", post.title),
                format!("{}: {}", user.name, reply.body.chars().take(120).collect::<String>()),
                "FORUM",
                "FORUM_REPLY",
                serde_json::json!({ "post_id": post.id, "reply_id": reply.id }),
            )
            .await;
        }
        Ok(reply)
    }

    pub async fn list_replies(
        db: &Database,
        post_id: &str,
    ) -> Result<Vec<ForumReplyDoc>, AppError> {
        ForumRepo::list_replies(db, post_id).await
    }

    pub async fn toggle_upvote(
        db: &Database,
        post_id: &str,
        user_id: &str,
        upvote: bool,
    ) -> Result<ForumPostDoc, AppError> {
        ForumRepo::toggle_upvote(db, post_id, user_id, upvote)
            .await?
            .ok_or_else(|| AppError::NotFound("Forum post not found".to_string()))
    }
}

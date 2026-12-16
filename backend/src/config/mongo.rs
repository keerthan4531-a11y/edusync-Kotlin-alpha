use mongodb::{bson::doc, options::{ClientOptions, IndexOptions}, Client, Database, IndexModel};
use std::time::Duration;

use crate::models::{
    credits::XpTransactionDoc,
    student::{DailyCompletionDoc, UserBadgeDoc},
    user::UserDoc,
};

pub async fn connect_mongo(uri: &str, db_name: &str) -> Result<Database, mongodb::error::Error> {
    let mut options = ClientOptions::parse(uri).await?;
    options.app_name = Some("edusync-backend".to_string());
    options.connect_timeout = Some(Duration::from_secs(10));
    options.max_pool_size = Some(25);
    options.min_pool_size = Some(2);

    let client = Client::with_options(options)?;
    let db = client.database(db_name);

    // Verify connectivity at boot
    db.run_command(doc! { "ping": 1 }).await?;
    ensure_indexes(&db).await?;

    Ok(db)
}

async fn ensure_indexes(db: &Database) -> Result<(), mongodb::error::Error> {
    let users = db.collection::<UserDoc>("users");
    let email_idx = IndexModel::builder()
        .keys(doc! { "email": 1 })
        .options(IndexOptions::builder().unique(true).build())
        .build();
    let role_idx = IndexModel::builder().keys(doc! { "role": 1 }).build();
    let xp_idx = IndexModel::builder().keys(doc! { "xp": -1 }).build();

    users
        .create_indexes([email_idx, role_idx, xp_idx])
        .await?;

    let daily = db.collection::<DailyCompletionDoc>("daily_completions");
    let daily_unique = IndexModel::builder()
        .keys(doc! { "user_id": 1, "date_key": 1, "challenge_key": 1 })
        .options(IndexOptions::builder().unique(true).build())
        .build();
    daily.create_index(daily_unique).await?;

    let badges = db.collection::<UserBadgeDoc>("user_badges");
    let badge_unique = IndexModel::builder()
        .keys(doc! { "user_id": 1, "badge_id": 1 })
        .options(IndexOptions::builder().unique(true).build())
        .build();
    badges.create_index(badge_unique).await?;

    let tx = db.collection::<XpTransactionDoc>("xp_transactions");
    let tx_idx = IndexModel::builder()
        .keys(doc! { "user_id": 1, "created_at": -1 })
        .build();
    tx.create_index(tx_idx).await?;

    Ok(())
}

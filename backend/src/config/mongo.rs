use mongodb::{bson::doc, options::{ClientOptions, IndexOptions}, Client, Database, IndexModel};
use std::time::Duration;

use crate::models::user::UserDoc;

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

    Ok(())
}

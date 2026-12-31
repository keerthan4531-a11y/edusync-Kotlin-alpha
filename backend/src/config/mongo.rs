use mongodb::{bson::doc, options::{ClientOptions, IndexOptions}, Client, Database, IndexModel};
use std::time::Duration;

use crate::models::{
    classroom::{AssignmentDoc, ClassroomDoc, SubmissionDoc},
    credits::XpTransactionDoc,
    mail_notif::{MailDoc, NotificationDoc},
    student::{DailyCompletionDoc, UserBadgeDoc},
    user::UserDoc,
};

pub async fn connect_mongo(uri: &str, db_name: &str) -> Result<Database, mongodb::error::Error> {
    let mut options = ClientOptions::parse(uri).await?;
    options.app_name = Some("edusync-backend".to_string());
    options.connect_timeout = Some(Duration::from_secs(10));
    // Sized for 1000+ concurrent async requests within MongoDB Atlas M0 500-conn limit
    options.max_pool_size = Some(100);
    options.min_pool_size = Some(5);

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
    let reg_no_idx = IndexModel::builder()
        .keys(doc! { "register_number": 1 })
        .options(IndexOptions::builder().unique(true).sparse(true).build())
        .build();

    users
        .create_indexes([email_idx, role_idx, xp_idx, reg_no_idx])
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

    let classrooms = db.collection::<ClassroomDoc>("classrooms");
    let cls_code = IndexModel::builder()
        .keys(doc! { "code": 1 })
        .options(IndexOptions::builder().unique(true).build())
        .build();
    let cls_faculty = IndexModel::builder().keys(doc! { "faculty_id": 1 }).build();
    let cls_students = IndexModel::builder().keys(doc! { "student_ids": 1 }).build();
    classrooms
        .create_indexes([cls_code, cls_faculty, cls_students])
        .await?;

    let assignments = db.collection::<AssignmentDoc>("assignments");
    assignments
        .create_index(IndexModel::builder().keys(doc! { "classroom_id": 1 }).build())
        .await?;

    let submissions = db.collection::<SubmissionDoc>("submissions");
    let sub_unique = IndexModel::builder()
        .keys(doc! { "assignment_id": 1, "student_id": 1 })
        .options(IndexOptions::builder().unique(true).build())
        .build();
    submissions.create_index(sub_unique).await?;

    let mails = db.collection::<MailDoc>("mails");
    mails
        .create_index(IndexModel::builder().keys(doc! { "recipient_id": 1, "created_at": -1 }).build())
        .await?;

    let notifs = db.collection::<NotificationDoc>("notifications");
    notifs
        .create_indexes([
            IndexModel::builder()
                .keys(doc! { "recipient_id": 1, "created_at": -1 })
                .build(),
            IndexModel::builder()
                .keys(doc! { "recipient_id": 1, "is_read": 1 })
                .build(),
            IndexModel::builder()
                .keys(doc! { "recipient_id": 1, "type": 1, "target_id": 1, "created_at": -1 })
                .build(),
            IndexModel::builder()
                .keys(doc! { "user_id": 1, "is_read": 1, "created_at": -1 })
                .build(),
        ])
        .await?;

    let attendance = db.collection::<mongodb::bson::Document>("attendance_sessions");
    attendance
        .create_index(IndexModel::builder().keys(doc! { "classroom_id": 1, "created_at": -1 }).build())
        .await?;

    let approvals = db.collection::<mongodb::bson::Document>("hod_approvals");
    approvals
        .create_index(IndexModel::builder().keys(doc! { "status": 1, "created_at": -1 }).build())
        .await?;

    let courses = db.collection::<mongodb::bson::Document>("hod_courses");
    courses
        .create_index(
            IndexModel::builder()
                .keys(doc! { "code": 1 })
                .options(IndexOptions::builder().unique(true).build())
                .build(),
        )
        .await?;

    let solves = db.collection::<mongodb::bson::Document>("stage2_solves");
    solves
        .create_index(
            IndexModel::builder()
                .keys(doc! { "user_id": 1, "challenge_id": 1 })
                .options(IndexOptions::builder().unique(true).build())
                .build(),
        )
        .await?;

    let quest_progress = db.collection::<mongodb::bson::Document>("code_quest_progress");
    quest_progress
        .create_index(
            IndexModel::builder()
                .keys(doc! { "user_id": 1 })
                .options(IndexOptions::builder().unique(true).build())
                .build(),
        )
        .await?;

    let battle_matches = db.collection::<mongodb::bson::Document>("code_battle_matches");
    battle_matches
        .create_index(IndexModel::builder().keys(doc! { "user_id": 1, "started_at": -1 }).build())
        .await?;

    let bug_progress = db.collection::<mongodb::bson::Document>("bug_hunter_progress");
    bug_progress
        .create_index(
            IndexModel::builder()
                .keys(doc! { "user_id": 1 })
                .options(IndexOptions::builder().unique(true).build())
                .build(),
        )
        .await?;

    let boss_progress = db.collection::<mongodb::bson::Document>("boss_battle_progress");
    boss_progress
        .create_index(
            IndexModel::builder()
                .keys(doc! { "user_id": 1 })
                .options(IndexOptions::builder().unique(true).build())
                .build(),
        )
        .await?;

    let course_progress = db.collection::<mongodb::bson::Document>("course_progress");
    course_progress
        .create_index(
            IndexModel::builder()
                .keys(doc! { "user_id": 1 })
                .options(IndexOptions::builder().unique(true).build())
                .build(),
        )
        .await?;

    let coach_progress = db.collection::<mongodb::bson::Document>("code_coach_progress");
    coach_progress
        .create_index(
            IndexModel::builder()
                .keys(doc! { "user_id": 1 })
                .options(IndexOptions::builder().unique(true).build())
                .build(),
        )
        .await?;

    let dev_paths_progress = db.collection::<mongodb::bson::Document>("dev_paths_progress");
    dev_paths_progress
        .create_index(
            IndexModel::builder()
                .keys(doc! { "user_id": 1 })
                .options(IndexOptions::builder().unique(true).build())
                .build(),
        )
        .await?;

    let chest_claims = db.collection::<mongodb::bson::Document>("daily_chest_claims");
    chest_claims
        .create_index(
            IndexModel::builder()
                .keys(doc! { "user_id": 1 })
                .options(IndexOptions::builder().unique(true).build())
                .build(),
        )
        .await?;

    let user_inv = db.collection::<mongodb::bson::Document>("user_inventory");
    user_inv
        .create_index(
            IndexModel::builder()
                .keys(doc! { "user_id": 1, "item_id": 1 })
                .options(IndexOptions::builder().unique(true).build())
                .build(),
        )
        .await?;

    let puzzle_progress = db.collection::<mongodb::bson::Document>("code_puzzle_progress");
    puzzle_progress
        .create_index(
            IndexModel::builder()
                .keys(doc! { "user_id": 1 })
                .options(IndexOptions::builder().unique(true).build())
                .build(),
        )
        .await?;

    let predictor_progress = db.collection::<mongodb::bson::Document>("output_predictor_progress");
    predictor_progress
        .create_index(
            IndexModel::builder()
                .keys(doc! { "user_id": 1 })
                .options(IndexOptions::builder().unique(true).build())
                .build(),
        )
        .await?;

    let apps = db.collection::<mongodb::bson::Document>("stage4_applications");
    apps.create_index(
        IndexModel::builder()
            .keys(doc! { "user_id": 1, "job_id": 1 })
            .options(IndexOptions::builder().unique(true).build())
            .build(),
    )
    .await?;

    let proj_msgs = db.collection::<mongodb::bson::Document>("stage3_messages");
    proj_msgs
        .create_index(IndexModel::builder().keys(doc! { "project_id": 1, "created_at": 1 }).build())
        .await?;

    let cls_msgs = db.collection::<mongodb::bson::Document>("classroom_messages");
    cls_msgs
        .create_index(IndexModel::builder().keys(doc! { "classroom_id": 1, "created_at": 1 }).build())
        .await?;

    let file_blobs = db.collection::<mongodb::bson::Document>("file_blobs");
    file_blobs
        .create_index(IndexModel::builder().keys(doc! { "owner_id": 1, "created_at": -1 }).build())
        .await?;

    let stage1_solves = db.collection::<mongodb::bson::Document>("stage1_solves");
    stage1_solves
        .create_index(
            IndexModel::builder()
                .keys(doc! { "user_id": 1, "challenge_id": 1 })
                .options(IndexOptions::builder().unique(true).build())
                .build(),
        )
        .await?;

    let stage3_projects = db.collection::<mongodb::bson::Document>("stage3_projects");
    stage3_projects
        .create_index(IndexModel::builder().keys(doc! { "member_ids": 1, "updated_at": -1 }).build())
        .await?;

    let ai_attempts = db.collection::<mongodb::bson::Document>("ai_route_attempts");
    ai_attempts
        .create_index(IndexModel::builder().keys(doc! { "created_at": -1 }).build())
        .await?;

    let audit_logs = db.collection::<mongodb::bson::Document>("audit_logs");
    audit_logs
        .create_index(IndexModel::builder().keys(doc! { "created_at": -1 }).build())
        .await?;

    let login_history = db.collection::<mongodb::bson::Document>("login_history");
    login_history
        .create_index(IndexModel::builder().keys(doc! { "user_id": 1, "created_at": -1 }).build())
        .await?;

    let certificates = db.collection::<mongodb::bson::Document>("certificates");
    certificates
        .create_index(
            IndexModel::builder()
                .keys(doc! { "user_id": 1, "stage": 1 })
                .options(IndexOptions::builder().unique(true).build())
                .build(),
        )
        .await?;

    let revoked_tokens = db.collection::<mongodb::bson::Document>("revoked_tokens");
    let revoked_jti = IndexModel::builder()
        .keys(doc! { "jti": 1 })
        .options(IndexOptions::builder().unique(true).build())
        .build();
    let revoked_ttl = IndexModel::builder()
        .keys(doc! { "expires_at": 1 })
        .options(
            IndexOptions::builder()
                .expire_after(Duration::from_secs(0))
                .build(),
        )
        .build();
    revoked_tokens
        .create_indexes([revoked_jti, revoked_ttl])
        .await?;

    let reset_tokens = db.collection::<mongodb::bson::Document>("password_reset_tokens");
    let reset_hash_idx = IndexModel::builder()
        .keys(doc! { "token_hash": 1 })
        .options(IndexOptions::builder().unique(true).build())
        .build();
    let reset_ttl_idx = IndexModel::builder()
        .keys(doc! { "expires_at": 1 })
        .options(
            IndexOptions::builder()
                .expire_after(Duration::from_secs(0))
                .build(),
        )
        .build();
    reset_tokens
        .create_indexes([reset_hash_idx, reset_ttl_idx])
        .await?;

    let events = db.collection::<mongodb::bson::Document>("campus_events");
    events
        .create_index(IndexModel::builder().keys(doc! { "starts_at": 1 }).build())
        .await?;

    let event_regs = db.collection::<mongodb::bson::Document>("event_registrations");
    event_regs
        .create_index(
            IndexModel::builder()
                .keys(doc! { "event_id": 1, "user_id": 1 })
                .options(IndexOptions::builder().unique(true).build())
                .build(),
        )
        .await?;

    let poll_votes = db.collection::<mongodb::bson::Document>("feedback_votes");
    poll_votes
        .create_index(
            IndexModel::builder()
                .keys(doc! { "poll_id": 1, "user_id": 1 })
                .options(IndexOptions::builder().unique(true).build())
                .build(),
        )
        .await?;

    let lb_snaps = db.collection::<mongodb::bson::Document>("leaderboard_snapshots");
    lb_snaps
        .create_index(
            IndexModel::builder()
                .keys(doc! { "period": 1, "period_key": 1 })
                .options(IndexOptions::builder().unique(true).build())
                .build(),
        )
        .await?;

    let other_certs = db.collection::<mongodb::bson::Document>("other_certificates");
    other_certs
        .create_index(IndexModel::builder().keys(doc! { "user_id": 1, "created_at": -1 }).build())
        .await?;

    let experiences = db.collection::<mongodb::bson::Document>("student_experiences");
    experiences
        .create_index(IndexModel::builder().keys(doc! { "user_id": 1, "created_at": -1 }).build())
        .await?;

    let projects = db.collection::<mongodb::bson::Document>("student_projects");
    projects
        .create_index(IndexModel::builder().keys(doc! { "user_id": 1, "created_at": -1 }).build())
        .await?;

    Ok(())
}

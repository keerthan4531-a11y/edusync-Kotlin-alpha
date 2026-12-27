use mongodb::Database;

use crate::core::{password::hash_password, rbac::UserRole, time::now_utc};
use crate::models::user::UserDoc;
use crate::repositories::user_repo::UserRepo;

struct SeedAccount {
    id: &'static str,
    name: &'static str,
    email: &'static str,
    password: &'static str,
    role: UserRole,
    xp: i64,
    coins: i64,
    streak: i64,
    longest_streak: i64,
    dept: &'static str,
}

/// Idempotently seeds 5 Students, 5 Faculty, 5 HODs, and 1 Admin for testing.
pub async fn ensure_seed_users(db: &Database) {
    let accounts = [
        // 5 Students
        SeedAccount { id: "test-stu-1", name: "Arjun Menon", email: "student1@edusync.edu", password: "Student@101", role: UserRole::Student, xp: 1450, coins: 320, streak: 7, longest_streak: 14, dept: "Computer Science" },
        SeedAccount { id: "test-stu-2", name: "Divya Sharma", email: "student2@edusync.edu", password: "Student@102", role: UserRole::Student, xp: 2840, coins: 510, streak: 12, longest_streak: 18, dept: "Computer Science" },
        SeedAccount { id: "test-stu-3", name: "Rohan Verma", email: "student3@edusync.edu", password: "Student@103", role: UserRole::Student, xp: 2390, coins: 410, streak: 5, longest_streak: 10, dept: "Information Technology" },
        SeedAccount { id: "test-stu-4", name: "Sneha Iyer", email: "student4@edusync.edu", password: "Student@104", role: UserRole::Student, xp: 1920, coins: 290, streak: 4, longest_streak: 9, dept: "AI & Data Science" },
        SeedAccount { id: "test-stu-5", name: "Vikram Patel", email: "student5@edusync.edu", password: "Student@105", role: UserRole::Student, xp: 1310, coins: 200, streak: 3, longest_streak: 7, dept: "Electronics" },
        // 5 Faculty
        SeedAccount { id: "test-fac-1", name: "Dr. Priya Nair", email: "faculty1@edusync.edu", password: "Faculty@201", role: UserRole::Faculty, xp: 0, coins: 0, streak: 0, longest_streak: 0, dept: "Computer Science" },
        SeedAccount { id: "test-fac-2", name: "Prof. Arvind Kumar", email: "faculty2@edusync.edu", password: "Faculty@202", role: UserRole::Faculty, xp: 0, coins: 0, streak: 0, longest_streak: 0, dept: "Computer Science" },
        SeedAccount { id: "test-fac-3", name: "Dr. Meera Krishnan", email: "faculty3@edusync.edu", password: "Faculty@203", role: UserRole::Faculty, xp: 0, coins: 0, streak: 0, longest_streak: 0, dept: "AI & Data Science" },
        SeedAccount { id: "test-fac-4", name: "Prof. Ananya Rao", email: "faculty4@edusync.edu", password: "Faculty@204", role: UserRole::Faculty, xp: 0, coins: 0, streak: 0, longest_streak: 0, dept: "Communication" },
        SeedAccount { id: "test-fac-5", name: "Dr. Arun Prakash", email: "faculty5@edusync.edu", password: "Faculty@205", role: UserRole::Faculty, xp: 0, coins: 0, streak: 0, longest_streak: 0, dept: "Information Technology" },
        // 5 HODs
        SeedAccount { id: "test-hod-1", name: "Prof. Karthik Raj", email: "hod1@edusync.edu", password: "Hod@301", role: UserRole::Hod, xp: 0, coins: 0, streak: 0, longest_streak: 0, dept: "Computer Science" },
        SeedAccount { id: "test-hod-2", name: "Dr. Sunita Rao", email: "hod2@edusync.edu", password: "Hod@302", role: UserRole::Hod, xp: 0, coins: 0, streak: 0, longest_streak: 0, dept: "Information Technology" },
        SeedAccount { id: "test-hod-3", name: "Dr. Rajan Pillai", email: "hod3@edusync.edu", password: "Hod@303", role: UserRole::Hod, xp: 0, coins: 0, streak: 0, longest_streak: 0, dept: "AI & Data Science" },
        SeedAccount { id: "test-hod-4", name: "Dr. Kavitha Menon", email: "hod4@edusync.edu", password: "Hod@304", role: UserRole::Hod, xp: 0, coins: 0, streak: 0, longest_streak: 0, dept: "Electronics" },
        SeedAccount { id: "test-hod-5", name: "Prof. Suresh Babu", email: "hod5@edusync.edu", password: "Hod@305", role: UserRole::Hod, xp: 0, coins: 0, streak: 0, longest_streak: 0, dept: "Communication" },
        // Super Admin
        SeedAccount { id: "adm-1", name: "EduSync Super Admin", email: "admin@edusync.edu", password: "EduSync@2026", role: UserRole::AiAdmin, xp: 0, coins: 0, streak: 0, longest_streak: 0, dept: "Platform Admin" },
    ];

    let now = now_utc();
    let mut created_count = 0_usize;

    for acc in accounts {
        match UserRepo::find_by_email(db, acc.email).await {
            Ok(Some(_)) => continue,
            Ok(None) => {}
            Err(e) => {
                tracing::warn!(email = %acc.email, error = %e, "Seed lookup failed");
                continue;
            }
        }

        let password_hash = match hash_password(acc.password) {
            Ok(h) => h,
            Err(e) => {
                tracing::error!(email = %acc.email, error = %e, "Seed hash failed");
                continue;
            }
        };

        let user = UserDoc {
            id: acc.id.to_string(),
            name: acc.name.to_string(),
            email: acc.email.to_string(),
            password_hash,
            role: acc.role,
            xp: acc.xp,
            coins: acc.coins,
            current_streak: acc.streak,
            longest_streak: acc.longest_streak,
            department_name: acc.dept.to_string(),
            register_number: None,
            year: None,
            phone: None,
            bio: None,
            skills: Vec::new(),
            github_url: None,
            linkedin_url: None,
            profile_share_slug: None,
            is_active: true,
            e2ee_public_key: None,
            token_version: 0,
            created_at: now,
            updated_at: now,
        };

        if let Err(e) = UserRepo::insert(db, &user).await {
            tracing::warn!(email = %acc.email, error = %e, "Seed insert skipped");
        } else {
            created_count += 1;
        }
    }

    if created_count > 0 {
        tracing::info!(count = created_count, "Seeded test accounts");
    }

    ensure_seed_stage_content(db).await;
}

async fn ensure_seed_stage_content(db: &Database) {
    use crate::models::stage1::Stage1ChallengeDoc;
    use crate::models::stage2::{CodingChallengeDoc, TestCaseDoc};
    use crate::models::stage3::ProblemStatementDoc;
    use crate::models::stage4::{AlumniDoc, JobOpeningDoc};
    use crate::repositories::{
        stage1_repo::Stage1Repo, stage2_repo::Stage2Repo, stage3_repo::Stage3Repo,
        stage4_repo::Stage4Repo,
    };

    if Stage1Repo::count_challenges(db).await.unwrap_or(1) == 0 {
        let _ = Stage1Repo::insert_challenge(
            db,
            &Stage1ChallengeDoc {
                id: "s1-read-1".to_string(),
                kind: "reading".to_string(),
                difficulty: "easy".to_string(),
                title: "The Power of Daily Habits".to_string(),
                prompt: "Small daily habits compound over time. Reading for 15 minutes every morning improves vocabulary and focus.".to_string(),
                options: vec!["5 mins".to_string(), "15 mins".to_string(), "60 mins".to_string(), "2 hours".to_string()],
                correct_index: Some(1),
                xp_reward: 50,
                coin_reward: 25,
            },
        )
        .await;
    }

    if Stage2Repo::count_challenges(db).await.unwrap_or(1) == 0 {
        let _ = Stage2Repo::insert_challenge(
            db,
            &CodingChallengeDoc {
                id: "two-sum".to_string(),
                title: "Two Sum".to_string(),
                description: "Print [0,1] for nums=[2,7,11,15], target=9.".to_string(),
                difficulty: "Easy".to_string(),
                languages: vec!["python".to_string(), "javascript".to_string()],
                starter_code: serde_json::json!({
                    "python": "def twoSum(nums, target):\n    # Return indices [i, j] that sum to target\n    return []\n\nnums = list(map(int, input().split()))\ntarget = int(input())\nprint(twoSum(nums, target))",
                    "javascript": "const fs = require('fs');\nconst lines = fs.readFileSync(0, 'utf8').trim().split('\\n');\n// Print indices like [0,1]\nconsole.log('[]');"
                }),
                test_cases: vec![
                    TestCaseDoc {
                        stdin: "2 7 11 15\n9\n".to_string(),
                        expected_stdout: "[0,1]".to_string(),
                    },
                    TestCaseDoc {
                        stdin: "3 2 4\n6\n".to_string(),
                        expected_stdout: "[1,2]".to_string(),
                    },
                ],
                xp_reward: 100,
                coin_reward: 50,
            },
        )
        .await;
    }

    if Stage3Repo::count_problems(db).await.unwrap_or(1) == 0 {
        let _ = Stage3Repo::insert_problem(
            db,
            &ProblemStatementDoc {
                id: "ps-1".to_string(),
                title: "Smart Campus Energy Optimizer".to_string(),
                description: "Build an IoT + ML dashboard to optimize classroom electricity usage.".to_string(),
                category: "SIH • CleanTech".to_string(),
            },
        )
        .await;
    }

    if Stage4Repo::count_jobs(db).await.unwrap_or(1) == 0 {
        let _ = Stage4Repo::insert_job(
            db,
            &JobOpeningDoc {
                id: "j1".to_string(),
                title: "Android Developer Intern".to_string(),
                company: "Zoho Corp".to_string(),
                location: "Chennai".to_string(),
                ctc: "6.5 LPA".to_string(),
                skills: vec!["Kotlin".to_string(), "XML".to_string(), "REST API".to_string()],
                active: true,
            },
        )
        .await;
    }

    if Stage4Repo::count_alumni(db).await.unwrap_or(1) == 0 {
        let _ = Stage4Repo::insert_alumni(
            db,
            &AlumniDoc {
                id: "al1".to_string(),
                name: "Karthikeyan S".to_string(),
                company: "Google".to_string(),
                role_title: "SWE II".to_string(),
                batch: "2022".to_string(),
            },
        )
        .await;
    }
}

use mongodb::{
    bson::{doc, Bson},
    Database,
};

use crate::core::error::AppError;
use crate::models::student::{UpdateProfileRequest, UserDirectoryDto};
use crate::models::user::UserSessionDto;
use crate::repositories::user_repo::UserRepo;

pub struct UserService;

impl UserService {
    pub async fn update_profile(
        db: &Database,
        user_id: &str,
        req: UpdateProfileRequest,
    ) -> Result<UserSessionDto, AppError> {
        let mut set_doc = doc! {};
        let mut unset_doc = doc! {};
        let mut has_change = false;

        if let Some(raw_name) = req.name {
            let name = raw_name.trim();
            if name.len() < 2 || name.len() > 80 {
                return Err(AppError::BadRequest(
                    "Name must be between 2 and 80 characters".to_string(),
                ));
            }
            set_doc.insert("name", name);
            has_change = true;
        }

        if let Some(raw_email) = req.email {
            let email = raw_email.trim().to_lowercase();
            let valid_email = email.len() >= 5
                && email.len() <= 120
                && !email.contains(' ')
                && email.split('@').count() == 2
                && email.split('@').nth(1).map(|d| d.contains('.')).unwrap_or(false);
            if !valid_email {
                return Err(AppError::BadRequest(
                    "Enter a valid email address".to_string(),
                ));
            }
            if let Some(existing) = UserRepo::find_by_email(db, &email).await? {
                if existing.id != user_id {
                    return Err(AppError::Conflict(
                        "Email is already registered to another account".to_string(),
                    ));
                }
            }
            set_doc.insert("email", email.as_str());
            has_change = true;
        }

        if let Some(raw_dept) = req.department_name {
            let dept = raw_dept.trim();
            if dept.len() < 2 || dept.len() > 80 {
                return Err(AppError::BadRequest(
                    "Department must be between 2 and 80 characters".to_string(),
                ));
            }
            set_doc.insert("department_name", dept);
            has_change = true;
        }

        if let Some(raw_reg) = req.register_number {
            let reg = raw_reg.trim().to_uppercase();
            if reg.is_empty() {
                unset_doc.insert("register_number", "");
                has_change = true;
            } else {
                let valid_chars = reg
                    .chars()
                    .all(|c| c.is_ascii_alphanumeric() || c == '-' || c == '_' || c == '/');
                if reg.len() < 3 || reg.len() > 32 || !valid_chars {
                    return Err(AppError::BadRequest(
                        "Register number must be 3-32 alphanumeric characters".to_string(),
                    ));
                }
                if let Some(existing) = UserRepo::find_by_register_number(db, &reg).await? {
                    if existing.id != user_id {
                        return Err(AppError::Conflict(
                            "Register number is already assigned to another account".to_string(),
                        ));
                    }
                }
                set_doc.insert("register_number", reg.as_str());
                let slug = reg
                    .chars()
                    .map(|c| {
                        if c.is_ascii_alphanumeric() {
                            c.to_ascii_lowercase()
                        } else {
                            '-'
                        }
                    })
                    .collect::<String>();
                set_doc.insert("profile_share_slug", slug);
                has_change = true;
            }
        }

        if let Some(raw_year) = req.year {
            let year = raw_year.trim();
            if year.is_empty() {
                unset_doc.insert("year", "");
            } else {
                if year.len() > 32 {
                    return Err(AppError::BadRequest("Year label is too long".to_string()));
                }
                set_doc.insert("year", year);
            }
            has_change = true;
        }

        if let Some(raw_phone) = req.phone {
            let phone = raw_phone.trim();
            if phone.is_empty() {
                unset_doc.insert("phone", "");
            } else {
                let digits = phone.chars().filter(|c| c.is_ascii_digit()).count();
                if !(7..=15).contains(&digits) {
                    return Err(AppError::BadRequest(
                        "Enter a valid phone number (7-15 digits)".to_string(),
                    ));
                }
                set_doc.insert("phone", phone);
            }
            has_change = true;
        }

        if let Some(raw_bio) = req.bio {
            let bio = raw_bio.trim();
            if bio.len() > 300 {
                return Err(AppError::BadRequest(
                    "Bio must be 300 characters or fewer".to_string(),
                ));
            }
            set_doc.insert("bio", bio);
            has_change = true;
        }

        if let Some(raw_skills) = req.skills {
            let mut seen = std::collections::HashSet::new();
            let mut clean_skills: Vec<Bson> = Vec::new();
            for item in raw_skills {
                let trimmed = item.trim();
                if trimmed.is_empty() || trimmed.len() > 40 {
                    continue;
                }
                let key = trimmed.to_lowercase();
                if seen.insert(key) {
                    clean_skills.push(Bson::String(trimmed.to_string()));
                    if clean_skills.len() >= 25 {
                        break;
                    }
                }
            }
            set_doc.insert("skills", Bson::Array(clean_skills));
            has_change = true;
        }

        if let Some(raw_gh) = req.github_url {
            let gh = raw_gh.trim();
            if gh.is_empty() {
                unset_doc.insert("github_url", "");
            } else if !gh.to_lowercase().starts_with("https://") || gh.contains(' ') {
                return Err(AppError::BadRequest(
                    "GitHub URL must start with https://".to_string(),
                ));
            } else {
                set_doc.insert("github_url", gh);
            }
            has_change = true;
        }

        if let Some(raw_li) = req.linkedin_url {
            let li = raw_li.trim();
            if li.is_empty() {
                unset_doc.insert("linkedin_url", "");
            } else if !li.to_lowercase().starts_with("https://") || li.contains(' ') {
                return Err(AppError::BadRequest(
                    "LinkedIn URL must start with https://".to_string(),
                ));
            } else {
                set_doc.insert("linkedin_url", li);
            }
            has_change = true;
        }

        if !has_change {
            return Err(AppError::BadRequest(
                "Provide at least one valid profile field to update".to_string(),
            ));
        }

        let updated = UserRepo::update_profile(db, user_id, set_doc, unset_doc)
            .await?
            .ok_or_else(|| AppError::NotFound("User not found".to_string()))?;

        Ok(UserSessionDto::from(updated))
    }

    pub async fn search_directory(
        db: &Database,
        query: &str,
        limit: i64,
    ) -> Result<Vec<UserDirectoryDto>, AppError> {
        let users = UserRepo::search_directory(db, query, limit).await?;
        Ok(users
            .into_iter()
            .map(|u| UserDirectoryDto {
                id: u.id,
                name: u.name,
                email: u.email,
                role: u.role,
                department_name: u.department_name,
            })
            .collect())
    }

    pub async fn set_e2ee_public_key(
        db: &Database,
        user_id: &str,
        public_key: &str,
    ) -> Result<String, AppError> {
        let clean = public_key.trim();
        if clean.len() < 32 {
            return Err(AppError::BadRequest("Invalid E2EE public key".to_string()));
        }
        UserRepo::set_e2ee_public_key(db, user_id, clean).await?;
        Ok(clean.to_string())
    }

    pub async fn get_e2ee_public_key(
        db: &Database,
        email: &str,
    ) -> Result<(String, Option<String>), AppError> {
        let user = UserRepo::find_by_email(db, email)
            .await?
            .ok_or_else(|| AppError::NotFound("User not found".to_string()))?;
        Ok((user.email, user.e2ee_public_key))
    }
}

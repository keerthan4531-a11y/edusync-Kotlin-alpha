use std::env;

#[derive(Clone, Debug)]
pub struct AppConfig {
    pub port: u16,
    pub mongodb_uri: String,
    pub mongodb_db: String,
    pub redis_url: Option<String>,
    pub redis_token: Option<String>,
    pub jwt_secret: String,
    pub cert_signing_secret: String,
    pub access_token_minutes: i64,
    pub refresh_token_days: i64,
    pub cors_origins: Vec<String>,
    pub piston_url: String,
    pub enable_seed_data: bool,
    pub rate_limit_auth_per_min: usize,
    pub rate_limit_api_per_min: usize,
    pub storage_bucket: Option<String>,
    pub storage_endpoint: Option<String>,
    pub storage_region: String,
    pub storage_access_key: Option<String>,
    pub storage_secret_key: Option<String>,
    pub storage_public_base_url: Option<String>,
    pub resend_api_key: Option<String>,
    pub resend_from_email: String,
    pub smtp_host: String,
    pub smtp_port: u16,
    pub smtp_user: Option<String>,
    pub smtp_password: Option<String>,
    pub from_email: String,
    pub from_name: String,
    pub smtp_starttls: bool,
    pub smtp_ssl_tls: bool,
    pub app_deep_link_base: String,
}

impl AppConfig {
    pub fn from_env() -> Result<Self, String> {
        let _ = dotenvy::dotenv();

        let opt_env = |key: &str| {
            env::var(key)
                .ok()
                .map(|v| v.trim().to_string())
                .filter(|v| !v.is_empty())
        };

        let port = env::var("PORT")
            .ok()
            .and_then(|v| v.parse::<u16>().ok())
            .unwrap_or(8080);

        let mongodb_uri = env::var("MONGODB_URI")
            .map_err(|_| "MONGODB_URI environment variable is required".to_string())?;

        let mongodb_db = env::var("MONGODB_DB").unwrap_or_else(|_| "edusync_v4".to_string());

        let redis_url = opt_env("UPSTASH_REDIS_REST_URL").or_else(|| opt_env("REDIS_URL"));
        let redis_token = opt_env("UPSTASH_REDIS_REST_TOKEN").or_else(|| opt_env("REDIS_TOKEN"));

        let jwt_secret = env::var("JWT_SECRET")
            .map_err(|_| "JWT_SECRET environment variable is required".to_string())?;
        if jwt_secret.len() < 16 {
            return Err("JWT_SECRET must be at least 16 characters".to_string());
        }
        if jwt_secret.len() < 32 {
            tracing::warn!("JWT_SECRET is shorter than 32 characters; rotate to a 32+ char random secret");
        }

        let cert_signing_secret = match env::var("CERT_SIGNING_SECRET") {
            Ok(val) if val.trim().len() >= 16 => val.trim().to_string(),
            _ => {
                tracing::warn!(
                    "CERT_SIGNING_SECRET not set (or <16 chars); falling back to JWT_SECRET. Set a dedicated secret in production."
                );
                jwt_secret.clone()
            }
        };

        let access_token_minutes = env::var("ACCESS_TOKEN_MINUTES")
            .ok()
            .and_then(|v| v.parse::<i64>().ok())
            .filter(|v| *v > 0 && *v <= 10_080)
            .unwrap_or(60);

        let refresh_token_days = env::var("REFRESH_TOKEN_DAYS")
            .ok()
            .and_then(|v| v.parse::<i64>().ok())
            .filter(|v| *v > 0 && *v <= 90)
            .unwrap_or(30);

        let cors_raw = env::var("CORS_ORIGINS").unwrap_or_else(|_| "*".to_string());
        let cors_origins: Vec<String> = cors_raw
            .split(',')
            .map(|s| s.trim().to_string())
            .filter(|s| !s.is_empty())
            .collect();
        if cors_origins.iter().any(|o| o == "*") {
            tracing::warn!("CORS_ORIGINS allows '*'; restrict to explicit web origins when deploying publicly");
        }

        let piston_url = env::var("PISTON_URL")
            .unwrap_or_else(|_| "https://emkc.org/api/v2/piston/execute".to_string());

        let enable_seed_data = env::var("ENABLE_SEED_DATA")
            .map(|v| {
                let low = v.trim().to_lowercase();
                low == "true" || low == "1" || low == "yes"
            })
            .unwrap_or(false);

        let rate_limit_auth_per_min = env::var("RATE_LIMIT_AUTH_PER_MIN")
            .ok()
            .and_then(|v| v.parse::<usize>().ok())
            .filter(|v| *v >= 5)
            .unwrap_or(45);

        let rate_limit_api_per_min = env::var("RATE_LIMIT_API_PER_MIN")
            .ok()
            .and_then(|v| v.parse::<usize>().ok())
            .filter(|v| *v >= 60)
            .unwrap_or(2500);

        let storage_region = opt_env("STORAGE_REGION").unwrap_or_else(|| "auto".to_string());
        let resend_from_email =
            opt_env("RESEND_FROM_EMAIL").unwrap_or_else(|| "no-reply@edusync.edu".to_string());
        let smtp_host = opt_env("SMTP_HOST").unwrap_or_else(|| "smtp.gmail.com".to_string());
        let smtp_port = env::var("SMTP_PORT")
            .ok()
            .and_then(|v| v.parse::<u16>().ok())
            .filter(|p| *p > 0)
            .unwrap_or(587);
        let from_email = opt_env("FROM_EMAIL").unwrap_or_else(|| resend_from_email.clone());
        let from_name = opt_env("FROM_NAME").unwrap_or_else(|| "EduSync".to_string());
        let bool_env = |key: &str, default_val: bool| {
            env::var(key)
                .ok()
                .map(|v| {
                    let low = v.trim().to_lowercase();
                    low == "true" || low == "1" || low == "yes"
                })
                .unwrap_or(default_val)
        };
        let smtp_starttls = bool_env("MAIL_STARTTLS", true);
        let smtp_ssl_tls = bool_env("MAIL_SSL_TLS", false);
        let app_deep_link_base =
            opt_env("APP_DEEP_LINK_BASE").unwrap_or_else(|| "https://edusync.edu".to_string());

        Ok(Self {
            port,
            mongodb_uri,
            mongodb_db,
            redis_url,
            redis_token,
            jwt_secret,
            cert_signing_secret,
            access_token_minutes,
            refresh_token_days,
            cors_origins,
            piston_url,
            enable_seed_data,
            rate_limit_auth_per_min,
            rate_limit_api_per_min,
            storage_bucket: opt_env("STORAGE_BUCKET"),
            storage_endpoint: opt_env("STORAGE_ENDPOINT"),
            storage_region,
            storage_access_key: opt_env("STORAGE_ACCESS_KEY"),
            storage_secret_key: opt_env("STORAGE_SECRET_KEY"),
            storage_public_base_url: opt_env("STORAGE_PUBLIC_BASE_URL"),
            resend_api_key: opt_env("RESEND_API_KEY"),
            resend_from_email,
            smtp_host,
            smtp_port,
            smtp_user: opt_env("SMTP_USER"),
            smtp_password: opt_env("SMTP_PASSWORD"),
            from_email,
            from_name,
            smtp_starttls,
            smtp_ssl_tls,
            app_deep_link_base,
        })
    }
}

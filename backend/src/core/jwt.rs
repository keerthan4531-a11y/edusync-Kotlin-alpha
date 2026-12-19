use chrono::{Duration, Utc};
use jsonwebtoken::{decode, encode, DecodingKey, EncodingKey, Header, Validation};
use serde::{Deserialize, Serialize};
use uuid::Uuid;

use crate::core::error::AppError;
use crate::core::rbac::UserRole;

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct TokenClaims {
    pub sub: String,
    pub email: String,
    pub role: UserRole,
    pub token_type: String,
    #[serde(default)]
    pub jti: Option<String>,
    #[serde(default)]
    pub token_version: i64,
    pub exp: usize,
    pub iat: usize,
}

pub fn create_token(
    user_id: &str,
    email: &str,
    role: UserRole,
    token_type: &str,
    ttl: Duration,
    secret: &str,
) -> Result<String, AppError> {
    create_token_versioned(user_id, email, role, token_type, 0, ttl, secret)
}

pub fn create_token_versioned(
    user_id: &str,
    email: &str,
    role: UserRole,
    token_type: &str,
    token_version: i64,
    ttl: Duration,
    secret: &str,
) -> Result<String, AppError> {
    let now = Utc::now();
    let exp = (now + ttl).timestamp().max(0) as usize;
    let iat = now.timestamp().max(0) as usize;

    let claims = TokenClaims {
        sub: user_id.to_string(),
        email: email.to_string(),
        role,
        token_type: token_type.to_string(),
        jti: Some(Uuid::new_v4().to_string()),
        token_version,
        exp,
        iat,
    };

    encode(
        &Header::default(),
        &claims,
        &EncodingKey::from_secret(secret.as_bytes()),
    )
    .map_err(|e| AppError::Internal(format!("JWT encode failed: {e}")))
}

pub fn decode_token(token: &str, secret: &str) -> Result<TokenClaims, AppError> {
    decode::<TokenClaims>(
        token,
        &DecodingKey::from_secret(secret.as_bytes()),
        &Validation::default(),
    )
    .map(|data| data.claims)
    .map_err(|e| AppError::Unauthorized(format!("Invalid or expired token: {e}")))
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn jwt_encode_decode_roundtrip() {
        let secret = "super-secret-test-key-for-edusync";
        let token = create_token(
            "stu-1",
            "student@edusync.edu",
            UserRole::Student,
            "access",
            Duration::minutes(30),
            secret,
        )
        .expect("token");
        let claims = decode_token(&token, secret).expect("claims");
        assert_eq!(claims.sub, "stu-1");
        assert_eq!(claims.role, UserRole::Student);
        assert!(claims.jti.is_some());
        assert!(decode_token(&token, "wrong-secret-key").is_err());
    }

    #[test]
    fn jwt_generates_unique_jti() {
        let secret = "super-secret-test-key-for-edusync";
        let t1 = create_token("u1", "a@b.edu", UserRole::Student, "refresh", Duration::days(1), secret)
            .expect("t1");
        let t2 = create_token("u1", "a@b.edu", UserRole::Student, "refresh", Duration::days(1), secret)
            .expect("t2");
        let c1 = decode_token(&t1, secret).expect("c1");
        let c2 = decode_token(&t2, secret).expect("c2");
        assert_ne!(c1.jti, c2.jti);
    }

    #[test]
    fn jwt_preserves_token_version() {
        let secret = "super-secret-test-key-for-edusync";
        let tok = create_token_versioned(
            "u1",
            "a@b.edu",
            UserRole::Faculty,
            "access",
            3,
            Duration::minutes(60),
            secret,
        )
        .expect("tok");
        let claims = decode_token(&tok, secret).expect("claims");
        assert_eq!(claims.token_version, 3);
        assert_eq!(claims.role, UserRole::Faculty);
    }
}

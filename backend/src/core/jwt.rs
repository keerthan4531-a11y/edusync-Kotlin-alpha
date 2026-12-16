use chrono::{Duration, Utc};
use jsonwebtoken::{decode, encode, DecodingKey, EncodingKey, Header, Validation};
use serde::{Deserialize, Serialize};

use crate::core::error::AppError;
use crate::core::rbac::UserRole;

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct TokenClaims {
    pub sub: String,
    pub email: String,
    pub role: UserRole,
    pub token_type: String,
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
    let now = Utc::now();
    let exp = (now + ttl).timestamp().max(0) as usize;
    let iat = now.timestamp().max(0) as usize;

    let claims = TokenClaims {
        sub: user_id.to_string(),
        email: email.to_string(),
        role,
        token_type: token_type.to_string(),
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
    }
}

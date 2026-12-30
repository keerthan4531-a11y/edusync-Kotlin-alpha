use chrono::{DateTime, FixedOffset, NaiveDate, Utc};
use serde::{Deserialize, Deserializer};

/// IST (+05:30) offset used for daily challenge & streak rollovers
pub fn ist_today() -> NaiveDate {
    let ist = FixedOffset::east_opt(5 * 3600 + 30 * 60)
        .unwrap_or_else(|| FixedOffset::east_opt(0).expect("UTC offset 0 is always valid"));
    Utc::now().with_timezone(&ist).date_naive()
}

pub fn now_utc() -> DateTime<Utc> {
    Utc::now()
}

/// Accepts both BSON DateTime (written by `$set: bson::DateTime::from_chrono(...)`)
/// and RFC3339 ISO strings (written by `serde` on `chrono::DateTime<Utc>`).
pub fn deserialize_flexible_datetime<'de, D>(deserializer: D) -> Result<DateTime<Utc>, D::Error>
where
    D: Deserializer<'de>,
{
    let val = bson::Bson::deserialize(deserializer)?;
    match val {
        bson::Bson::DateTime(dt) => Ok(dt.to_chrono()),
        bson::Bson::String(s) => DateTime::parse_from_rfc3339(&s)
            .map(|dt| dt.with_timezone(&Utc))
            .or_else(|_| Ok(Utc::now())),
        _ => Ok(Utc::now()),
    }
}

/// Optional variant of `deserialize_flexible_datetime`.
pub fn deserialize_flexible_opt_datetime<'de, D>(
    deserializer: D,
) -> Result<Option<DateTime<Utc>>, D::Error>
where
    D: Deserializer<'de>,
{
    let val = bson::Bson::deserialize(deserializer)?;
    match val {
        bson::Bson::Null => Ok(None),
        bson::Bson::DateTime(dt) => Ok(Some(dt.to_chrono())),
        bson::Bson::String(s) => Ok(DateTime::parse_from_rfc3339(&s)
            .ok()
            .map(|dt| dt.with_timezone(&Utc))),
        _ => Ok(None),
    }
}

use chrono::{DateTime, FixedOffset, NaiveDate, Utc};

/// IST (+05:30) offset used for daily challenge & streak rollovers
pub fn ist_today() -> NaiveDate {
    let ist = FixedOffset::east_opt(5 * 3600 + 30 * 60)
        .unwrap_or_else(|| FixedOffset::east_opt(0).expect("UTC offset 0 is always valid"));
    Utc::now().with_timezone(&ist).date_naive()
}

pub fn now_utc() -> DateTime<Utc> {
    Utc::now()
}

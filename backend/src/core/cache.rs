use std::{
    collections::HashMap,
    sync::Arc,
    time::{Duration, Instant},
};
use tokio::sync::RwLock;

struct CacheEntry<T> {
    value: T,
    expires_at: Instant,
}

/// Lightweight in-memory TTL cache so 1,000+ concurrent reads hit RAM (<0.1ms)
/// instead of hammering MongoDB Atlas M0.
#[derive(Clone)]
pub struct TtlCache<T: Clone> {
    inner: Arc<RwLock<HashMap<String, CacheEntry<T>>>>,
    ttl: Duration,
}

impl<T: Clone> TtlCache<T> {
    pub fn new(ttl_secs: u64) -> Self {
        Self {
            inner: Arc::new(RwLock::new(HashMap::new())),
            ttl: Duration::from_secs(ttl_secs),
        }
    }

    pub async fn get(&self, key: &str) -> Option<T> {
        let map = self.inner.read().await;
        map.get(key)
            .filter(|e| Instant::now() < e.expires_at)
            .map(|e| e.value.clone())
    }

    pub async fn set(&self, key: impl Into<String>, value: T) {
        let mut map = self.inner.write().await;
        if map.len() > 1000 {
            let now = Instant::now();
            map.retain(|_, e| now < e.expires_at);
        }
        map.insert(
            key.into(),
            CacheEntry {
                value,
                expires_at: Instant::now() + self.ttl,
            },
        );
    }

    pub async fn invalidate(&self, key: &str) {
        self.inner.write().await.remove(key);
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[tokio::test]
    async fn cache_sets_gets_and_invalidates() {
        let cache = TtlCache::new(60);
        assert!(cache.get("k").await.is_none());
        cache.set("k", "val".to_string()).await;
        assert_eq!(cache.get("k").await.as_deref(), Some("val"));
        cache.invalidate("k").await;
        assert!(cache.get("k").await.is_none());
    }
}

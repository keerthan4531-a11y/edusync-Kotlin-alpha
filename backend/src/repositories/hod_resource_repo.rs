use mongodb::{bson::doc, options::FindOptions, Collection, Database};

use crate::core::error::AppError;
use crate::models::hod::{HodResourceDoc, MaintenanceLogDoc, SoftwareLicenseDoc};

pub struct HodResourceRepo;

impl HodResourceRepo {
    fn resources(db: &Database) -> Collection<HodResourceDoc> {
        db.collection::<HodResourceDoc>("hod_resources")
    }

    fn maintenance(db: &Database) -> Collection<MaintenanceLogDoc> {
        db.collection::<MaintenanceLogDoc>("hod_maintenance")
    }

    fn licenses(db: &Database) -> Collection<SoftwareLicenseDoc> {
        db.collection::<SoftwareLicenseDoc>("hod_licenses")
    }

    pub async fn insert_resource(db: &Database, res: &HodResourceDoc) -> Result<(), AppError> {
        Self::resources(db).insert_one(res).await?;
        Ok(())
    }

    pub async fn list_resources(db: &Database) -> Result<Vec<HodResourceDoc>, AppError> {
        let opts = FindOptions::builder().limit(100).build();
        let mut cursor = Self::resources(db).find(doc! {}).with_options(opts).await?;
        let mut items = Vec::new();
        while cursor.advance().await? {
            items.push(cursor.deserialize_current()?);
        }
        Ok(items)
    }

    pub async fn count_resources(db: &Database) -> Result<u64, AppError> {
        let count = Self::resources(db).count_documents(doc! {}).await?;
        Ok(count)
    }

    pub async fn insert_maintenance(
        db: &Database,
        log: &MaintenanceLogDoc,
    ) -> Result<(), AppError> {
        Self::maintenance(db).insert_one(log).await?;
        Ok(())
    }

    pub async fn list_maintenance(db: &Database) -> Result<Vec<MaintenanceLogDoc>, AppError> {
        let opts = FindOptions::builder()
            .sort(doc! { "created_at": -1 })
            .limit(100)
            .build();
        let mut cursor = Self::maintenance(db).find(doc! {}).with_options(opts).await?;
        let mut items = Vec::new();
        while cursor.advance().await? {
            items.push(cursor.deserialize_current()?);
        }
        Ok(items)
    }

    pub async fn insert_license(db: &Database, lic: &SoftwareLicenseDoc) -> Result<(), AppError> {
        Self::licenses(db).insert_one(lic).await?;
        Ok(())
    }

    pub async fn list_licenses(db: &Database) -> Result<Vec<SoftwareLicenseDoc>, AppError> {
        let opts = FindOptions::builder().limit(100).build();
        let mut cursor = Self::licenses(db).find(doc! {}).with_options(opts).await?;
        let mut items = Vec::new();
        while cursor.advance().await? {
            items.push(cursor.deserialize_current()?);
        }
        Ok(items)
    }
}

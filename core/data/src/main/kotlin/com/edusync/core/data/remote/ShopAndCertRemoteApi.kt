package com.edusync.core.data.remote

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class RemoteShopItem(
    val id: String,
    val name: String,
    val description: String,
    val category: String,
    val priceCoins: Int,
    val iconKey: String
)

data class RemoteCertificate(
    val id: String,
    val stage: Int,
    val title: String,
    val verificationToken: String,
    val issuedAt: String
)

/**
 * Modular REST client for Coding Shop (`/api/shop/...`) and HMAC Certificates (`/api/certificates/...`).
 */
object ShopAndCertRemoteApi {

    suspend fun fetchShopItems(): Result<List<RemoteShopItem>> = withContext(Dispatchers.IO) {
        EduSyncApiClient.executeAuthed("GET", "/api/shop/items", null).mapCatching { root ->
            root.arr("data").map { s ->
                RemoteShopItem(
                    id = s.str("_id").ifBlank { s.str("id") },
                    name = s.str("name"),
                    description = s.str("description"),
                    category = s.str("category"),
                    priceCoins = s.intVal("price_coins"),
                    iconKey = s.str("icon_key")
                )
            }
        }
    }

    suspend fun purchaseShopItem(itemId: String): Result<Int> = withContext(Dispatchers.IO) {
        val body = MiniJson.obj("item_id" to itemId)
        EduSyncApiClient.executeAuthed("POST", "/api/shop/purchase", body).mapCatching { root ->
            root.obj("data")?.intVal("remaining_coins") ?: 0
        }
    }

    suspend fun fetchMyCertificates(): Result<List<RemoteCertificate>> = withContext(Dispatchers.IO) {
        EduSyncApiClient.executeAuthed("GET", "/api/certificates", null).mapCatching { root ->
            root.arr("data").map { c ->
                RemoteCertificate(
                    id = c.str("_id").ifBlank { c.str("id") },
                    stage = c.intVal("stage"),
                    title = c.str("title"),
                    verificationToken = c.str("verification_token"),
                    issuedAt = c.str("issued_at").take(10)
                )
            }
        }
    }

    suspend fun issueCertificate(stage: Int): Result<RemoteCertificate> = withContext(Dispatchers.IO) {
        val body = MiniJson.obj("stage" to stage)
        EduSyncApiClient.executeAuthed("POST", "/api/certificates/issue", body).mapCatching { root ->
            val c = root.obj("data") ?: error("Missing certificate data")
            RemoteCertificate(
                id = c.str("_id").ifBlank { c.str("id") },
                stage = c.intVal("stage"),
                title = c.str("title"),
                verificationToken = c.str("verification_token"),
                issuedAt = c.str("issued_at").take(10)
            )
        }
    }
}

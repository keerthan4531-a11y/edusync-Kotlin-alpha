package com.edusync.core.data.remote

import com.edusync.core.model.ChestClaimResult
import com.edusync.core.model.CodingShopItem
import com.edusync.core.model.DailyChestStatus
import com.edusync.core.model.ShopState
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

    suspend fun fetchShopState(): Result<ShopState> = withContext(Dispatchers.IO) {
        EduSyncApiClient.executeAuthed("GET", "/api/shop/state", null).mapCatching { root ->
            val d = root.obj("data") ?: error("Missing shop state")
            val chestObj = d.obj("daily_chest")
            val chest = DailyChestStatus(
                canClaim = chestObj?.bool("can_claim") ?: true,
                nextClaimAtMs = chestObj?.longVal("next_claim_at_ms") ?: 0L,
                cooldownSeconds = chestObj?.longVal("cooldown_seconds")?.takeIf { it > 0L } ?: 86_400L,
                rewardCoins = chestObj?.intVal("reward_coins")?.takeIf { it > 0 } ?: 25,
                rewardXp = chestObj?.intVal("reward_xp")?.takeIf { it > 0 } ?: 50
            )
            val items = d.arr("items").map { itObj ->
                val cat = itObj.str("category").uppercase().ifBlank { "POWERUP" }
                val count = itObj.intVal("owned_count")
                CodingShopItem(
                    id = itObj.str("item_id"),
                    name = itObj.str("name"),
                    description = itObj.str("description"),
                    cost = itObj.intVal("price"),
                    icon = "",
                    owned = itObj.bool("is_owned") || count > 0,
                    category = cat,
                    iconKey = itObj.str("icon_key").ifBlank { "shield" },
                    isEquipped = itObj.bool("is_equipped"),
                    ownedCount = count,
                    isStackable = itObj.bool("is_stackable")
                )
            }
            ShopState(
                balance = d.intVal("balance"),
                currencyLabel = d.str("currency_label").ifBlank { "Coins" },
                dailyChest = chest,
                items = items
            )
        }
    }

    suspend fun equipShopItem(itemId: String, equipped: Boolean): Result<Unit> =
        withContext(Dispatchers.IO) {
            val body = MiniJson.obj("item_id" to itemId, "equipped" to equipped)
            EduSyncApiClient.executeAuthed("POST", "/api/shop/equip", body).map { }
        }

    suspend fun claimDailyChest(): Result<ChestClaimResult> = withContext(Dispatchers.IO) {
        EduSyncApiClient.executeAuthed("POST", "/api/shop/daily-chest/claim", null).mapCatching { root ->
            val d = root.obj("data") ?: error("Missing chest claim response")
            ChestClaimResult(
                success = true,
                coinsAwarded = d.intVal("coins_awarded"),
                xpAwarded = d.intVal("xp_awarded"),
                newBalance = d.intVal("new_balance"),
                nextClaimAtMs = d.longVal("next_claim_at_ms")
            )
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

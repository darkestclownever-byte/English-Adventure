package com.ultrahacker.englishadventure.data.repo

import com.google.firebase.firestore.FirebaseFirestore
import com.ultrahacker.englishadventure.core.analytics.AnalyticsTracker
import com.ultrahacker.englishadventure.data.model.ShopItemDef
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

/**
 * Star economy: purchase mutations are validated and committed by a callable;
 * the client observes `users/{uid}/inventory/{itemId}` read-only.
 */
class ShopRepository(
    private val firestore: FirebaseFirestore,
    private val contentRepository: ContentRepository,
    private val analytics: AnalyticsTracker,
    private val serverEconomyClient: ServerEconomyClient,
) {

    /** Validated shop catalogue from assets. */
    fun defs(): List<ShopItemDef> = contentRepository.shopItems()

    /**
     * Buys a catalog item; price, balance check, and inventory grant are server-owned.
     *
     * @return the new star balance, or Error("not_enough_stars").
     */
    suspend fun purchase(uid: String, item: ShopItemDef): RepoResult<Int> {
        val canonicalItem = defs().firstOrNull { it.id == item.id }
            ?: return RepoResult.error("unknown_item")
        return when (val result = serverEconomyClient.purchaseShopItem(uid, canonicalItem.id)) {
            is RepoResult.Success -> {
                runCatching { analytics.logStarSpent(canonicalItem.id, canonicalItem.priceStars) }
                RepoResult.success(result.data)
            }
            is RepoResult.Error -> result
        }
    }

    /** Live inventory stream: itemId -> owned quantity. */
    fun observeInventory(uid: String): Flow<Map<String, Int>> = callbackFlow {
        val registration = firestore.collection(USERS).document(uid)
            .collection(INVENTORY)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    close(error)
                    return@addSnapshotListener
                }
                val owned = snapshot?.documents?.associate { doc ->
                    doc.id to (doc.getLong("qty")?.toInt() ?: 0)
                } ?: emptyMap()
                trySend(owned)
            }
        awaitClose { registration.remove() }
    }

    private companion object {
        const val USERS = "users"
        const val INVENTORY = "inventory"
    }
}

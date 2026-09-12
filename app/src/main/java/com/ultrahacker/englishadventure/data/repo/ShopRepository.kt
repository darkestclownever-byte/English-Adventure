package com.ultrahacker.englishadventure.data.repo

import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.ultrahacker.englishadventure.core.analytics.AnalyticsTracker
import com.ultrahacker.englishadventure.data.model.ShopItemDef
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

/**
 * Star economy: transactional purchases against users/{uid}.stars with
 * per-item inventory at users/{uid}/inventory/{itemId}.
 */
class ShopRepository(
    private val firestore: FirebaseFirestore,
    private val contentRepository: ContentRepository,
    private val analytics: AnalyticsTracker,
) {

    /** Validated shop catalogue from assets. */
    fun defs(): List<ShopItemDef> = contentRepository.shopItems()

    /**
     * Buys [item]: verifies balance, decrements stars, bumps inventory qty.
     *
     * @return the new star balance, or Error("not_enough_stars").
     */
    suspend fun purchase(uid: String, item: ShopItemDef): RepoResult<Int> = try {
        val newBalance = firestore.runTransaction { tx ->
            val userRef = firestore.collection(USERS).document(uid)
            val userSnap = tx.get(userRef)
            val balance = userSnap.getLong("stars")?.toInt() ?: 0
            if (balance < item.priceStars) {
                return@runTransaction -1 // sentinel: insufficient funds
            }
            tx.update(userRef, mapOf("stars" to FieldValue.increment(-item.priceStars.toLong())))
            tx.set(
                userRef.collection(INVENTORY).document(item.id),
                mapOf(
                    "itemId" to item.id,
                    "qty" to FieldValue.increment(item.grantQty.toLong()),
                    "type" to item.type,
                    "firstAcquiredAt" to FieldValue.serverTimestamp(),
                ),
                com.google.firebase.firestore.SetOptions.merge(),
            )
            balance - item.priceStars
        }.await()

        if (newBalance < 0) {
            RepoResult.error("not_enough_stars")
        } else {
            analytics.logStarSpent(item.id, item.priceStars)
            RepoResult.success(newBalance)
        }
    } catch (t: Throwable) {
        RepoResult.error("purchase_failed")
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

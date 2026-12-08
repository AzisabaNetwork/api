package net.azisaba.api.server.store

import net.azisaba.api.Logger
import net.azisaba.api.data.PurchaseAnnouncementV2
import net.azisaba.api.data.StorePurchaseItemV2
import net.azisaba.api.server.DatabaseManager
import net.azisaba.api.server.RedisManager
import net.azisaba.api.server.ServerConfig
import net.azisaba.api.server.schemas.AzisabaAPI
import net.azisaba.api.server.schemas.LuckPerms
import net.azisaba.api.server.schemas.SpicyAzisaBan
import net.azisaba.api.server.util.Util
import net.azisaba.api.util.JSON
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.plus
import org.jetbrains.exposed.v1.jdbc.insertIgnore
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.jetbrains.exposed.v1.jdbc.update
import java.security.MessageDigest
import java.util.*

object StoreFulfillmentOutbox {
    enum class AcceptResult { ACCEPTED, DUPLICATE, CONFLICT }

    fun accept(fulfillment: StoreFulfillmentRequest): AcceptResult {
        val payload = JSON.encodeToString(StoreFulfillmentRequest.serializer(), fulfillment)
        val hash = MessageDigest.getInstance("SHA-256").digest(payload.toByteArray()).toHex()
        val table = AzisabaAPI.StoreFulfillmentsTable
        return transaction(DatabaseManager.azisabaApi) {
            val now = System.currentTimeMillis() / 1000
            val inserted = table.insertIgnore {
                it[table.orderId] = fulfillment.orderId
                it[table.payloadHash] = hash
                it[table.payload] = payload
                it[table.status] = "pending"
                it[table.createdAt] = now
                it[table.updatedAt] = now
            }
            if (inserted.insertedCount == 1) return@transaction AcceptResult.ACCEPTED

            val existing = table.selectAll().where { table.orderId eq fulfillment.orderId }.single()
            if (existing[table.payloadHash] == hash ||
                matchesStoredFulfillment(existing[table.payload], fulfillment)
            ) {
                AcceptResult.DUPLICATE
            } else {
                AcceptResult.CONFLICT
            }
        }
    }

    // Older rows were hashed from the original JSON, which can contain extra fields.
    internal fun matchesStoredFulfillment(payload: String, fulfillment: StoreFulfillmentRequest): Boolean =
        runCatching { JSON.decodeFromString<StoreFulfillmentRequest>(payload) }.getOrNull() == fulfillment

    fun dispatchPending() {
        val pending = transaction(DatabaseManager.azisabaApi) {
            AzisabaAPI.StoreFulfillmentsTable.selectAll()
                .filter {
                    it[AzisabaAPI.StoreFulfillmentsTable.status] == "pending" ||
                        it[AzisabaAPI.StoreFulfillmentsTable.status] == "failed"
                }
                .take(25)
                .map(::toPending)
        }
        pending.forEach { (orderId, payload) ->
            try {
                val fulfillment = JSON.decodeFromString<StoreFulfillmentRequest>(payload)
                if (fulfillment.mode == "live") publish(fulfillment)
                mark(orderId, if (fulfillment.mode == "live") "dispatched" else "test_skipped", null)
            } catch (exception: Exception) {
                Logger.currentLogger.error("Failed to dispatch store fulfillment $orderId", exception)
                mark(orderId, "failed", exception.message?.take(1000))
            }
        }
    }

    private fun publish(fulfillment: StoreFulfillmentRequest) {
        val uuid = UUID.fromString(fulfillment.playerUuid)
        val playerName = try {
            SpicyAzisaBan.Players.getUsernameById(uuid)
        } catch (e: Exception) {
            Logger.currentLogger.error("Failed to get player name for UUID $uuid", e)
            null
        }
        RedisManager.pool.resource.use { jedis ->
            fulfillment.products.forEach { product ->
                val message = StorePurchaseItemV2(
                    fulfillment.orderId,
                    product.deliveryId,
                    product.toProduct(uuid),
                )
                jedis.publish(
                    "azisaba-api:store:purchase-item:v2",
                    JSON.encodeToString(StorePurchaseItemV2.serializer(), message),
                )
            }
            val announcement = PurchaseAnnouncementV2(
                fulfillment.orderId,
                "${fulfillment.orderId}:announcement",
                uuid,
                fulfillment.amountTotal,
            )
            jedis.publish(
                "azisaba-api:store:purchase:v2",
                JSON.encodeToString(PurchaseAnnouncementV2.serializer(), announcement),
            )
        }
        val payment = fulfillment.paymentIntentId ?: "(payment intent unavailable)"
        val failedNodes = mutableListOf<String>()
        fulfillment.products.filter { it.id != null }.forEach { product ->
            val node = "azisaba.store.${product.id}"
            try {
                LuckPerms.UserPermissions.setPermission(uuid, node, true)
            } catch (e: Exception) {
                Logger.currentLogger.error("Failed to set permission node $node for $uuid", e)
                failedNodes.add(node)
            }
        }
        Util.sendDiscordWebhookAsync(
            ServerConfig.instance.store.discordNotifyUrl,
            null,
            """
                ${playerName ?: uuid} が ${fulfillment.amountTotal} ${fulfillment.currency.uppercase()} の支払いを完了しました。
                Checkout Session ID: `${fulfillment.sessionId}`
                Payment Intent ID: [`$payment`](https://dashboard.stripe.com/payments/$payment)
                プレイヤーUUID: $uuid
                Order ID: `${fulfillment.orderId}`
                失敗した権限ノード: ${failedNodes.joinToString(", ") { "`$it`" }}
            """.trimIndent(),
        )
    }

    private fun mark(orderId: String, status: String, error: String?) {
        transaction(DatabaseManager.azisabaApi) {
            AzisabaAPI.StoreFulfillmentsTable.update({ AzisabaAPI.StoreFulfillmentsTable.orderId eq orderId }) {
                it[AzisabaAPI.StoreFulfillmentsTable.status] = status
                it[AzisabaAPI.StoreFulfillmentsTable.attempts] =
                    AzisabaAPI.StoreFulfillmentsTable.attempts + 1
                it[AzisabaAPI.StoreFulfillmentsTable.lastError] = error
                it[AzisabaAPI.StoreFulfillmentsTable.updatedAt] = System.currentTimeMillis() / 1000
            }
        }
    }

    private fun toPending(row: ResultRow) =
        row[AzisabaAPI.StoreFulfillmentsTable.orderId] to row[AzisabaAPI.StoreFulfillmentsTable.payload]
}

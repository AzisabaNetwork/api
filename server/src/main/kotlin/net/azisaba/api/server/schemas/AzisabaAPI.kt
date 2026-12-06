package net.azisaba.api.server.schemas

import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.core.dao.id.EntityID
import org.jetbrains.exposed.v1.core.dao.id.LongIdTable
import org.jetbrains.exposed.v1.dao.LongEntity
import org.jetbrains.exposed.v1.dao.LongEntityClass

object AzisabaAPI {
    object PlayerDataPrivacyTable : Table("player_data_privacy") {
        val playerUUID = char("player_uuid", 36)
        val shareInventory = bool("share_inventory").default(false)
        val shareEnderChest = bool("share_enderchest").default(false)
        val updatedAt = long("updated_at").default(0L)

        override val primaryKey = PrimaryKey(playerUUID)
    }

    object APIKeyTable : LongIdTable("api_keys") {
        val key = varchar("key", 64)
        val player = varchar("player", 36) // uuid
        val createdAt = long("created_at")
        val uses = long("uses").default(0L)

        init {
            uniqueIndex("player_key", key, player)
        }
    }

    class APIKey(id: EntityID<Long>) : LongEntity(id) {
        companion object : LongEntityClass<APIKey>(APIKeyTable)

        var key by APIKeyTable.key
        var player by APIKeyTable.player
        var createdAt by APIKeyTable.createdAt
        var uses by APIKeyTable.uses
    }

    object ProductsTable : LongIdTable("products") {
        val name = varchar("name", 128)
        val description = text("description")
        val price = integer("price")
        val imageUrl = varchar("image_url", 1000)
        val tags = varchar("tags", 1000)
        val hidden = bool("hidden")
        val priceId = varchar("price_id", 128)
        val once = bool("once").default(false)
    }

    class Product(id: EntityID<Long>) : LongEntity(id) {
        companion object : LongEntityClass<Product>(ProductsTable)

        var name by ProductsTable.name
        var description by ProductsTable.description
        var price by ProductsTable.price
        var imageUrl by ProductsTable.imageUrl
        var tags by ProductsTable.tags
        var hidden by ProductsTable.hidden
        var priceId by ProductsTable.priceId
        var once by ProductsTable.once
    }

    object SaraProductsTable : LongIdTable("sara_products") {
        val name = varchar("name", 128)
        val description = text("description")
        val price = integer("price")
        val imageUrl = varchar("image_url", 1000)
        val hidden = bool("hidden")
        val productId = varchar("product_id", 128)
    }

    object StoreRequestsTable : Table("store_requests") {
        val requestId = varchar("request_id", 64)
        val createdAt = long("created_at")

        override val primaryKey = PrimaryKey(requestId)
    }

    object StoreFulfillmentsTable : Table("store_fulfillments") {
        val orderId = varchar("order_id", 64)
        val payloadHash = char("payload_hash", 64)
        val payload = text("payload")
        val status = varchar("status", 32).default("pending")
        val attempts = integer("attempts").default(0)
        val lastError = text("last_error").nullable()
        val createdAt = long("created_at")
        val updatedAt = long("updated_at")

        override val primaryKey = PrimaryKey(orderId)
    }

    object StoreAdminAuditTable : LongIdTable("store_admin_audit") {
        val actorUserId = varchar("actor_user_id", 32)
        val action = varchar("action", 16)
        val productKind = varchar("product_kind", 16)
        val productId = long("product_id")
        val beforeJson = text("before_json").nullable()
        val afterJson = text("after_json").nullable()
        val createdAt = long("created_at")
    }

    class SaraProduct(id: EntityID<Long>) : LongEntity(id) {
        companion object : LongEntityClass<SaraProduct>(SaraProductsTable)

        var name by SaraProductsTable.name
        var description by SaraProductsTable.description
        var price by SaraProductsTable.price
        var imageUrl by SaraProductsTable.imageUrl
        var hidden by SaraProductsTable.hidden
        var productId by SaraProductsTable.productId
    }
}

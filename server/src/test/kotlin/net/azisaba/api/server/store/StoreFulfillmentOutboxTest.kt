package net.azisaba.api.server.store

import net.azisaba.api.util.JSON
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class StoreFulfillmentOutboxTest {
    @Test
    fun `incoming and stored legacy payloads can be read without retaining email`() {
        val oldPayload = """
            {
                "order_id": "test-order",
                "session_id": "test-session",
                "player_uuid": "bbd8e305-8255-4442-9c03-3042a1ba42bc",
                "amount_total": 500,
                "currency": "jpy",
                "mode": "live",
                "products": [{"kind":"product","delivery_id":"delivery","id":12}],
                "customer_email": "test@example.invalid",
                "customerEmail": "test@example.invalid"
            }
        """.trimIndent()
        val fulfillment = JSON.decodeFromString<StoreFulfillmentRequest>(oldPayload)
        val payload = JSON.encodeToString(StoreFulfillmentRequest.serializer(), fulfillment)

        assertFalse(payload.contains("customer_email"))
        assertFalse(payload.contains("customerEmail"))
        assertFalse(payload.contains("test@example.invalid"))
        assertEquals(fulfillment, JSON.decodeFromString<StoreFulfillmentRequest>(payload))
        assertTrue(StoreFulfillmentOutbox.matchesStoredFulfillment(oldPayload, fulfillment))
        assertFalse(StoreFulfillmentOutbox.matchesStoredFulfillment(oldPayload, fulfillment.copy(amountTotal = 501)))
    }
}

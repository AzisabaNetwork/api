package net.azisaba.api.server.util

import java.time.Duration
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RateLimiterOnceTest {
    @Test
    fun concurrentRequestsForTheSameKeyAreAdmittedOnce() {
        val limiter = RateLimiterOnce<String>(Duration.ofMinutes(2))
        val start = CountDownLatch(1)
        val executor = Executors.newFixedThreadPool(8)
        try {
            val requests = List(8) {
                executor.submit<Boolean> {
                    check(start.await(5, TimeUnit.SECONDS))
                    limiter.tryAccess("player")
                }
            }
            start.countDown()
            assertEquals(1, requests.count { it.get(5, TimeUnit.SECONDS) })
            assertFalse(limiter.tryAccess("player"))
            assertTrue(limiter.tryAccess("another-player"))
        } finally {
            executor.shutdownNow()
        }
    }
}

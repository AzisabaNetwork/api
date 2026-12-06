package net.azisaba.api.server.util

import java.time.Duration

class RateLimiterOnce<K : Any>(val period: Duration) {
    private val lastAccessed = mutableMapOf<K, Long>()

    private val periodNanos = period.toNanos()

    @Synchronized
    fun tryAccess(key: K): Boolean {
        val now = System.nanoTime()
        // Entries are in insertion order, so expired entries are at the front.
        val entries = lastAccessed.entries.iterator()
        while (entries.hasNext()) {
            if (now - entries.next().value < periodNanos) break
            entries.remove()
        }
        if (key in lastAccessed) return false
        lastAccessed[key] = now
        return true
    }
}

package com.example.domain.resilience

import android.util.Log
import kotlinx.coroutines.delay
import kotlin.random.Random

object JitterBackoff {
    suspend fun <T> retryWithBackoff(
        maxAttempts: Int = 3,
        initialDelayMs: Long = 800,
        factor: Double = 1.8,
        maxDelayMs: Long = 6000,
        block: suspend () -> T
    ): T {
        var currentDelay = initialDelayMs
        for (attempt in 1..maxAttempts) {
            try {
                return block()
            } catch (e: Exception) {
                if (attempt == maxAttempts) {
                    throw e
                }
                // Calculate backoff delay
                val rawDelay = (currentDelay * factor).toLong().coerceAtMost(maxDelayMs)
                // Add randomized jitter to prevent network collisions / congestion
                val jitter = Random.nextLong(100, (rawDelay * 0.4).toLong().coerceAtLeast(150))
                val totalDelay = rawDelay + jitter
                Log.w("JitterBackoff", "Attempt $attempt failed. Retrying in $totalDelay ms (jitter applied callback)...")
                delay(totalDelay)
                currentDelay = rawDelay
            }
        }
        throw IllegalStateException("Unreachable code flow")
    }
}

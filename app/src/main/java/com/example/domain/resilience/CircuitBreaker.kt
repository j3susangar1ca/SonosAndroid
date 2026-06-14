package com.example.domain.resilience

import android.util.Log

enum class CircuitBreakerState { CLOSED, OPEN, HALF_OPEN }

class CircuitBreaker(
    val name: String,
    val failureThreshold: Int = 3,
    val resetTimeoutMs: Long = 5000
) {
    private var state = CircuitBreakerState.CLOSED
    private var failureCount = 0
    private var lastStateChangeTime = System.currentTimeMillis()

    @Synchronized
    fun getState(): CircuitBreakerState {
        val now = System.currentTimeMillis()
        if (state == CircuitBreakerState.OPEN && now - lastStateChangeTime > resetTimeoutMs) {
            state = CircuitBreakerState.HALF_OPEN
            lastStateChangeTime = now
            failureCount = 0
            Log.d("CircuitBreaker", "[$name] Entered HALF_OPEN state (testing connection health)")
        }
        return state
    }

    @Synchronized
    fun recordSuccess() {
        if (state == CircuitBreakerState.HALF_OPEN || state == CircuitBreakerState.OPEN) {
            state = CircuitBreakerState.CLOSED
            Log.d("CircuitBreaker", "[$name] Returned to CLOSED state (communication is healthy)")
        }
        failureCount = 0
    }

    @Synchronized
    fun recordFailure() {
        failureCount++
        Log.e("CircuitBreaker", "[$name] Failure recorded: $failureCount/$failureThreshold in state $state")
        if (failureCount >= failureThreshold) {
            state = CircuitBreakerState.OPEN
            lastStateChangeTime = System.currentTimeMillis()
            Log.e("CircuitBreaker", "[$name] Tripped to OPEN state! Network blocks now active.")
        }
    }

    suspend fun <T> run(fallback: T, block: suspend () -> T): T {
        val currentState = getState()
        if (currentState == CircuitBreakerState.OPEN) {
            Log.w("CircuitBreaker", "[$name] Call bypassed due to OPEN Circuit Breaker.")
            return fallback
        }
        return try {
            val result = block()
            recordSuccess()
            result
        } catch (e: Exception) {
            recordFailure()
            throw e
        }
    }
}

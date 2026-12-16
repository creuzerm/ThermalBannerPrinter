package com.creuzerm.thermalbanner.bluetooth

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.ConcurrentHashMap

/**
 * Per-printer coroutine lock registry so jobs targeting different printers execute concurrently,
 * while concurrent jobs to the same physical printer are serialized safely.
 */
object TransportLockManager {
    private val locks = ConcurrentHashMap<String, Mutex>()

    suspend fun <T> withDeviceLock(deviceKey: String, block: suspend () -> T): T {
        val mutex = locks.computeIfAbsent(deviceKey) { Mutex() }
        return mutex.withLock { block() }
    }
}

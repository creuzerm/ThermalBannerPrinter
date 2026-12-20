package com.creuzerm.thermalbanner.bluetooth

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.ceil

data class DrainPlan(
    val targetDrainSeconds: Int,
    val expectedPhysicalSeconds: Int,
    val elapsedStreamSeconds: Int,
    val usedDynamicEstimate: Boolean
)

data class DrainStatusUpdate(
    val remainingSec: Int,
    val totalSec: Int,
    val confirmedByPrinter: Boolean
)

/**
 * Pure-Kotlin helpers for dynamic length-scaled drain timing, persistent idle holds,
 * and smart completion-fence waiting across all thermal printer protocols.
 */
object BluetoothDrainPolicy {
    const val MIN_SPEED_MM_PER_SEC: Int = 5
    const val MAX_SPEED_MM_PER_SEC: Int = 150
    const val MAX_MANUAL_DRAIN_SEC: Int = 180
    const val MAX_DYNAMIC_DRAIN_SEC: Int = 600
    const val MIN_IDLE_MINUTES: Int = 1
    const val MAX_IDLE_MINUTES: Int = 15
    const val SAFETY_MARGIN_SEC: Int = 8
    const val FENCE_TAIL_GRACE_SEC: Int = 2
    const val MAX_FLOW_PAUSE_MS: Long = 15_000L

    fun estimatePaperLengthMm(totalDotLines: Int, dpi: Int, feedUnits: Int = 0): Float {
        val safeDpi = dpi.coerceIn(72, 600)
        val rasterMm = if (totalDotLines > 0) (totalDotLines.toFloat() / safeDpi) * 25.4f else 0f
        val feedMm = feedUnits.coerceAtLeast(0) * 3.0f
        return rasterMm + feedMm
    }

    fun computeDrainPlan(
        baseDrainSeconds: Int,
        autoDynamicDrain: Boolean,
        paperLengthMm: Float,
        estimatedSpeedMmPerSec: Int,
        elapsedStreamMs: Long
    ): DrainPlan {
        val safeBase = baseDrainSeconds.coerceIn(0, MAX_MANUAL_DRAIN_SEC)
        val elapsedSec = (elapsedStreamMs.coerceAtLeast(0L) / 1000L).toInt()
        if (!autoDynamicDrain || paperLengthMm <= 0f) {
            return DrainPlan(
                targetDrainSeconds = safeBase,
                expectedPhysicalSeconds = 0,
                elapsedStreamSeconds = elapsedSec,
                usedDynamicEstimate = false
            )
        }
        val safeSpeed = estimatedSpeedMmPerSec.coerceIn(MIN_SPEED_MM_PER_SEC, MAX_SPEED_MM_PER_SEC)
        val expectedPhysicalSec = ceil(paperLengthMm / safeSpeed.toFloat()).toInt().coerceAtLeast(1)
        val remainingPhysicalSec = (expectedPhysicalSec - elapsedSec).coerceAtLeast(0)
        val dynamicTotal = (remainingPhysicalSec + SAFETY_MARGIN_SEC).coerceAtMost(MAX_DYNAMIC_DRAIN_SEC)
        val target = maxOf(safeBase, dynamicTotal).coerceAtMost(MAX_DYNAMIC_DRAIN_SEC)
        return DrainPlan(
            targetDrainSeconds = target,
            expectedPhysicalSeconds = expectedPhysicalSec,
            elapsedStreamSeconds = elapsedSec,
            usedDynamicEstimate = target > safeBase
        )
    }

    fun computePersistentIdleHoldSec(idleDisconnectMinutes: Int, drainPlan: DrainPlan): Int {
        val idleSec = idleDisconnectMinutes.coerceIn(MIN_IDLE_MINUTES, MAX_IDLE_MINUTES) * 60
        return maxOf(idleSec, drainPlan.targetDrainSeconds)
    }

    /**
     * Waits for either [targetDrainSeconds] to elapse, [skipSignal] ("Finish Now") to complete,
     * or the printer completion fence to be confirmed (clamping remaining wait to [tailGraceSeconds]).
     * Returns `true` if confirmed by the printer fence.
     */
    suspend fun awaitSmartDrain(
        targetDrainSeconds: Int,
        isFenceConfirmed: () -> Boolean,
        isFlowPaused: () -> Boolean,
        skipSignal: CompletableDeferred<Unit>? = null,
        tailGraceSeconds: Int = FENCE_TAIL_GRACE_SEC,
        tickMs: Long = 1000L,
        onTick: (DrainStatusUpdate) -> Unit = {},
        onLog: (String) -> Unit = {}
    ): Boolean {
        if (targetDrainSeconds <= 0) return isFenceConfirmed()
        var remaining = targetDrainSeconds
        var confirmed = false
        var confirmedLogged = false
        val safeTickMs = tickMs.coerceAtLeast(1L)
        val safeGrace = tailGraceSeconds.coerceAtLeast(0)

        while (remaining > 0) {
            currentCoroutineContext().ensureActive()
            if (skipSignal?.isCompleted == true) break

            if (!confirmed && isFenceConfirmed() && !isFlowPaused()) {
                confirmed = true
                val clamped = minOf(remaining, safeGrace)
                if (!confirmedLogged) {
                    confirmedLogged = true
                    onLog("Printer confirmed end-of-job fence; finishing in ${clamped}s...")
                }
                remaining = clamped
                if (remaining <= 0) break
            }

            onTick(
                DrainStatusUpdate(
                    remainingSec = remaining,
                    totalSec = targetDrainSeconds,
                    confirmedByPrinter = confirmed
                )
            )

            if (skipSignal != null) {
                withTimeoutOrNull(safeTickMs) { skipSignal.await() }
            } else {
                delay(safeTickMs)
            }

            if (skipSignal?.isCompleted == true) break
            remaining--
        }

        return confirmed
    }
}

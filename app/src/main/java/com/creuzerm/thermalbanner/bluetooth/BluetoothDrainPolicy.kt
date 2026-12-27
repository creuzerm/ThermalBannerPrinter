package com.creuzerm.thermalbanner.bluetooth

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.ceil
import kotlin.math.roundToInt

data class DrainPlan(
    val targetDrainSeconds: Int,
    val expectedPhysicalSeconds: Int,
    val elapsedStreamSeconds: Int,
    val usedDynamicEstimate: Boolean,
    val marginSeconds: Int = 0,
    /** How long the paper should still be moving, with no margin. 0 when the wait is set by hand. */
    val remainingPhysicalSeconds: Int = 0
)

data class DrainStatusUpdate(
    val remainingSec: Int,
    val totalSec: Int,
    val confirmedByPrinter: Boolean
)

/**
 * Works out how fast the printer really prints from the moments it stops taking data.
 *
 * A printer with a full buffer makes a write wait. Its buffer is equally full at the start of each such wait, so
 * whatever was sent between two of them is what it printed in that time, however big the buffer is.
 */
class PrintPaceMeter {
    private var firstStall: Stall? = null
    private var lastStall: Stall? = null

    private data class Stall(val atMs: Long, val bytesSentBefore: Long)

    /** Call for every write, with the time it was handed over and the time the link had taken it. */
    fun onWrite(bytesSentBefore: Long, startedMs: Long, finishedMs: Long) {
        if (finishedMs - startedMs < STALL_MS) return
        val stall = Stall(startedMs, bytesSentBefore)
        if (firstStall == null) firstStall = stall
        lastStall = stall
    }

    /** The measured speed, or null when the printer did not wait often enough to tell. */
    fun measuredSpeedMmPerSec(totalBytesSent: Long, paperLengthMm: Float): Float? {
        val first = firstStall ?: return null
        val last = lastStall ?: return null
        val elapsedMs = last.atMs - first.atMs
        val printedBytes = last.bytesSentBefore - first.bytesSentBefore
        if (elapsedMs < MIN_SPAN_MS || printedBytes <= 0L || totalBytesSent <= 0L || paperLengthMm <= 0f) return null
        val printedMm = paperLengthMm * (printedBytes.toDouble() / totalBytesSent)
        return (printedMm / (elapsedMs / 1000.0)).toFloat()
    }

    companion object {
        /** Shorter waits are ordinary radio hiccups, not a full buffer. */
        const val STALL_MS: Long = 2_000L
        const val MIN_SPAN_MS: Long = 5_000L
    }
}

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
    /** A wrong speed guess costs more on a long print, so the margin grows with it. */
    const val SAFETY_MARGIN_FRACTION: Float = 0.2f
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
        elapsedStreamMs: Long,
        measuredSpeedMmPerSec: Float? = null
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
        // Only ever slow down for a measurement: hanging up too early loses the end of the print.
        val speed = minOf(estimatedSpeedMmPerSec.toFloat(), measuredSpeedMmPerSec ?: Float.MAX_VALUE)
            .coerceIn(MIN_SPEED_MM_PER_SEC.toFloat(), MAX_SPEED_MM_PER_SEC.toFloat())
        val expectedPhysicalSec = ceil(paperLengthMm / speed).toInt().coerceAtLeast(1)
        val marginSec = maxOf(SAFETY_MARGIN_SEC, (expectedPhysicalSec * SAFETY_MARGIN_FRACTION).roundToInt())
        val remainingPhysicalSec = (expectedPhysicalSec - elapsedSec).coerceAtLeast(0)
        val dynamicTotal = (remainingPhysicalSec + marginSec).coerceAtMost(MAX_DYNAMIC_DRAIN_SEC)
        val target = maxOf(safeBase, dynamicTotal).coerceAtMost(MAX_DYNAMIC_DRAIN_SEC)
        return DrainPlan(
            targetDrainSeconds = target,
            expectedPhysicalSeconds = expectedPhysicalSec,
            elapsedStreamSeconds = elapsedSec,
            usedDynamicEstimate = target > safeBase,
            marginSeconds = marginSec,
            remainingPhysicalSeconds = remainingPhysicalSec.coerceAtMost(MAX_DYNAMIC_DRAIN_SEC)
        )
    }

    fun computePersistentIdleHoldSec(idleDisconnectMinutes: Int, drainPlan: DrainPlan): Int {
        val idleSec = idleDisconnectMinutes.coerceIn(MIN_IDLE_MINUTES, MAX_IDLE_MINUTES) * 60
        return maxOf(idleSec, drainPlan.targetDrainSeconds)
    }

    /**
     * Waits for either [targetDrainSeconds] to elapse, [skipSignal] ("Finish Now") to complete,
     * or the printer completion fence to be confirmed (clamping remaining wait to [tailGraceSeconds]).
     * Some printers answer the fence once they have read the last data, while the paper is still moving, so an answer
     * never ends the wait before [minPhysicalSeconds] plus the grace has passed.
     * Returns `true` if confirmed by the printer fence.
     */
    suspend fun awaitSmartDrain(
        targetDrainSeconds: Int,
        isFenceConfirmed: () -> Boolean,
        isFlowPaused: () -> Boolean,
        skipSignal: CompletableDeferred<Unit>? = null,
        tailGraceSeconds: Int = FENCE_TAIL_GRACE_SEC,
        minPhysicalSeconds: Int = 0,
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
                val waited = targetDrainSeconds - remaining
                val stillPrinting = (minPhysicalSeconds - waited).coerceAtLeast(0)
                val clamped = minOf(remaining, stillPrinting + safeGrace)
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

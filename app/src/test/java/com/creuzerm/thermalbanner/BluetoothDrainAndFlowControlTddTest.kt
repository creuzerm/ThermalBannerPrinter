package com.creuzerm.thermalbanner

import com.creuzerm.thermalbanner.bluetooth.BluetoothDrainPolicy
import com.creuzerm.thermalbanner.bluetooth.DrainStatusUpdate
import com.creuzerm.thermalbanner.bluetooth.PrintPaceMeter
import com.creuzerm.thermalbanner.data.SavedPrinterProfile
import com.creuzerm.thermalbanner.protocol.CatBleProtocolDriver
import com.creuzerm.thermalbanner.protocol.EscPosRasterDriver
import com.creuzerm.thermalbanner.protocol.FlowControlSignal
import com.creuzerm.thermalbanner.protocol.PhomemoM832Driver
import com.creuzerm.thermalbanner.protocol.ProtocolFamily
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicBoolean

class BluetoothDrainAndFlowControlTddTest {

    @Test
    fun drainPolicy_estimatesLengthAndScalesDynamicallyWithFloorAndCap() {
        // 203 dots at 203 DPI = 25.4 mm + 3 feed units * 3.0 mm = 34.4 mm
        val oneInchMm = BluetoothDrainPolicy.estimatePaperLengthMm(totalDotLines = 203, dpi = 203, feedUnits = 3)
        assertEquals(34.4f, oneInchMm, 0.05f)
        assertEquals(0f, BluetoothDrainPolicy.estimatePaperLengthMm(totalDotLines = 0, dpi = 203, feedUnits = 0), 0.001f)

        // Short label stays at base drain floor
        val shortPlan = BluetoothDrainPolicy.computeDrainPlan(
            baseDrainSeconds = 30,
            autoDynamicDrain = true,
            paperLengthMm = 50f,
            estimatedSpeedMmPerSec = 15,
            elapsedStreamMs = 1_000L
        )
        assertEquals(30, shortPlan.targetDrainSeconds)
        assertFalse(shortPlan.usedDynamicEstimate)

        // Long banner scales well past legacy 60s cap (1500mm / 15mm/s = 100s - 10s elapsed + 20s margin = 110s)
        val longPlan = BluetoothDrainPolicy.computeDrainPlan(
            baseDrainSeconds = 30,
            autoDynamicDrain = true,
            paperLengthMm = 1500f,
            estimatedSpeedMmPerSec = 15,
            elapsedStreamMs = 10_000L
        )
        assertEquals(100, longPlan.expectedPhysicalSeconds)
        assertEquals(10, longPlan.elapsedStreamSeconds)
        assertEquals(110, longPlan.targetDrainSeconds)
        assertTrue(longPlan.usedDynamicEstimate)

        // Huge banner caps at MAX_DYNAMIC_DRAIN_SEC (600s)
        val hugePlan = BluetoothDrainPolicy.computeDrainPlan(
            baseDrainSeconds = 30,
            autoDynamicDrain = true,
            paperLengthMm = 15_000f,
            estimatedSpeedMmPerSec = 5,
            elapsedStreamMs = 0L
        )
        assertEquals(BluetoothDrainPolicy.MAX_DYNAMIC_DRAIN_SEC, hugePlan.targetDrainSeconds)
        assertTrue(hugePlan.usedDynamicEstimate)

        // Manual mode disables dynamic scaling and clamps base to 180s
        val manualPlan = BluetoothDrainPolicy.computeDrainPlan(
            baseDrainSeconds = 250,
            autoDynamicDrain = false,
            paperLengthMm = 5000f,
            estimatedSpeedMmPerSec = 10,
            elapsedStreamMs = 0L
        )
        assertEquals(BluetoothDrainPolicy.MAX_MANUAL_DRAIN_SEC, manualPlan.targetDrainSeconds)
        assertFalse(manualPlan.usedDynamicEstimate)

        // Persistent idle hold uses max of idle minutes and dynamic drain target
        assertEquals(180, BluetoothDrainPolicy.computePersistentIdleHoldSec(idleDisconnectMinutes = 3, drainPlan = longPlan))
        assertEquals(600, BluetoothDrainPolicy.computePersistentIdleHoldSec(idleDisconnectMinutes = 2, drainPlan = hugePlan))
    }

    /**
     * Sends a print to a pretend printer that fills its buffer, then takes more only once it is nearly empty.
     * Returns the plan, and how long the printer still needs when the last byte has been sent.
     */
    private fun planFor(realMmPerSec: Float, settingMmPerSec: Int, lengthMm: Float = 1000f): Pair<Int, Float> {
        val totalBytes = 384_000L
        val bytesPerMs = realMmPerSec / lengthMm * totalBytes / 1000f
        val bufferBytes = 100_000L
        val chunk = 512L
        val meter = PrintPaceMeter()
        var nowMs = 0L
        var sent = 0L
        fun waiting() = sent - nowMs * bytesPerMs
        while (sent < totalBytes) {
            val started = nowMs
            if (waiting() + chunk > bufferBytes) while (waiting() > bufferBytes * 0.1f) nowMs += 50L
            nowMs += 4L
            meter.onWrite(sent, started, nowMs)
            sent += chunk
        }
        val plan = BluetoothDrainPolicy.computeDrainPlan(
            baseDrainSeconds = 8, autoDynamicDrain = true, paperLengthMm = lengthMm,
            estimatedSpeedMmPerSec = settingMmPerSec, elapsedStreamMs = nowMs,
            measuredSpeedMmPerSec = meter.measuredSpeedMmPerSec(sent, lengthMm)
        )
        return plan.targetDrainSeconds to waiting() / bytesPerMs / 1000f
    }

    @Test
    fun drainPlan_waitsForAPrinterThatIsSlowerThanItsSetting() {
        // T-41: the printer stalls for many seconds at a time, then still holds a full buffer when sending ends.
        for (real in listOf(7f, 10f, 15f)) {
            val (wait, needed) = planFor(realMmPerSec = real, settingMmPerSec = 15)
            assertTrue("At $real mm/s: waits $wait s, printer needs $needed s", wait >= needed)
            assertTrue("At $real mm/s: waits $wait s, far beyond the $needed s needed", wait <= needed + 40f)
        }
    }

    @Test
    fun awaitSmartDrain_earlyFenceReplyDoesNotCutOffAPrintStillRunning() = runBlocking {
        // T-41: the printer says "done" when it has read the data, with 12 s of paper still to go.
        val ticks = mutableListOf<DrainStatusUpdate>()
        val confirmed = BluetoothDrainPolicy.awaitSmartDrain(
            targetDrainSeconds = 30,
            isFenceConfirmed = { ticks.size >= 3 },
            isFlowPaused = { false },
            tailGraceSeconds = 2,
            minPhysicalSeconds = 12,
            tickMs = 1L,
            onTick = { ticks.add(it) }
        )
        assertTrue(confirmed)
        assertEquals("12 s of printing plus 2 s grace, not 3 + 2", 14, ticks.size)

        val plan = BluetoothDrainPolicy.computeDrainPlan(30, true, 1500f, 15, 40_000L)
        assertEquals(60, plan.remainingPhysicalSeconds)
        val byHand = BluetoothDrainPolicy.computeDrainPlan(30, false, 1500f, 15, 40_000L)
        assertEquals(0, byHand.remainingPhysicalSeconds)
    }

    @Test
    fun paceMeter_needsTwoRealStallsAndNeverShortensTheWait() {
        val meter = PrintPaceMeter()
        assertNull(meter.measuredSpeedMmPerSec(1000L, 100f))
        meter.onWrite(100L, 0L, 1_000L) // too short to be a full buffer
        meter.onWrite(200L, 2_000L, 12_000L)
        assertNull("One stall gives no speed", meter.measuredSpeedMmPerSec(1000L, 100f))
        meter.onWrite(700L, 12_000L, 22_000L)
        // 500 of 1000 bytes = 50 mm in 10 s
        assertEquals(5f, meter.measuredSpeedMmPerSec(1000L, 100f)!!, 0.01f)

        fun wait(measured: Float?) = BluetoothDrainPolicy.computeDrainPlan(8, true, 1500f, 15, 0L, measured).targetDrainSeconds
        assertEquals("A faster reading is ignored", wait(null), wait(60f))
        assertTrue(wait(10f) > wait(null))
    }

    @Test
    fun awaitSmartDrain_handlesFencePauseSkipAndSilentCountdown() = runBlocking {
        // 1. Fence confirmation clamps remaining wait to tailGraceSeconds
        val fenceTicks = mutableListOf<DrainStatusUpdate>()
        val fenceLogs = mutableListOf<String>()
        val confirmed = BluetoothDrainPolicy.awaitSmartDrain(
            targetDrainSeconds = 20,
            isFenceConfirmed = { true },
            isFlowPaused = { false },
            tailGraceSeconds = 2,
            tickMs = 5L,
            onTick = { fenceTicks.add(it) },
            onLog = { fenceLogs.add(it) }
        )
        assertTrue(confirmed)
        assertEquals(2, fenceTicks.size)
        assertTrue(fenceTicks.all { it.confirmedByPrinter })
        assertTrue(fenceLogs.any { it.contains("confirmed") })

        // 2. Flow pause holds off early fence exit until pause clears
        val paused = AtomicBoolean(true)
        val pauseTicks = mutableListOf<DrainStatusUpdate>()
        val confirmedAfterUnpause = BluetoothDrainPolicy.awaitSmartDrain(
            targetDrainSeconds = 10,
            isFenceConfirmed = { true },
            isFlowPaused = { paused.get() },
            tailGraceSeconds = 1,
            tickMs = 5L,
            onTick = { update ->
                pauseTicks.add(update)
                if (pauseTicks.size == 2) paused.set(false)
            }
        )
        assertTrue(confirmedAfterUnpause)
        assertFalse(pauseTicks[0].confirmedByPrinter)
        assertFalse(pauseTicks[1].confirmedByPrinter)
        assertTrue(pauseTicks[2].confirmedByPrinter)
        assertEquals(3, pauseTicks.size)

        // 3. Skip signal ("Finish Now") exits immediately
        val skip = CompletableDeferred<Unit>()
        val skipTicks = mutableListOf<DrainStatusUpdate>()
        val skipJob = async {
            BluetoothDrainPolicy.awaitSmartDrain(
                targetDrainSeconds = 50,
                isFenceConfirmed = { false },
                isFlowPaused = { false },
                skipSignal = skip,
                tickMs = 500L,
                onTick = { skipTicks.add(it) }
            )
        }
        delay(20L)
        skip.complete(Unit)
        assertFalse(skipJob.await())
        assertEquals(1, skipTicks.size)

        // 4. Silent firmware counts down full targetDrainSeconds
        val silentTicks = mutableListOf<DrainStatusUpdate>()
        val silentResult = BluetoothDrainPolicy.awaitSmartDrain(
            targetDrainSeconds = 4,
            isFenceConfirmed = { false },
            isFlowPaused = { false },
            tickMs = 5L,
            onTick = { silentTicks.add(it) }
        )
        assertFalse(silentResult)
        assertEquals(listOf(4, 3, 2, 1), silentTicks.map { it.remainingSec })
    }

    @Test
    fun catBleProtocolDriver_parsesAeFlowControlAndA3FenceReplies() {
        val pauseFrame = byteArrayOf(0x51, 0x78, 0xAE.toByte(), 0x01, 0x01, 0x00, 0x10, 0x70, 0xFF.toByte())
        val resumeFrame = byteArrayOf(0x51, 0x78, 0xAE.toByte(), 0x01, 0x01, 0x00, 0x00, 0x00, 0xFF.toByte())

        assertEquals(FlowControlSignal.PAUSE, CatBleProtocolDriver.parseFlowControlSignal(pauseFrame))
        assertEquals(FlowControlSignal.RESUME, CatBleProtocolDriver.parseFlowControlSignal(resumeFrame))
        // Concatenated frames return the latest signal
        assertEquals(FlowControlSignal.RESUME, CatBleProtocolDriver.parseFlowControlSignal(pauseFrame + resumeFrame))
        assertEquals(FlowControlSignal.PAUSE, CatBleProtocolDriver.parseFlowControlSignal(resumeFrame + pauseFrame))
        // Malformed / noise returns null
        assertNull(CatBleProtocolDriver.parseFlowControlSignal(byteArrayOf(0x51, 0x78, 0xAE.toByte())))
        assertNull(CatBleProtocolDriver.parseFlowControlSignal(byteArrayOf(0x51, 0x78, 0xAE.toByte(), 0x01, 0x01, 0x00, 0x10, 0x70, 0x00)))
        assertNull(CatBleProtocolDriver.parseFlowControlSignal(byteArrayOf(0x00, 0x01, 0x02)))

        // Fence query & replies (accepting both 0x00 and 0x01 direction bytes, even after 0xAE)
        assertArrayEquals(
            CatBleProtocolDriver.buildStatusQuerySequence(),
            CatBleProtocolDriver.buildCompletionFenceSequence()
        )
        val a3Dir0 = CatBleProtocolDriver.buildPacket(0xA3, byteArrayOf(0x00))
        val a3Dir1 = a3Dir0.copyOf().also { it[3] = 0x01 }
        assertTrue(CatBleProtocolDriver.isCompletionFenceReply(a3Dir0))
        assertTrue(CatBleProtocolDriver.isCompletionFenceReply(a3Dir1))
        assertTrue(CatBleProtocolDriver.isCompletionFenceReply(pauseFrame + a3Dir1))
        assertFalse(CatBleProtocolDriver.isCompletionFenceReply(pauseFrame))
        assertFalse(CatBleProtocolDriver.isCompletionFenceReply(byteArrayOf(0x51, 0x78, 0xA3.toByte(), 0x01, 0x01, 0x00, 0x00, 0x00, 0x00)))
    }

    @Test
    fun escPosAndM832Drivers_buildAndDetectCompletionFences() {
        assertArrayEquals(
            byteArrayOf(0x1D, 0x72, 0x01),
            EscPosRasterDriver.buildCompletionFenceSequence()
        )
        assertTrue(EscPosRasterDriver.isCompletionFenceReply(byteArrayOf(0x00)))
        assertTrue(EscPosRasterDriver.isCompletionFenceReply(byteArrayOf(0x0C)))
        assertTrue(EscPosRasterDriver.isCompletionFenceReply(byteArrayOf(0x12)))
        assertTrue(EscPosRasterDriver.isCompletionFenceReply(byteArrayOf(0x72)))
        assertFalse(EscPosRasterDriver.isCompletionFenceReply(ByteArray(0)))
        assertFalse(EscPosRasterDriver.isCompletionFenceReply(byteArrayOf(0xFF.toByte())))

        assertArrayEquals(
            byteArrayOf(0x1F, 0x11, 0x11),
            PhomemoM832Driver.buildCompletionFenceSequence()
        )
        assertTrue(PhomemoM832Driver.isCompletionFenceReply(byteArrayOf(0x1A, 0x05, 0x88.toByte())))
        assertTrue(PhomemoM832Driver.isCompletionFenceReply(byteArrayOf(0x1A, 0x04, 0x50)))
        assertFalse(PhomemoM832Driver.isCompletionFenceReply(ByteArray(0)))
        assertFalse(PhomemoM832Driver.isCompletionFenceReply(byteArrayOf(0x00, 0x01, 0x02)))
    }

    @Test
    fun savedPrinterProfile_persistsNewDrainFieldsAndHandlesLegacyJson() {
        val profile = SavedPrinterProfile(
            id = "p_dyn",
            name = "Banner Printer",
            protocolFamily = ProtocolFamily.CAT_BLE_5178,
            disconnectTimeoutSec = 120,
            autoDynamicDrain = false,
            estimatedSpeedMmPerSec = 22,
            keepConnected = true,
            idleDisconnectMinutes = 7
        )
        val roundTripped = SavedPrinterProfile.listFromJson(SavedPrinterProfile.listToJson(listOf(profile))).single()
        assertEquals(120, roundTripped.disconnectTimeoutSec)
        assertFalse(roundTripped.autoDynamicDrain)
        assertEquals(22, roundTripped.estimatedSpeedMmPerSec)
        assertTrue(roundTripped.keepConnected)
        assertEquals(7, roundTripped.idleDisconnectMinutes)

        // Legacy JSON missing new keys defaults safely
        val legacyJson = JSONArray().put(
            JSONObject().apply {
                put("id", "p_legacy")
                put("name", "Legacy Printer")
                put("protocolFamily", ProtocolFamily.ESC_POS_RASTER.name)
                put("disconnectTimeoutSec", 30)
            }
        ).toString()
        val legacy = SavedPrinterProfile.listFromJson(legacyJson).single()
        assertEquals(30, legacy.disconnectTimeoutSec)
        assertTrue(legacy.autoDynamicDrain)
        assertEquals(ProtocolFamily.ESC_POS_RASTER.defaultEstimatedSpeedMmPerSec, legacy.estimatedSpeedMmPerSec)
        assertFalse(legacy.keepConnected)
        assertEquals(3, legacy.idleDisconnectMinutes)
    }
}

package com.creuzerm.thermalbanner

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.creuzerm.thermalbanner.data.CropPreset
import com.creuzerm.thermalbanner.render.SystemPrintLengthMode
import com.creuzerm.thermalbanner.printservice.StagedPrintJob
import com.creuzerm.thermalbanner.printservice.ThermalPrintJobBridge
import com.creuzerm.thermalbanner.render.ImageBannerSource
import com.creuzerm.thermalbanner.ui.MainViewModel
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

/** T-40: a banner fills the roll instead of printing the white space around it. */
@RunWith(AndroidJUnit4::class)
class BannerAutoTrimTest {

    @get:Rule
    val tempDir = TemporaryFolder()

    private val app = ApplicationProvider.getApplicationContext<Application>()

    @After
    fun clearStagedJob() = ThermalPrintJobBridge.completeCurrentJob()

    @Test
    fun autoTrim_onAPicture_leavesNoWhiteAroundANarrowStrip() = runBlocking {
        // A narrow strip in the middle of a big white page, like a roll-sized print shrunk onto Letter.
        val page = Bitmap.createBitmap(850, 1100, Bitmap.Config.ARGB_8888)
        Canvas(page).apply {
            drawColor(Color.WHITE)
            drawRect(395f, 50f, 455f, 1050f, Paint().apply { color = Color.BLACK })
        }
        val file = tempDir.newFile("page.png")
        file.outputStream().use { page.compress(Bitmap.CompressFormat.PNG, 100, it) }

        ImageBannerSource.fromUri(
            resolver = app.contentResolver, uri = Uri.fromFile(file), widthDots = 384,
            autoRotateLandscape = false, dpi = 203, cropPreset = CropPreset.AUTO_SMART
        ).use { source ->
            // 60 x 1000 of ink across a 384-dot roll.
            assertEquals(6400f, source.totalHeightDots.toFloat(), 110f)
            val band = Bitmap.createBitmap(384, 64, Bitmap.Config.ARGB_8888)
            source.renderBand(3000, 64, band)
            assertEquals("Ink reaches the left edge", Color.BLACK, band.getPixel(3, 32))
            assertEquals("Ink reaches the right edge", Color.BLACK, band.getPixel(380, 32))
        }
    }

    @Test
    fun onePageAndroidPrintBanner_startsTrimmed() {
        val vm = MainViewModel(app)
        fun stage(id: String, size: String, pages: Int): CropPreset {
            ThermalPrintJobBridge.publish(
                StagedPrintJob(
                    jobId = id, label = "Cards", pdfFile = File(app.cacheDir, "$id.pdf"), targetProfileId = null,
                    fallbackMac = null, fallbackUsbDeviceId = null, mediaSizeId = size, copies = 1,
                    createdAtMs = 0L, pageCount = pages
                )
            )
            vm.syncStagedPrintJob()
            return vm.uiState.value.mediaState.cropPreset
        }
        assertEquals(CropPreset.AUTO_SMART, stage("a", "STD_LETTER", 1))
        assertEquals("Several pages keep their layout", CropPreset.FULL_PAGE, stage("b", "STD_LETTER", 3))
        assertEquals(CropPreset.AUTO_SMART, stage("c", "BANNER_10FT", 1))

        vm.setSystemPrintLengthMode(SystemPrintLengthMode.PICKED_LENGTH)
        assertEquals("An exact length is for the whole page", CropPreset.FULL_PAGE, vm.uiState.value.mediaState.cropPreset)
        vm.setSystemPrintLengthMode(SystemPrintLengthMode.KEEP_SHAPE)
        assertEquals(CropPreset.AUTO_SMART, vm.uiState.value.mediaState.cropPreset)
    }
}

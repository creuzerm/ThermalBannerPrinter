package com.creuzerm.thermalbanner

import android.Manifest
import android.app.Application
import android.bluetooth.BluetoothManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.creuzerm.thermalbanner.bluetooth.BtDeviceItem
import com.creuzerm.thermalbanner.printservice.StagedPrintJob
import com.creuzerm.thermalbanner.printservice.ThermalPrintJobBridge
import com.creuzerm.thermalbanner.protocol.ProtocolFamily
import com.creuzerm.thermalbanner.render.SystemPrintLengthMode
import com.creuzerm.thermalbanner.ui.MainViewModel
import com.creuzerm.thermalbanner.ui.ThermalBannerApp
import java.io.File
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

/** Drives the real screens the way a person would. */
@RunWith(AndroidJUnit4::class)
class EasyModeUiTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @get:Rule
    val tempDir = TemporaryFolder()

    private lateinit var vm: MainViewModel
    private var btPermissionRequests = 0
    private var btTurnOnRequests = 0

    /** Wording nobody should meet without asking for Advanced Mode. */
    private val technical = Regex(
        "0x[0-9A-F]{2}|\\b1F 11\\b|\\b51 78\\b|ESC/POS|GS v|\\bDPI\\b|\\bKB\\b|\\bMB\\b|\\bdrain\\b|\\bUUID\\b|1-bit|dither|luma|\\bMSB\\b|" +
            "([0-9A-F]{2}:){5}[0-9A-F]{2}",
        RegexOption.IGNORE_CASE
    )

    @Before
    fun setUp() {
        btPermissionRequests = 0
        btTurnOnRequests = 0
        vm = MainViewModel(ApplicationProvider.getApplicationContext<Application>())
        compose.setContent {
            ThermalBannerApp(
                viewModel = vm, onRequestBtPermissions = { btPermissionRequests++ },
                onTurnOnBluetooth = { btTurnOnRequests++ }, onPickImage = {}, onPickPdf = {},
                onPickLocalIcon = {}, onPickPluginIcon = { _, _ -> }
            )
        }
    }

    private fun openTab(name: String) {
        compose.onNode(hasText(name) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).performClick()
        compose.waitForIdle()
    }

    private fun visibleText(): List<String> =
        compose.onAllNodes(SemanticsMatcher("any") { true }, useUnmergedTree = true)
            .fetchSemanticsNodes()
            .flatMap { node ->
                node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } +
                    node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
            }

    /** Saves a picture to build/ui-screenshots so a reviewer can look at each screen. */
    private fun screenshot(name: String) = compose.runOnIdle {
        val view = compose.activity.window.decorView
        val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bmp))
        val dir = File("build/ui-screenshots").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun loadPicture() {
        val bmp = Bitmap.createBitmap(200, 80, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.LTGRAY) }
        val file = tempDir.newFile("kite.png")
        file.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        compose.runOnIdle { vm.setMediaUri(Uri.fromFile(file), "image/png", "kite.png") }
        compose.waitUntil(15_000) {
            ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS)
            vm.uiState.value.mediaState.previewBitmap != null
        }
    }

    private fun addPrinter() = compose.runOnIdle {
        vm.addOrSelectBluetoothDevice(BtDeviceItem("Kitchen printer", "00:11:22:33:44:55", true, ProtocolFamily.ESC_POS_RASTER))
    }

    @Test
    fun easyMode_hasFourPlainTabsAndNoTechnicalWords() {
        addPrinter()
        loadPicture()
        compose.onAllNodesWithText("Driver").assertCountEquals(0)
        for (tab in listOf("Banner", "Pictures", "Labels", "Printer")) {
            openTab(tab)
            while (compose.onAllNodesWithText("More", substring = true).fetchSemanticsNodes().isNotEmpty()) {
                val more = compose.onAllNodes(hasText("More options") or hasText("More printer options") or hasText("Add icons and stickers") or hasText("Add stickers"))
                if (more.fetchSemanticsNodes().isEmpty()) break
                more[0].performScrollTo().performClick()
                compose.waitForIdle()
            }
            val found = visibleText().mapNotNull { technical.find(it)?.let { m -> "'${m.value}' in \"$it\"" } }
            assertEquals("Technical wording on $tab", emptyList<String>(), found)
        }
    }

    @Test
    fun printButton_isAlwaysOnScreenWithoutScrolling() {
        addPrinter()
        openTab("Banner")
        compose.onNodeWithText("Print banner", substring = true).assertIsDisplayed()
        openTab("Pictures")
        compose.onNodeWithText("Choose something to print").assertIsDisplayed().assertIsNotEnabled()
        openTab("Labels")
        compose.onNodeWithText("Print 1 label").assertIsDisplayed()
    }

    @Test
    fun bannerText_goesUpToFourStripsAndSaysHowMuchPaper() {
        addPrinter()
        openTab("Banner")
        compose.onNodeWithText("4× (", substring = true).performScrollTo().performClick()
        compose.waitUntil(15_000) {
            ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS)
            vm.uiState.value.textState.lengthFeet > 0f
        }
        compose.onNodeWithText("Print All 4 Strips").assertExists()
        compose.onNodeWithText("Strip 4").assertExists()
        compose.onNodeWithText("ft of paper in all", substring = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("ft each, 4 strips", substring = true).assertIsDisplayed()
        compose.runOnIdle { assertEquals(4, vm.uiState.value.textState.config.verticalTiles) }
        screenshot("phone-banner-4x")
    }

    @Test
    fun withoutAPrinter_theMainButtonTakesYouToThePrinterTab() {
        compose.onNodeWithText("Choose a printer first").assertIsDisplayed().performClick()
        compose.onNodeWithText("Look for printers").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun questionMark_explainsInPlainWordsAndTeachesTheRealTerm() {
        compose.onAllNodesWithText("Words to know").assertCountEquals(0)
        compose.onNodeWithContentDescription("Help for How tall?").performScrollTo().performClick()
        compose.waitForIdle()
        // No scrolling here: tapping ? must bring the whole answer into view by itself.
        compose.onNodeWithText("prints extra strips", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Words to know").assertIsDisplayed()
        compose.onNodeWithText("Tiling: ", substring = true).assertIsDisplayed()
        compose.onAllNodesWithText("Technical name", substring = true).assertCountEquals(0)
        screenshot("help-open")
    }

    @Test
    fun advancedMode_addsTheDriverTabAndLeavingItReturnsToPrinter() {
        compose.onNodeWithContentDescription("Feature Help & App Guide").performClick()
        compose.onNodeWithText("Advanced Mode").performClick()
        openTab("Driver")
        compose.onNodeWithText("Bluetooth Pacing Delay", substring = true).performScrollTo().assertIsDisplayed()
        compose.runOnIdle { vm.setAdvancedMode(false) }
        compose.onAllNodesWithText("Driver").assertCountEquals(0)
        compose.onNodeWithText("Look for printers").assertExists()
    }

    @Test
    fun wordList_opensFromTheHelpMenu() {
        compose.onNodeWithContentDescription("Feature Help & App Guide").performClick()
        compose.onNodeWithText("Printing words, explained").performClick()
        compose.onNodeWithText("Dithering: ", substring = true).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun removingAPrinter_asksFirst() {
        addPrinter()
        openTab("Printer")
        compose.onNodeWithContentDescription("Remove Kitchen printer").performScrollTo().performClick()
        compose.onNodeWithText("Keep it").performClick()
        assertEquals(1, vm.uiState.value.settings.savedPrinters.size)
        compose.onNodeWithContentDescription("Remove Kitchen printer").performClick()
        compose.onNodeWithText("Remove").performClick()
        compose.runOnIdle { assertNull(vm.uiState.value.settings.activePrinter) }
    }

    @Test
    fun addingByType_usesAFriendlyName() {
        openTab("Printer")
        compose.onNodeWithText("More printer options").performScrollTo().performClick()
        compose.onNodeWithText("Pocket printer, type B").performScrollTo().performClick()
        compose.runOnIdle { assertEquals("Pocket printer, type B", vm.uiState.value.settings.activePrinter!!.name) }
    }

    @Test
    fun aStickerSizeIsAlwaysHighlightedOnSmallPrinters() {
        addPrinter()
        openTab("Labels")
        compose.onNodeWithText("Pocket Strip", substring = true).assertIsSelected()
    }

    @Test
    fun aLoadedPicture_showsOneSetOfFixesAndAReadyPrintButton() {
        addPrinter()
        loadPicture()
        openTab("Pictures")
        compose.onNodeWithText("Print banner", substring = true).assertIsDisplayed().assertIsEnabled()
        compose.onNodeWithText("More options").performScrollTo().performClick()
        compose.onAllNodesWithText("Clean background").assertCountEquals(1)
        compose.onAllNodesWithText("Fix faded picture").assertCountEquals(1)
        compose.onNodeWithText("Clean background").performScrollTo().performClick()
        compose.runOnIdle { assertTrue(vm.uiState.value.mediaState.adjustments.isRemoveBackgroundEnabled) }
        compose.onNodeWithText("Stickers").performScrollTo().performClick()
        compose.onNodeWithText("Print 1 label").assertIsDisplayed()
        screenshot("phone-picture-loaded")
    }

    @Test
    fun advancedMode_stillShowsEveryTechnicalControl() {
        addPrinter()
        loadPicture()
        compose.runOnIdle { vm.setAdvancedMode(true) }
        openTab("Pictures")
        for (text in listOf("Content Scale", "Dither Threshold", "Proportional Aspect Length", "Sticker Overlays")) {
            compose.onAllNodesWithText(text, substring = true)[0].performScrollTo().assertIsDisplayed()
        }
        openTab("Printer")
        for (text in listOf("Protocol Family", "Transport Mode", "Bitmap Bit Order", "Diagnostic Log")) {
            compose.onAllNodesWithText(text, substring = true)[0].performScrollTo().assertIsDisplayed()
        }
        openTab("Driver")
        for (text in listOf("Dither Mode", "Transfer Block Mode", "Thermal Cooldown Pause", "Minimum Disconnect")) {
            compose.onAllNodesWithText(text, substring = true)[0].performScrollTo().assertIsDisplayed()
        }
    }

    @Test
    fun dismissedErrorBanner_reappearsWhenPrintFailsAgain() {
        addPrinter()
        openTab("Banner")
        compose.onNodeWithText("Print banner", substring = true).performClick()
        compose.onNodeWithText("The app needs your OK to use Bluetooth", substring = true).assertIsDisplayed()
        compose.onNodeWithContentDescription("Hide this message").performClick()
        compose.onAllNodesWithText("The app needs your OK to use Bluetooth", substring = true).assertCountEquals(0)
        compose.onNodeWithText("Print banner", substring = true).performClick()
        compose.onNodeWithText("The app needs your OK to use Bluetooth", substring = true).assertIsDisplayed()
    }

    @Test
    fun picturesTab_hidesEmptyMoreOptionsOnSmallPrinterWithoutMedia() {
        addPrinter()
        openTab("Pictures")
        compose.onNodeWithText("Stickers").performScrollTo().performClick()
        compose.onAllNodesWithText("More options").assertCountEquals(0)
    }

    @Test
    fun easyPrinterTab_lookForPrintersRequestsPermissionWhenMissing() {
        openTab("Printer")
        compose.onNodeWithText("Look for printers").performScrollTo().performClick()
        assertEquals(1, btPermissionRequests)
    }

    @Test
    fun bluetoothOff_offersOneTurnOnButton_inBothModes() {
        // TODO T-18: the message used to send people to Android's settings on their own.
        val app = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(app).grantPermissions(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN)
        shadowOf(app.getSystemService(BluetoothManager::class.java).adapter).setEnabled(false)
        addPrinter()
        openTab("Banner")
        compose.onNodeWithText("Print banner", substring = true).performClick()
        compose.onNodeWithText("Bluetooth is off", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Turn on").assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(1, btTurnOnRequests) }
        screenshot("phone-bluetooth-off")

        // The Printer tab has its own button, but never two on one screen.
        openTab("Printer")
        compose.onAllNodesWithText("Turn on Bluetooth").assertCountEquals(0)
        compose.onNodeWithContentDescription("Hide this message").performClick()
        compose.onNodeWithText("Turn on Bluetooth").performScrollTo().performClick()
        compose.runOnIdle {
            assertEquals(2, btTurnOnRequests)
            vm.setAdvancedMode(true)
        }
        compose.onNodeWithText("Turn on Bluetooth").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(3, btTurnOnRequests) }
    }

    @Test
    fun aBrokenPicture_isExplainedPlainlyAndInDetailOnlyInAdvancedMode() {
        val file = tempDir.newFile("broken.png").apply { writeText("not a picture") }
        compose.runOnIdle { vm.setMediaUri(Uri.fromFile(file), "image/png", "broken.png") }
        compose.waitUntil(15_000) {
            ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS)
            vm.uiState.value.mediaState.error != null
        }
        openTab("Pictures")
        compose.onNodeWithText("could not be opened", substring = true).assertExists()
        compose.onAllNodesWithText("Unable to open image URI", substring = true).assertCountEquals(0)
        compose.runOnIdle { vm.setAdvancedMode(true) }
        compose.onNodeWithText("Unable to open image URI", substring = true).assertExists()
        compose.runOnIdle { assertTrue(vm.uiState.value.logs.any { "Unable to open image URI" in it }) }
    }

    @Test
    fun aBannerFromAnotherApp_saysWhichLengthItWillUse() {
        addPrinter()
        val job = StagedPrintJob(
            jobId = "ui-length", label = "Flyer", pdfFile = File(tempDir.root, "flyer.pdf"), targetProfileId = null,
            fallbackMac = null, fallbackUsbDeviceId = null, mediaSizeId = "BANNER_3FT", copies = 1,
            createdAtMs = 0L, pageCount = 1
        )
        try {
            compose.runOnIdle {
                ThermalPrintJobBridge.publish(job)
                vm.syncStagedPrintJob()
                vm.updateMediaOptions { it.copy(lengthFeet = 2f) }
            }
            compose.onNodeWithText("You picked 3.0 ft, but this will print 2.0 ft long", substring = true).assertIsDisplayed()
            screenshot("phone-print-length")
            compose.onNodeWithText("Make it 3.0 ft").performScrollTo().performClick()
            compose.onNodeWithText("This will print 3.0 ft long", substring = true).assertIsDisplayed()
            compose.runOnIdle { assertFalse(vm.uiState.value.mediaState.autoLength) }
            compose.onNodeWithText("Keep its real shape").performScrollTo().performClick()
            compose.runOnIdle { assertTrue(vm.uiState.value.mediaState.autoLength) }
        } finally {
            ThermalPrintJobBridge.completeCurrentJob()
        }
    }

    @Test
    fun thePrintLengthSetting_isOnThePrinterTabAndTheDriverTab() {
        openTab("Printer")
        compose.onNodeWithText("Keep the page's shape").performScrollTo().assertIsSelected()
        compose.onNodeWithText("Use the length I picked").performScrollTo().performClick()
        compose.runOnIdle {
            assertEquals(SystemPrintLengthMode.PICKED_LENGTH, vm.uiState.value.settings.systemPrintLengthMode)
            vm.setAdvancedMode(true)
        }
        openTab("Driver")
        compose.onNodeWithText("Use the length I picked").performScrollTo().assertIsSelected()
    }

    @Test
    fun screenshots_phone() = shootAll("phone")

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land-mdpi")
    fun screenshots_tablet() {
        shootAll("tablet")
    }

    private fun shootAll(prefix: String) {
        addPrinter()
        val start = System.currentTimeMillis()
        compose.waitUntil(20_000) {
            ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS)
            val state = vm.uiState.value
            state.textState.lengthFeet > 0f && state.labelMakerState.previewBitmap != null ||
                System.currentTimeMillis() - start > 15_000
        }
        for (tab in listOf("Banner", "Pictures", "Labels", "Printer")) {
            openTab(tab)
            screenshot("$prefix-${tab.lowercase()}")
        }
    }
}

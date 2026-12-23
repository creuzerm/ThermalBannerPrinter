package com.creuzerm.thermalbanner

import android.app.Application
import android.content.Context
import android.content.pm.ApplicationInfo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.creuzerm.thermalbanner.data.PrintHistoryEntry
import com.creuzerm.thermalbanner.data.PrintHistoryStore
import com.creuzerm.thermalbanner.data.PrintJobKind
import com.creuzerm.thermalbanner.render.LabelTemplate
import com.creuzerm.thermalbanner.ui.MainViewModel
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.xmlpull.v1.XmlPullParser

/** A Wi-Fi password may be printed, but must never be stored or backed up. */
@RunWith(AndroidJUnit4::class)
class WifiPasswordPrivacyTest {

    private val app: Application = ApplicationProvider.getApplicationContext()
    private val secret = "test-secret-123"
    private val historyPrefs get() = app.getSharedPreferences("thermal_print_history", Context.MODE_PRIVATE)

    private fun everythingStored(): String =
        listOf("thermal_print_history", "thermal_banner_prefs")
            .joinToString { app.getSharedPreferences(it, Context.MODE_PRIVATE).all.toString() }

    private fun MainViewModel.fillWifiLabel(security: String = "WPA", password: String = secret) = updateLabelMaker {
        it.copy(config = it.config.copy(
            template = LabelTemplate.WIFI_QR, wifiSsid = "Guest", wifiPassword = password, wifiSecurity = security
        ))
    }

    /** What versions up to 2.6.0 wrote. */
    private fun oldEntry(security: String = "WPA") = PrintHistoryEntry(
        "old", 1L, "Wi-Fi QR: Guest", "", PrintJobKind.LABEL_MAKER,
        JSONObject().put("template", "WIFI_QR").put("wifiSsid", "Guest").put("wifiPass", secret).put("wifiSec", security).toString()
    )

    @Test
    fun printingAWifiLabel_neverStoresThePassword() {
        val vm = MainViewModel(app)
        vm.fillWifiLabel()
        vm.printLabelMaker()
        assertEquals(1, vm.uiState.value.history.size)
        assertFalse(vm.uiState.value.history.toString().contains(secret))
        assertFalse(everythingStored().contains(secret))
        assertTrue("the rest of the label is still remembered", everythingStored().contains("Guest"))
    }

    @Test
    fun passwordLeftInTheFormForAnotherLabelType_isNotStoredEither() {
        val vm = MainViewModel(app)
        vm.fillWifiLabel()
        vm.updateLabelMaker { it.copy(config = it.config.copy(template = LabelTemplate.QR_TEXT)) }
        vm.printLabelMaker()
        assertFalse(everythingStored().contains(secret))
    }

    @Test
    fun updatingTheApp_removesPasswordsAlreadyStored() {
        historyPrefs.edit().putString("entries_json", PrintHistoryStore.entriesToJson(listOf(oldEntry()))).commit()
        assertTrue(everythingStored().contains(secret))
        val history = MainViewModel(app).uiState.value.history
        assertEquals("the job itself is kept", "Wi-Fi QR: Guest", history.single().title)
        assertFalse(history.toString().contains(secret))
        assertFalse(everythingStored().contains(secret))
    }

    @Test
    fun historyThatCannotBeRead_isNotLeftBehind() {
        historyPrefs.edit().putString("entries_json", "[{\"broken\": \"$secret\"").commit()
        assertTrue(PrintHistoryStore(app).load().isEmpty())
        assertFalse(everythingStored().contains(secret))
    }

    @Test
    fun reprintingAWifiLabel_asksForThePasswordInsteadOfPrintingABadOne() {
        val vm = MainViewModel(app)
        vm.fillWifiLabel()
        vm.printLabelMaker()
        vm.dismissStatusMessage()
        val nonce = vm.uiState.value.tabRedirectNonce
        vm.reprintHistoryEntry(vm.uiState.value.history.single())

        val state = vm.uiState.value
        assertEquals("Guest", state.labelMakerState.config.wifiSsid)
        assertEquals("", state.labelMakerState.config.wifiPassword)
        assertTrue(state.printStatus.message, state.printStatus.message.contains("Type the Wi-Fi password"))
        assertEquals("opens the Labels tab", 2, state.requestedTab)
        assertTrue(state.tabRedirectNonce > nonce)
        assertEquals("nothing was printed, so nothing new is listed", 1, state.history.size)
    }

    @Test
    fun openWifi_needsNoPassword() {
        val vm = MainViewModel(app)
        vm.fillWifiLabel(security = "NONE", password = "")
        vm.printLabelMaker()
        vm.reprintHistoryEntry(vm.uiState.value.history.single())
        assertFalse(vm.uiState.value.printStatus.message.contains("password"))
        assertEquals(2, vm.uiState.value.history.size)
    }

    @Test
    fun printHistory_isLeftOutOfEveryKindOfBackup() {
        // Android 12+ reads data_extraction_rules; older versions read backup_rules.
        assertEquals(setOf("cloud-backup", "device-transfer"), sectionsExcludingHistory("data_extraction_rules"))
        assertEquals(setOf("full-backup-content"), sectionsExcludingHistory("backup_rules"))
        val flags = app.applicationInfo.flags
        assertTrue("printers should still be backed up", flags and ApplicationInfo.FLAG_ALLOW_BACKUP != 0)
    }

    private fun sectionsExcludingHistory(name: String): Set<String> {
        val id = app.resources.getIdentifier(name, "xml", app.packageName)
        assertTrue("res/xml/$name.xml is missing", id != 0)
        val found = mutableSetOf<String>()
        var section = ""
        app.resources.getXml(id).use { xml ->
            while (xml.next() != XmlPullParser.END_DOCUMENT) {
                if (xml.eventType != XmlPullParser.START_TAG) continue
                if (xml.name != "exclude") section = xml.name
                else if (xml.getAttributeValue(null, "domain") == "sharedpref" &&
                    xml.getAttributeValue(null, "path") == "thermal_print_history.xml"
                ) found += section
            }
        }
        return found
    }
}

package com.creuzerm.thermalbanner

import android.Manifest
import android.app.Activity
import android.app.Application
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.Intent
import android.content.pm.PackageManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

/** The "Turn on Bluetooth" button in the real MainActivity, with Android's answers simulated. */
@RunWith(AndroidJUnit4::class)
class TurnOnBluetoothTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val app: Application = ApplicationProvider.getApplicationContext()
    private val bluetoothPermissions = arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN)

    @Before
    fun setUp() = setBluetoothOn(false)

    private fun setBluetoothOn(on: Boolean) =
        shadowOf(app.getSystemService(BluetoothManager::class.java).adapter).setEnabled(on)

    private fun tapTurnOnBluetooth() {
        compose.onNode(hasText("Printer") and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).performClick()
        compose.onNodeWithText("Turn on Bluetooth").performScrollTo().performClick()
        compose.waitForIdle()
    }

    @Test
    fun theButton_showsAndroidsOwnQuestion_andReportsBothAnswers() {
        shadowOf(app).grantPermissions(*bluetoothPermissions)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            tapTurnOnBluetooth()
            scenario.onActivity { activity ->
                val question = shadowOf(activity).nextStartedActivityForResult.intent
                assertEquals(BluetoothAdapter.ACTION_REQUEST_ENABLE, question.action)
                shadowOf(activity).receiveResult(question, Activity.RESULT_CANCELED, null)
            }
            compose.onNodeWithText("Bluetooth is still off", substring = true).assertExists()

            compose.onNodeWithText("Turn on").performClick()
            compose.waitForIdle()
            scenario.onActivity { activity ->
                val question = shadowOf(activity).nextStartedActivityForResult.intent
                setBluetoothOn(true)
                shadowOf(activity).receiveResult(question, Activity.RESULT_OK, Intent())
            }
            compose.onNodeWithText("Bluetooth is on. You can print now.").assertExists()
        }
    }

    @Test
    fun withoutThePermission_theAppAsksForThatFirst() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            tapTurnOnBluetooth()
            scenario.onActivity { activity ->
                assertNull("Android refuses the question without the permission", shadowOf(activity).nextStartedActivityForResult)
                answerPermission(activity, PackageManager.PERMISSION_DENIED)
                assertNull(shadowOf(activity).nextStartedActivityForResult)
            }
            compose.onNodeWithText("The app needs your OK to use Bluetooth", substring = true).assertExists()

            compose.onNodeWithText("Turn on Bluetooth").performScrollTo().performClick()
            compose.waitForIdle()
            scenario.onActivity { activity ->
                shadowOf(app).grantPermissions(*bluetoothPermissions)
                answerPermission(activity, PackageManager.PERMISSION_GRANTED)
                val question = shadowOf(activity).nextStartedActivityForResult
                assertNotNull("The tap should carry on once the permission is given", question)
                assertEquals(BluetoothAdapter.ACTION_REQUEST_ENABLE, question.intent.action)
            }
        }
    }

    private fun answerPermission(activity: MainActivity, answer: Int) {
        val request = shadowOf(activity).lastRequestedPermission
        activity.onRequestPermissionsResult(
            request.requestCode, request.requestedPermissions, IntArray(request.requestedPermissions.size) { answer }
        )
    }
}

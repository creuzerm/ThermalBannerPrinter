package com.creuzerm.thermalbanner

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

/** Starts the real MainActivity the way Android's Share sheet does. */
@RunWith(AndroidJUnit4::class)
class ShareIntoAppTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    @get:Rule
    val tempDir = TemporaryFolder()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun share(type: String) = Intent(context, MainActivity::class.java).setAction(Intent.ACTION_SEND).setType(type)

    private fun assertTabOpen(name: String) =
        compose.onNode(hasText(name) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).assertIsSelected()

    @Test
    fun sharedText_landsInTheMessageBox() {
        ActivityScenario.launch<MainActivity>(share("text/plain").putExtra(Intent.EXTRA_TEXT, "Go team!")).use {
            assertTabOpen("Banner")
            compose.onNodeWithText("Go team!").assertExists()
        }
    }

    @Test
    fun sharedPicture_opensThePicturesTab() {
        val shared = Uri.parse("content://com.example.gallery/images/42")
        ActivityScenario.launch<MainActivity>(share("image/png").putExtra(Intent.EXTRA_STREAM, shared)).use {
            assertTabOpen("Pictures")
        }
    }

    @Test
    fun sharedFileLink_isRefused_soOtherAppsCannotReachPrivateFiles() {
        // A file:// link could point into this app's own private storage.
        val file = tempDir.newFile("shared.png").apply { writeBytes(ByteArray(8)) }
        ActivityScenario.launch<MainActivity>(share("image/png").putExtra(Intent.EXTRA_STREAM, Uri.fromFile(file))).use {
            assertTabOpen("Banner")
            compose.onNodeWithText("That file could not be opened", substring = true).assertExists()
        }
    }

    @Test
    fun openWithFileLink_isRefused() {
        val file = tempDir.newFile("doc.pdf").apply { writeBytes(ByteArray(8)) }
        val view = Intent(context, MainActivity::class.java)
            .setAction(Intent.ACTION_VIEW)
            .setDataAndType(Uri.fromFile(file), "application/pdf")
        ActivityScenario.launch<MainActivity>(view).use {
            assertTabOpen("Banner")
        }
    }

    @Test
    fun blankSharedText_isIgnored() {
        ActivityScenario.launch<MainActivity>(share("text/plain").putExtra(Intent.EXTRA_TEXT, "   ")).use {
            assertTabOpen("Banner")
            compose.onNodeWithText("HAPPY BIRTHDAY!").assertExists()
        }
    }
}

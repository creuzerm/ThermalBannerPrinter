package com.creuzerm.thermalbanner

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import com.creuzerm.thermalbanner.bluetooth.ThermalBluetoothTransport
import com.creuzerm.thermalbanner.printservice.ThermalPrintJobBridge
import com.creuzerm.thermalbanner.printservice.ThermalPrintService
import com.creuzerm.thermalbanner.ui.MainViewModel
import com.creuzerm.thermalbanner.ui.ThermalBannerApp

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.refreshPermissionsAndDevices()
    }

    private val pickImageLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            handleIncomingUri(uri, contentResolver.getType(uri) ?: "image/*")
        }
    }

    private val pickPdfLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            handleIncomingUri(uri, "application/pdf")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val initialTab = handleIncomingIntent(intent) ?: if (ThermalPrintJobBridge.stagedJob.value != null) 1 else 0
        if (ThermalPrintJobBridge.stagedJob.value != null) {
            ThermalPrintJobBridge.dismissHandoffNotification(this)
            viewModel.syncStagedPrintJob()
        }

        if (!viewModel.transport.hasConnectPermission() || !viewModel.transport.hasScanPermission()) {
            permissionLauncher.launch(ThermalBluetoothTransport.requiredPermissions())
        }

        setContent {
            ThermalBannerApp(
                viewModel = viewModel,
                initialTab = initialTab,
                onRequestBtPermissions = {
                    permissionLauncher.launch(ThermalBluetoothTransport.requiredPermissions())
                },
                onPickImage = { pickImageLauncher.launch(arrayOf("image/*")) },
                onPickPdf = { pickPdfLauncher.launch(arrayOf("application/pdf")) }
            )
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshPermissionsAndDevices()
        if (ThermalPrintJobBridge.stagedJob.value != null) {
            ThermalPrintJobBridge.dismissHandoffNotification(this)
            viewModel.syncStagedPrintJob()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)?.let { tab ->
            viewModel.requestTab(tab)
        }
    }

    private fun handleIncomingIntent(intent: Intent?): Int? {
        if (intent == null) return null
        if (intent.getBooleanExtra(ThermalPrintService.EXTRA_FROM_PRINT_SERVICE, false)) {
            ThermalPrintJobBridge.dismissHandoffNotification(this)
            viewModel.syncStagedPrintJob()
            return 1
        }
        if (intent.action == Intent.ACTION_SEND && intent.type?.startsWith("text/") == true) {
            val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)?.trim()
            if (!sharedText.isNullOrBlank()) {
                viewModel.setSharedBannerText(sharedText)
                return 0
            }
        }
        val uri: Uri? = when (intent.action) {
            Intent.ACTION_SEND -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(Intent.EXTRA_STREAM)
            }
            Intent.ACTION_VIEW -> intent.data
            else -> null
        }
        if (uri != null) {
            val mime = intent.type ?: contentResolver.getType(uri)
            handleIncomingUri(uri, mime)
            return 1
        }
        return null
    }

    private fun handleIncomingUri(uri: Uri, mimeType: String?) {
        val name = queryDisplayName(uri) ?: uri.lastPathSegment ?: "Selected File"
        viewModel.setMediaUri(uri, mimeType, name)
    }

    private fun queryDisplayName(uri: Uri): String? {
        return runCatching {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull()
    }
}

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
import com.creuzerm.thermalbanner.data.IncomingUriPolicy
import com.creuzerm.thermalbanner.icons.IconPickerTarget
import com.creuzerm.thermalbanner.icons.IconPluginContract
import com.creuzerm.thermalbanner.icons.IconPluginInfo
import com.creuzerm.thermalbanner.icons.IconPluginRepository
import com.creuzerm.thermalbanner.printservice.ThermalPrintJobBridge
import com.creuzerm.thermalbanner.printservice.ThermalPrintService
import com.creuzerm.thermalbanner.ui.MainViewModel
import com.creuzerm.thermalbanner.ui.ThermalBannerApp

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()
    private var pendingIconTarget: IconPickerTarget = IconPickerTarget.TEXT_BANNER_LEFT

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.refreshPermissionsAndDevices()
    }

    private val pickImageLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val persisted = runCatching {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                true
            }.getOrDefault(false)
            handleIncomingUri(uri, contentResolver.getType(uri) ?: "image/*", cacheLocally = !persisted)
        }
    }

    private val pickPdfLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val persisted = runCatching {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                true
            }.getOrDefault(false)
            handleIncomingUri(uri, "application/pdf", cacheLocally = !persisted)
        }
    }

    private val pickLocalIconLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            viewModel.importIconForTarget(uri, pendingIconTarget)
        }
    }

    private val pickPluginIconLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            val parsed = IconPluginRepository.parsePickerResult(result.data)
            if (parsed != null) {
                if (IncomingUriPolicy.isAllowedExternalUri(this, parsed.first)) {
                    viewModel.importIconForTarget(parsed.first, pendingIconTarget, parsed.second)
                } else {
                    viewModel.reportRefusedIncomingUri(parsed.first)
                }
            }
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
                onPickPdf = { pickPdfLauncher.launch(arrayOf("application/pdf")) },
                onPickLocalIcon = { target ->
                    pendingIconTarget = target
                    pickLocalIconLauncher.launch(arrayOf("image/svg+xml", "image/png"))
                },
                onPickPluginIcon = { plugin, target ->
                    pendingIconTarget = target
                    val uiState = viewModel.uiState.value
                    val surface = when (target) {
                        IconPickerTarget.TEXT_BANNER_LEFT,
                        IconPickerTarget.TEXT_BANNER_RIGHT,
                        IconPickerTarget.TEXT_BANNER_OVERLAY -> "TEXT_BANNER"
                        IconPickerTarget.LABEL_BADGE,
                        IconPickerTarget.LABEL_OVERLAY -> "LABEL_MAKER"
                        IconPickerTarget.MEDIA_OVERLAY -> "IMAGE_BANNER"
                    }
                    val contextText = when (target) {
                        IconPickerTarget.TEXT_BANNER_LEFT,
                        IconPickerTarget.TEXT_BANNER_RIGHT,
                        IconPickerTarget.TEXT_BANNER_OVERLAY ->
                            IconPluginContract.extractBannerContextText(uiState.textState.config.text)
                        IconPickerTarget.LABEL_BADGE,
                        IconPickerTarget.LABEL_OVERLAY -> {
                            val lmCfg = uiState.labelMakerState.config
                            IconPluginContract.extractLabelContextText(
                                lmCfg.template.name,
                                lmCfg.title,
                                lmCfg.subtitle
                            )
                        }
                        IconPickerTarget.MEDIA_OVERLAY ->
                            IconPluginContract.extractMediaContextText(uiState.mediaState.displayName)
                    }
                    val dpi = uiState.settings.effectiveDpi
                    pickPluginIconLauncher.launch(
                        IconPluginRepository.buildPickerIntent(plugin, surface, dpi, contextText)
                    )
                }
            )
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshPermissionsAndDevices()
        viewModel.refreshIconPlugins()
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
            if (!IncomingUriPolicy.isAllowedExternalUri(this, uri)) {
                viewModel.reportRefusedIncomingUri(uri)
                return null
            }
            val mime = intent.type ?: contentResolver.getType(uri)
            handleIncomingUri(uri, mime, cacheLocally = true)
            return 1
        }
        return null
    }

    private fun handleIncomingUri(uri: Uri, mimeType: String?, cacheLocally: Boolean = false) {
        val name = queryDisplayName(uri) ?: uri.lastPathSegment ?: "Selected File"
        viewModel.setMediaUri(uri, mimeType, name, cacheLocally = cacheLocally)
    }

    private fun queryDisplayName(uri: Uri): String? {
        return runCatching {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull()
    }
}

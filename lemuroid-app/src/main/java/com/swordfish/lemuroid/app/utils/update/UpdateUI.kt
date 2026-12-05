package com.swordfish.lemuroid.app.utils.update

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.swordfish.lemuroid.R
import com.swordfish.lemuroid.app.utils.android.settings.LemuroidSettingsMenuLink
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * In-app update settings UI, styled to match Lemuroid/GBridge settings: the leading icon
 * uses the Material Icons set and is tinted with the theme primary color (an accent that is
 * present but not loud). Check/download/install logic is adapted from TopHalo's Updater.
 */
@Composable
fun CheckUpdateSetting(onClick: () -> Unit) {
    LemuroidSettingsMenuLink(
        icon = {
            Icon(
                imageVector = Icons.Default.SystemUpdate,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
        },
        title = { Text(text = stringResource(R.string.gbridge_check_update)) },
        subtitle = {
            Text(
                text = stringResource(
                    R.string.gbridge_check_update_subtitle,
                    Updater.APP_VERSION,
                )
            )
        },
        onClick = onClick,
    )
}

/** Holds dialog state and drives the check/download/install flow. */
@Composable
fun rememberUpdateController(): UpdateController {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var checking by remember { mutableStateOf(false) }
    var available by remember { mutableStateOf<Updater.UpdateInfo?>(null) }
    var downloading by remember { mutableStateOf(false) }
    var progress by remember { mutableIntStateOf(0) }
    var downloadDone by remember { mutableStateOf<Updater.UpdateInfo?>(null) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var needPermission by remember { mutableStateOf(false) }

    return remember(context, scope) {
        UpdateController(
            context = context,
            scope = scope,
            isChecking = { checking },
            setChecking = { checking = it },
            setAvailable = { available = it },
            setDownloading = { downloading = it },
            setProgress = { progress = it },
            setDownloadDone = { downloadDone = it },
            setError = { errorText = it },
            setNeedPermission = { needPermission = it },
            checkingState = { checking },
            availableState = { available },
            downloadingState = { downloading },
            progressState = { progress },
            downloadDoneState = { downloadDone },
            errorState = { errorText },
            needPermissionState = { needPermission },
        )
    }
}

class UpdateController(
    private val context: Context,
    private val scope: kotlinx.coroutines.CoroutineScope,
    private val isChecking: () -> Boolean,
    private val setChecking: (Boolean) -> Unit,
    private val setAvailable: (Updater.UpdateInfo?) -> Unit,
    private val setDownloading: (Boolean) -> Unit,
    private val setProgress: (Int) -> Unit,
    private val setDownloadDone: (Updater.UpdateInfo?) -> Unit,
    private val setError: (String?) -> Unit,
    private val setNeedPermission: (Boolean) -> Unit,
    internal val checkingState: () -> Boolean,
    internal val availableState: () -> Updater.UpdateInfo?,
    internal val downloadingState: () -> Boolean,
    internal val progressState: () -> Int,
    internal val downloadDoneState: () -> Updater.UpdateInfo?,
    internal val errorState: () -> String?,
    internal val needPermissionState: () -> Boolean,
) {
    fun check() {
        if (isChecking()) return
        // The launch check already asked GitHub; show that answer instead of asking again.
        Updater.silentUpdate?.let {
            Updater.silentUpdate = null
            setAvailable(it)
            return
        }
        setChecking(true)
        scope.launch {
            val info = withContext(Dispatchers.IO) { Updater.check() }
            setChecking(false)
            if (info != null) {
                setAvailable(info)
            } else {
                val err = Updater.lastError
                if (err.isNullOrBlank()) {
                    Toast.makeText(
                        context,
                        context.getString(R.string.gbridge_update_up_to_date),
                        Toast.LENGTH_SHORT,
                    ).show()
                } else {
                    setError(err)
                }
            }
        }
    }

    fun dismissAvailable() = setAvailable(null)
    fun dismissError() = setError(null)
    fun dismissDone() = setDownloadDone(null)
    fun dismissPermission() = setNeedPermission(false)

    fun startDownload(info: Updater.UpdateInfo) {
        setAvailable(null)
        setDownloading(true)
        setProgress(0)
        val apkFile = File(context.cacheDir, "apk/update.apk")
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                Updater.download(info, apkFile) { pct -> setProgress(pct) }
            }
            setDownloading(false)
            if (ok) {
                setDownloadDone(info)
            } else if (!Updater.cancelled) {
                Toast.makeText(
                    context,
                    context.getString(R.string.gbridge_update_download_failed),
                    Toast.LENGTH_SHORT,
                ).show()
            }
        }
    }

    fun cancelDownload() {
        Updater.cancelled = true
    }

    fun install() {
        setDownloadDone(null)
        if (!Updater.canInstall(context)) {
            setNeedPermission(true)
            return
        }
        Updater.install(context)
    }

    fun openPermissionSettings() {
        setNeedPermission(false)
        Updater.openInstallPermission(context)
    }
}

/** Renders all update-related dialogs. Call once near the root of the settings screen. */
@Composable
fun UpdateDialogs(controller: UpdateController) {
    val available = controller.availableState()
    if (available != null) {
        AlertDialog(
            onDismissRequest = { controller.dismissAvailable() },
            title = {
                Text(
                    text = stringResource(R.string.gbridge_update_available, available.version),
                    color = MaterialTheme.colorScheme.primary,
                )
            },
            text = { Text(text = plainNotes(available.body).ifBlank {
                stringResource(R.string.gbridge_update_available, available.version)
            }) },
            confirmButton = {
                TextButton(onClick = { controller.startDownload(available) }) {
                    Text(text = stringResource(R.string.gbridge_update_download))
                }
            },
            dismissButton = {
                TextButton(onClick = { controller.dismissAvailable() }) {
                    Text(text = stringResource(R.string.gbridge_update_cancel))
                }
            },
        )
    }

    if (controller.downloadingState()) {
        val pct = controller.progressState()
        AlertDialog(
            onDismissRequest = {},
            title = { Text(text = stringResource(R.string.gbridge_update_downloading, pct)) },
            text = {
                Column {
                    LinearProgressIndicator(
                        progress = { pct / 100f },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { controller.cancelDownload() }) {
                    Text(text = stringResource(R.string.gbridge_update_cancel))
                }
            },
        )
    }

    val done = controller.downloadDoneState()
    if (done != null) {
        AlertDialog(
            onDismissRequest = { controller.dismissDone() },
            title = { Text(text = stringResource(R.string.gbridge_update_install_title)) },
            text = { Text(text = stringResource(R.string.gbridge_update_install_body, done.version)) },
            confirmButton = {
                TextButton(onClick = { controller.install() }) {
                    Text(text = stringResource(R.string.gbridge_update_install))
                }
            },
            dismissButton = {
                TextButton(onClick = { controller.dismissDone() }) {
                    Text(text = stringResource(R.string.gbridge_update_cancel))
                }
            },
        )
    }

    val err = controller.errorState()
    if (err != null) {
        AlertDialog(
            onDismissRequest = { controller.dismissError() },
            title = {
                Text(
                    text = stringResource(R.string.gbridge_update_check_failed, err),
                    color = MaterialTheme.colorScheme.error,
                )
            },
            confirmButton = {
                TextButton(onClick = { controller.dismissError() }) {
                    Text(text = stringResource(R.string.gbridge_update_cancel))
                }
            },
        )
    }

    if (controller.needPermissionState()) {
        AlertDialog(
            onDismissRequest = { controller.dismissPermission() },
            title = { Text(text = stringResource(R.string.gbridge_update_permission_title)) },
            text = { Text(text = stringResource(R.string.gbridge_update_permission_body)) },
            confirmButton = {
                TextButton(onClick = { controller.openPermissionSettings() }) {
                    Text(text = stringResource(R.string.gbridge_update_go_settings))
                }
            },
            dismissButton = {
                TextButton(onClick = { controller.dismissPermission() }) {
                    Text(text = stringResource(R.string.gbridge_update_cancel))
                }
            },
        )
    }

    if (controller.checkingState()) {
        AlertDialog(
            onDismissRequest = {},
            title = { Text(text = stringResource(R.string.gbridge_update_checking)) },
            text = {
                androidx.compose.foundation.layout.Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = androidx.compose.ui.Alignment.Center,
                ) {
                    CircularProgressIndicator()
                }
            },
            confirmButton = {},
        )
    }
}

/** Lightly flattens GitHub markdown release notes into plain text. */
/** Release notes end with a "SHA-256：`…`" line; that is for verification, not for the dialog. */
private val shaFingerprintLine = Regex("(?i).*sha-?256.*[0-9a-f]{32,}.*")

private fun plainNotes(md: String): String =
    md.lines()
        .map { it.replace(Regex("^#{1,6}\\s*"), "").replace(Regex("^[-*]\\s*"), "• ") }
        .filter { it.isNotBlank() }
        .filterNot { shaFingerprintLine.containsMatchIn(it) }
        .joinToString("\n")

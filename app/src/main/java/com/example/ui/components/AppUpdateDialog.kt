package com.example.ui.components

import android.app.Activity
import android.content.ClipData
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.NewReleases
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.example.BuildConfig
import com.example.data.firebase.InfocipVerzeDocument
import com.example.ui.theme.BdsIceBlueBg
import com.example.ui.theme.BdsIceBlueBorder
import com.example.ui.theme.BdsNavy
import com.example.ui.theme.CoralError
import com.example.ui.theme.CoralErrorBg
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.EmeraldSuccessBg
import com.example.ui.theme.JetBrainsMonoFontFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

object AppUpdateLauncher {
    const val UPDATES_CACHE_DIR = "updates"
    const val UPDATE_APK_FILENAME = "bds-infocip-update.apk"
    private const val APK_MIME_TYPE = "application/vnd.android.package-archive"
    private const val MAX_REDIRECTS = 10

    fun resolveUpdatesDir(cacheDir: File): File =
        File(cacheDir, UPDATES_CACHE_DIR)

    fun resolveUpdateApkFile(cacheDir: File): File =
        File(resolveUpdatesDir(cacheDir), UPDATE_APK_FILENAME)

    /**
     * Checks whether the APK file exists and starts with the standard ZIP/APK magic bytes (`PK\x03\x04`).
     * Prevents passing HTML error pages or corrupt files to Android's PackageInstaller.
     */
    fun isValidApkFile(file: File): Boolean {
        if (!file.exists() || !file.isFile || file.length() < 4L) return false
        return runCatching {
            val header = ByteArray(4)
            FileInputStream(file).use { fis ->
                if (fis.read(header) != 4) return false
            }
            header[0] == 0x50.toByte() && // 'P'
                header[1] == 0x4B.toByte() && // 'K'
                header[2] == 0x03.toByte() &&
                header[3] == 0x04.toByte()
        }.getOrDefault(false)
    }

    /**
     * Checks whether this application has user permission to request APK package installation
     * (`REQUEST_INSTALL_PACKAGES` / "Instalovat neznámé aplikace").
     */
    fun canRequestPackageInstalls(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching { context.packageManager.canRequestPackageInstalls() }.getOrDefault(false)
        } else {
            true
        }
    }

    /**
     * Builds the system Settings intent for granting "Install unknown apps" to this package.
     */
    fun buildUnknownSourcesSettingsIntent(context: Context): Intent {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            )
        } else {
            Intent(Settings.ACTION_SECURITY_SETTINGS)
        }
    }

    /**
     * Cleans up any previously downloaded `.apk` packages in `context.cacheDir/updates/`
     * on app startup or before a fresh download so old files never accumulate.
     */
    fun cleanupCachedUpdates(context: Context): Int =
        cleanupCachedUpdatesInDir(context.cacheDir)

    fun cleanupCachedUpdatesInDir(cacheDir: File): Int {
        val dir = resolveUpdatesDir(cacheDir)
        if (!dir.exists()) return 0
        var deletedCount = 0
        dir.listFiles()?.forEach { file ->
            if (file.isFile && file.delete()) {
                deletedCount++
            }
        }
        return deletedCount
    }

    /**
     * Downloads the APK directly to `context.cacheDir/updates/bds-infocip-update.apk`
     * on `Dispatchers.IO`, cleaning up any previous file first, following GitHub Release redirects,
     * reporting percentage progress (0..100), and validating the ZIP/APK signature before returning.
     */
    suspend fun downloadApkToCache(
        context: Context,
        apkUrl: String,
        onProgressPercent: (Int) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val targetUrl = apkUrl.trim().ifEmpty { InfocipVerzeDocument.DEFAULT_APK_URL }
            val updatesDir = resolveUpdatesDir(context.cacheDir)
            if (!updatesDir.exists()) {
                updatesDir.mkdirs()
            }
            cleanupCachedUpdatesInDir(context.cacheDir)

            val outputFile = resolveUpdateApkFile(context.cacheDir)
            var currentUrl = targetUrl
            var connection: HttpURLConnection? = null
            var redirects = 0

            try {
                while (redirects <= MAX_REDIRECTS) {
                    val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                        instanceFollowRedirects = false
                        connectTimeout = 20_000
                        readTimeout = 45_000
                        requestMethod = "GET"
                        setRequestProperty("Accept", "*/*")
                        setRequestProperty("Accept-Encoding", "identity")
                        setRequestProperty("User-Agent", "BDS-Info-Cip-Android/${BuildConfig.VERSION_NAME}")
                    }
                    conn.connect()
                    val code = conn.responseCode
                    if (code in listOf(301, 302, 303, 307, 308)) {
                        val location = conn.getHeaderField("Location")
                        conn.disconnect()
                        if (location.isNullOrBlank()) {
                            throw IllegalStateException("Chybí cílová adresa přesměrování (HTTP $code).")
                        }
                        currentUrl = URL(URL(currentUrl), location).toString()
                        redirects++
                        continue
                    }
                    if (code !in 200..299) {
                        conn.disconnect()
                        throw IllegalStateException("Stahování aktualizace selhalo (HTTP $code).")
                    }
                    connection = conn
                    break
                }

                val activeConn = connection
                    ?: throw IllegalStateException("Příliš mnoho přesměrování při stahování aktualizace.")

                val totalBytes = activeConn.contentLengthLong
                var downloadedBytes = 0L
                var lastReportedPercent = -1

                withContext(Dispatchers.Main) {
                    onProgressPercent(0)
                }

                activeConn.inputStream.buffered().use { input ->
                    FileOutputStream(outputFile).buffered().use { output ->
                        val buffer = ByteArray(16 * 1024)
                        while (isActive) {
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                            downloadedBytes += read
                            if (totalBytes > 0L) {
                                val percent = ((downloadedBytes * 100L) / totalBytes)
                                    .toInt()
                                    .coerceIn(0, 99)
                                if (percent != lastReportedPercent) {
                                    lastReportedPercent = percent
                                    withContext(Dispatchers.Main) {
                                        onProgressPercent(percent)
                                    }
                                }
                            }
                        }
                        output.flush()
                    }
                }

                if (outputFile.length() <= 0L) {
                    outputFile.delete()
                    throw IllegalStateException("Stažený aktualizační balíček je prázdný.")
                }

                if (totalBytes > 0L && downloadedBytes != totalBytes) {
                    outputFile.delete()
                    throw IllegalStateException(
                        "Stahování bylo přerušeno ($downloadedBytes z $totalBytes bajtů). Zkuste to prosím znovu."
                    )
                }

                if (!isValidApkFile(outputFile)) {
                    outputFile.delete()
                    throw IllegalStateException(
                        "Stažený soubor není platný instalační balíček APK (zkontrolujte URL aktualizace)."
                    )
                }

                runCatching { outputFile.setReadable(true, false) }

                withContext(Dispatchers.Main) {
                    onProgressPercent(100)
                }
                outputFile
            } finally {
                connection?.disconnect()
            }
        }
    }

    private fun Context.findActivity(): Activity? {
        var current: Context? = this
        while (current is ContextWrapper) {
            if (current is Activity) return current
            current = current.baseContext
        }
        return null
    }

    /**
     * Launches the Android system package installer for the downloaded APK in `context.cacheDir/updates/`
     * via `FileProvider.getUriForFile(...)`.
     */
    fun installCachedApk(context: Context, apkFile: File): Result<Unit> = runCatching {
        require(apkFile.exists() && isValidApkFile(apkFile)) {
            "Platný soubor aktualizace nebyl v mezipaměti nalezen."
        }
        val authority = "${context.packageName}.fileprovider"
        val apkUri: Uri = FileProvider.getUriForFile(context, authority, apkFile)
        val activity = context.findActivity()
        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(apkUri, APK_MIME_TYPE)
            clipData = ClipData.newRawUri("", apkUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (activity == null) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            putExtra(Intent.EXTRA_NOT_UNKNOWN_SOURCE, true)
            putExtra(Intent.EXTRA_INSTALLER_PACKAGE_NAME, context.packageName)
        }
        if (activity != null) {
            activity.startActivity(installIntent)
        } else {
            context.startActivity(installIntent)
        }
    }

    fun openUpdateUrl(context: Context, apkUrl: String): Result<Unit> = runCatching {
        val targetUrl = apkUrl.trim().ifEmpty { InfocipVerzeDocument.DEFAULT_APK_URL }
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(targetUrl)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }
}

@Composable
fun AppUpdateDialog(
    updateInfo: InfocipVerzeDocument,
    context: Context,
    onBeforeLaunchInstaller: () -> Unit,
    onUpdateCompletedOrDismissed: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var isDownloading by remember(updateInfo.versionCode) { mutableStateOf(false) }
    var progressPercent by remember(updateInfo.versionCode) { mutableIntStateOf(0) }
    var downloadedApkFile by remember(updateInfo.versionCode) { mutableStateOf<File?>(null) }
    var needsInstallPermission by remember(updateInfo.versionCode) { mutableStateOf(false) }
    var installerLaunched by remember(updateInfo.versionCode) { mutableStateOf(false) }
    var errorMessage by remember(updateInfo.versionCode) { mutableStateOf<String?>(null) }

    val tryLaunchInstaller: (File) -> Unit = { apkFile ->
        if (!AppUpdateLauncher.canRequestPackageInstalls(context)) {
            needsInstallPermission = true
            errorMessage = null
        } else {
            needsInstallPermission = false
            onBeforeLaunchInstaller()
            AppUpdateLauncher.installCachedApk(context, apkFile)
                .onSuccess {
                    installerLaunched = true
                    errorMessage = null
                }
                .onFailure { err ->
                    errorMessage = err.localizedMessage
                        ?: "Nepodařilo se spustit systémový instalátor balíčku."
                }
        }
    }

    val unknownSourcesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        val readyFile = downloadedApkFile
        if (AppUpdateLauncher.canRequestPackageInstalls(context)) {
            needsInstallPermission = false
            if (readyFile != null && AppUpdateLauncher.isValidApkFile(readyFile)) {
                tryLaunchInstaller(readyFile)
            }
        } else {
            needsInstallPermission = true
            errorMessage = "Instalace z této aplikace nebyla v nastavení povolena. Povolte přepínač „Povolit z tohoto zdroje“."
        }
    }

    val openUnknownSourcesSettings: () -> Unit = {
        onBeforeLaunchInstaller()
        runCatching {
            unknownSourcesLauncher.launch(AppUpdateLauncher.buildUnknownSourcesSettingsIntent(context))
        }.onFailure {
            runCatching {
                context.startActivity(
                    AppUpdateLauncher.buildUnknownSourcesSettingsIntent(context).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                )
            }.onFailure { err ->
                errorMessage = err.localizedMessage
                    ?: "Nepodařilo se otevřít nastavení povolení instalace."
            }
        }
    }

    val startDownloadAndInstall: () -> Unit = {
        val existingFile = downloadedApkFile
        if (existingFile != null && AppUpdateLauncher.isValidApkFile(existingFile)) {
            if (!AppUpdateLauncher.canRequestPackageInstalls(context)) {
                needsInstallPermission = true
                openUnknownSourcesSettings()
            } else {
                tryLaunchInstaller(existingFile)
            }
        } else if (!isDownloading) {
            isDownloading = true
            progressPercent = 0
            errorMessage = null
            installerLaunched = false
            scope.launch {
                val downloadResult = AppUpdateLauncher.downloadApkToCache(
                    context = context,
                    apkUrl = updateInfo.apkUrl,
                    onProgressPercent = { pct -> progressPercent = pct }
                )
                downloadResult.onSuccess { apkFile ->
                    isDownloading = false
                    downloadedApkFile = apkFile
                    if (!AppUpdateLauncher.canRequestPackageInstalls(context)) {
                        needsInstallPermission = true
                        openUnknownSourcesSettings()
                    } else {
                        tryLaunchInstaller(apkFile)
                    }
                }.onFailure { err ->
                    isDownloading = false
                    downloadedApkFile = null
                    errorMessage = err.localizedMessage
                        ?: "Stažení aktualizace se nezdařilo. Zkontrolujte připojení k internetu."
                }
            }
        }
    }

    AlertDialog(
        onDismissRequest = {
            if (!isDownloading) {
                onUpdateCompletedOrDismissed()
            }
        },
        icon = {
            Icon(
                imageVector = Icons.Filled.SystemUpdate,
                contentDescription = null,
                tint = BdsNavy,
                modifier = Modifier.size(32.dp)
            )
        },
        title = {
            Text(
                text = InfocipVerzeDocument.DIALOG_TITLE,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = BdsNavy,
                modifier = Modifier.testTag("app_update_dialog_title")
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = updateInfo.formatUpdateDialogMessage(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.testTag("app_update_dialog_message")
                )
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = BdsIceBlueBg,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Nainstalováno:",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                                style = MaterialTheme.typography.labelMedium,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Nová verze:",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "${updateInfo.versionName} (${updateInfo.versionCode})",
                                style = MaterialTheme.typography.labelMedium,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = FontWeight.Bold,
                                color = BdsNavy
                            )
                        }
                    }
                }

                // Co přináší tato aktualizace (základní popis změn a vylepšení)
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    border = BorderStroke(1.dp, BdsIceBlueBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("update_dialog_changelog_section")
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Filled.NewReleases,
                                contentDescription = null,
                                tint = BdsNavy,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Co přináší tato aktualizace:",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = BdsNavy
                            )
                        }
                        Text(
                            text = updateInfo.resolvedReleaseNotesSummary,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.testTag("update_dialog_changelog_summary")
                        )
                        val highlights = updateInfo.resolvedReleaseHighlights
                        if (highlights.isNotEmpty()) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                highlights.forEach { bullet ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.Top
                                    ) {
                                        Text(
                                            text = "•",
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.Bold,
                                            color = BdsNavy,
                                            modifier = Modifier.padding(end = 6.dp)
                                        )
                                        Text(
                                            text = bullet,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (isDownloading) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("update_download_progress_section"),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Stahování aktualizace... $progressPercent %",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = BdsNavy,
                                modifier = Modifier.testTag("update_download_progress_text")
                            )
                        }
                        LinearProgressIndicator(
                            progress = { (progressPercent / 100f).coerceIn(0f, 1f) },
                            color = BdsNavy,
                            trackColor = BdsIceBlueBg,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .testTag("update_download_progress_bar")
                        )
                    }
                }

                if (!isDownloading && downloadedApkFile != null && needsInstallPermission) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = BdsIceBlueBg,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "Balíček je stažen (100 %). Pro dokončení instalace povolte v nastavení telefonu „Povolit z tohoto zdroje“.",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                                color = BdsNavy
                            )
                        }
                    }
                } else if (!isDownloading && downloadedApkFile != null && installerLaunched) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = EmeraldSuccessBg,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Balíček byl stažen a předán systémovému instalátoru. Pokud se okno instalace neotevřelo, klepněte na „Spustit instalaci“.",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            color = EmeraldSuccess,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                val currentError = errorMessage
                if (!currentError.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = CoralErrorBg,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = currentError,
                                style = MaterialTheme.typography.bodySmall,
                                color = CoralError,
                                modifier = Modifier.testTag("update_download_error_text")
                            )
                            OutlinedButton(
                                onClick = {
                                    onBeforeLaunchInstaller()
                                    AppUpdateLauncher.openUpdateUrl(context, updateInfo.apkUrl)
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 40.dp)
                                    .testTag("update_fallback_browser_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.OpenInBrowser,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Stáhnout ručně v prohlížeči")
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = startDownloadAndInstall,
                enabled = !isDownloading,
                colors = ButtonDefaults.buttonColors(
                    containerColor = BdsNavy,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("update_now_button")
            ) {
                Icon(
                    imageVector = if (needsInstallPermission) Icons.Filled.Security else Icons.Filled.SystemUpdate,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = when {
                        isDownloading -> "Stahuji... $progressPercent %"
                        downloadedApkFile != null && needsInstallPermission -> "Povolit a instalovat"
                        downloadedApkFile != null -> "Spustit instalaci"
                        errorMessage != null -> "Zkusit znovu"
                        else -> "Aktualizovat nyní"
                    },
                    fontWeight = FontWeight.Bold
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = {
                    if (!isDownloading) {
                        onUpdateCompletedOrDismissed()
                    }
                },
                enabled = !isDownloading,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("update_later_button")
            ) {
                Text(if (installerLaunched) "Zavřít" else "Později")
            }
        },
        modifier = Modifier.testTag("app_update_dialog")
    )
}

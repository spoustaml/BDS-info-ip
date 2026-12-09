package com.example.ui.components

import android.content.Context
import android.content.Intent
import android.net.Uri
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import com.example.ui.theme.BdsNavy
import com.example.ui.theme.CoralError
import com.example.ui.theme.CoralErrorBg
import com.example.ui.theme.JetBrainsMonoFontFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

object AppUpdateLauncher {
    const val UPDATES_CACHE_DIR = "updates"
    const val UPDATE_APK_FILENAME = "bds-infocip-update.apk"
    private const val APK_MIME_TYPE = "application/vnd.android.package-archive"
    private const val MAX_REDIRECTS = 6

    fun resolveUpdatesDir(cacheDir: File): File =
        File(cacheDir, UPDATES_CACHE_DIR)

    fun resolveUpdateApkFile(cacheDir: File): File =
        File(resolveUpdatesDir(cacheDir), UPDATE_APK_FILENAME)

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
     * on `Dispatchers.IO`, cleaning up any previous file first and reporting percentage progress (0..100).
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
                        instanceFollowRedirects = true
                        connectTimeout = 15_000
                        readTimeout = 30_000
                        requestMethod = "GET"
                        setRequestProperty("Accept", "$APK_MIME_TYPE, application/octet-stream, */*")
                        setRequestProperty("User-Agent", "BDS-Info-Cip-Android/${BuildConfig.VERSION_NAME}")
                    }
                    conn.connect()
                    val code = conn.responseCode
                    if (code in 301..308) {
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
                        throw IllegalStateException("Stahování selhalo (HTTP $code).")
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
                                    .coerceIn(0, 100)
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

                withContext(Dispatchers.Main) {
                    onProgressPercent(100)
                }
                outputFile
            } finally {
                connection?.disconnect()
            }
        }
    }

    /**
     * Launches the Android system package installer for the downloaded APK in `context.cacheDir/updates/`
     * via `FileProvider.getUriForFile(...)`, falling back to `openUpdateUrl` only if no installer activity exists.
     */
    fun installCachedApk(context: Context, apkFile: File): Result<Unit> = runCatching {
        require(apkFile.exists() && apkFile.length() > 0L) {
            "Soubor aktualizace nebyl v mezipaměti nalezen."
        }
        val authority = "${context.packageName}.fileprovider"
        val apkUri: Uri = FileProvider.getUriForFile(context, authority, apkFile)
        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(apkUri, APK_MIME_TYPE)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(installIntent)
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
    var errorMessage by remember(updateInfo.versionCode) { mutableStateOf<String?>(null) }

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
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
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

                val currentError = errorMessage
                if (!currentError.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = CoralErrorBg,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = currentError,
                            style = MaterialTheme.typography.bodySmall,
                            color = CoralError,
                            modifier = Modifier
                                .padding(10.dp)
                                .testTag("update_download_error_text")
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (!isDownloading) {
                        isDownloading = true
                        progressPercent = 0
                        errorMessage = null
                        scope.launch {
                            val downloadResult = AppUpdateLauncher.downloadApkToCache(
                                context = context,
                                apkUrl = updateInfo.apkUrl,
                                onProgressPercent = { pct -> progressPercent = pct }
                            )
                            downloadResult.onSuccess { apkFile ->
                                isDownloading = false
                                onBeforeLaunchInstaller()
                                AppUpdateLauncher.installCachedApk(context, apkFile)
                                    .onSuccess {
                                        onUpdateCompletedOrDismissed()
                                    }
                                    .onFailure { err ->
                                        errorMessage = err.localizedMessage
                                            ?: "Nepodařilo se spustit systémový instalátor balíčku."
                                    }
                            }.onFailure { err ->
                                isDownloading = false
                                errorMessage = err.localizedMessage
                                    ?: "Stažení aktualizace se nezdařilo. Zkontrolujte připojení k internetu."
                            }
                        }
                    }
                },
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
                    imageVector = Icons.Filled.SystemUpdate,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (isDownloading) {
                        "Stahuji... $progressPercent %"
                    } else if (errorMessage != null) {
                        "Zkusit znovu"
                    } else {
                        "Aktualizovat nyní"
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
                Text("Později")
            }
        },
        modifier = Modifier.testTag("app_update_dialog")
    )
}

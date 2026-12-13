package jp.local.kakeibo.update

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import jp.local.kakeibo.BuildConfig
import jp.local.kakeibo.KakeiboApplication
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

private const val LATEST_RELEASE_URL =
    "https://api.github.com/repos/ASDFFRGH/kakeibo/releases/latest"
private const val APK_MIME_TYPE = "application/vnd.android.package-archive"
private const val LOG_TAG = "KakeiboUpdate"

private object AppUpdateChecker {
    fun findUpdate(currentVersion: String): AppUpdate? {
        val connection = (URL(LATEST_RELEASE_URL).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 10_000
            readTimeout = 10_000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
            setRequestProperty("User-Agent", "kakeibo-android/${BuildConfig.VERSION_NAME}")
        }

        try {
            if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                throw IOException("GitHub Releases returned HTTP ${connection.responseCode}")
            }
            val release = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
            val tag = release.getString("tag_name")
            if (!isVersionNewer(tag, currentVersion)) return null

            val assets = release.getJSONArray("assets")
            for (index in 0 until assets.length()) {
                val asset = assets.getJSONObject(index)
                val update = releaseUpdateForAsset(
                    currentVersion,
                    tag,
                    asset.optString("name"),
                    asset.optString("browser_download_url"),
                )
                if (update != null) return update
            }
            throw IOException("Expected GitHub release APK was not found")
        } finally {
            connection.disconnect()
        }
    }
}

private data class PendingDownload(
    val id: Long,
    val version: String,
)

private sealed interface DownloadState {
    data object InProgress : DownloadState
    data class Ready(val file: File) : DownloadState
    data object Failed : DownloadState
}

private class AppUpdateDownloader(private val context: Context) {
    private val manager = context.getSystemService(DownloadManager::class.java)
    private val preferences = context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

    fun enqueue(update: AppUpdate): PendingDownload {
        val safeVersion = update.version.replace(Regex("[^0-9.]"), "")
        val fileName = "my-kakeibo-v$safeVersion-${System.currentTimeMillis()}.apk"
        val request = DownloadManager.Request(Uri.parse(update.downloadUrl))
            .setTitle("My 家計簿 ${update.version}")
            .setDescription("更新をダウンロードしています")
            .setMimeType(APK_MIME_TYPE)
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationInExternalFilesDir(context, Environment.DIRECTORY_DOWNLOADS, fileName)

        val pending = PendingDownload(manager.enqueue(request), update.version)
        preferences.edit()
            .putLong(KEY_DOWNLOAD_ID, pending.id)
            .putString(KEY_VERSION, pending.version)
            .apply()
        return pending
    }

    fun restore(): PendingDownload? {
        val id = preferences.getLong(KEY_DOWNLOAD_ID, -1L)
        val version = preferences.getString(KEY_VERSION, null)
        return if (id >= 0 && !version.isNullOrBlank()) PendingDownload(id, version) else null
    }

    fun state(id: Long): DownloadState {
        val query = DownloadManager.Query().setFilterById(id)
        manager.query(query).use { cursor ->
            if (!cursor.moveToFirst()) return DownloadState.Failed
            return when (cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))) {
                DownloadManager.STATUS_SUCCESSFUL -> {
                    val location = cursor.getString(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_LOCAL_URI))
                    downloadedFile(location)?.let(DownloadState::Ready) ?: DownloadState.Failed
                }
                DownloadManager.STATUS_FAILED -> DownloadState.Failed
                else -> DownloadState.InProgress
            }
        }
    }

    private fun downloadedFile(location: String?): File? {
        val uri = location?.let(Uri::parse) ?: return null
        if (uri.scheme != "file") return null
        val path = uri.path ?: return null
        val directory = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)?.canonicalFile ?: return null
        return File(path).canonicalFile.takeIf { it.parentFile == directory && it.isFile }
    }

    fun clear() {
        val id = preferences.getLong(KEY_DOWNLOAD_ID, -1L)
        preferences.edit().clear().apply()
        if (id >= 0) manager.remove(id)
    }

    private companion object {
        const val PREFERENCES_NAME = "app_update"
        const val KEY_DOWNLOAD_ID = "download_id"
        const val KEY_VERSION = "version"
    }
}

internal sealed interface AppUpdateState {
    data object Idle : AppUpdateState
    data class Ready(val file: File, val version: String) : AppUpdateState
    data class Installing(val version: String) : AppUpdateState
    data class ConfirmationRequired(val version: String, val intent: Intent) : AppUpdateState
}

internal class AppUpdateController(private val context: Context) {
    private val downloader = AppUpdateDownloader(context)
    private val installer = AppUpdateInstaller(context)
    private val downloadMutex = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val updateState = MutableStateFlow<AppUpdateState>(AppUpdateState.Idle)
    val state = updateState.asStateFlow()
    private var installJob: Job? = null
    private var postponedVersion: String? = null

    suspend fun checkForUpdate() = downloadMutex.withLock {
        if (updateState.value != AppUpdateState.Idle) return@withLock
        try {
            val postponed = postponedVersion
            val ready = withContext(Dispatchers.IO) { prepareDownload(postponed) }
            if (ready != null) updateState.value = ready
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Log.w(LOG_TAG, "Could not prepare the update", error)
            showMessage("更新のダウンロードに失敗しました")
        }
    }

    private suspend fun prepareDownload(postponed: String?): AppUpdateState.Ready? {
        val restored = downloader.restore()?.takeIf {
            val newer = isVersionNewer(it.version, BuildConfig.VERSION_NAME)
            if (!newer) downloader.clear()
            newer
        }
        val pending = if (restored != null && restored.version != postponed) {
            restored
        } else {
            val release = try {
                AppUpdateChecker.findUpdate(BuildConfig.VERSION_NAME)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Log.w(LOG_TAG, "Update check failed", error)
                null
            }
            if (release == null || release.version == postponed) return null
            if (restored != null) downloader.clear()
            downloader.enqueue(release)
        }

        while (true) {
            when (val download = downloader.state(pending.id)) {
                DownloadState.InProgress -> delay(1_000)
                is DownloadState.Ready -> return AppUpdateState.Ready(download.file, pending.version)
                DownloadState.Failed -> {
                    downloader.clear()
                    throw IOException("APK download failed or was unavailable")
                }
            }
        }
    }

    fun install(update: AppUpdateState.Ready) {
        if (!context.packageManager.canRequestPackageInstalls()) return
        if (!updateState.compareAndSet(update, AppUpdateState.Installing(update.version))) return
        installJob = scope.launch {
            try {
                val result = installer.install(update.file, update.version) { confirmation ->
                    updateState.value = AppUpdateState.ConfirmationRequired(update.version, confirmation)
                }
                when (result) {
                    AppInstallResult.INSTALLED -> clearDownload()
                    AppInstallResult.CANCELLED -> postponedVersion = update.version
                    AppInstallResult.BUSY -> Unit
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Log.w(LOG_TAG, "Could not install the update", error)
                clearDownload()
                showMessage("新しいバージョンをインストールできませんでした")
            } finally {
                updateState.value = AppUpdateState.Idle
            }
        }
    }

    fun takeConfirmation(confirmation: AppUpdateState.ConfirmationRequired): Intent? =
        if (updateState.compareAndSet(confirmation, AppUpdateState.Installing(confirmation.version))) {
            confirmation.intent
        } else {
            null
        }

    fun onConfirmationFailed(version: String, error: Exception) {
        Log.w(LOG_TAG, "Could not open the Android installation confirmation", error)
        postponedVersion = version
        installJob?.cancel()
        showMessage("Androidのインストール確認を開けませんでした")
    }

    private suspend fun clearDownload() = withContext(Dispatchers.IO) {
        runCatching { downloader.clear() }
            .onFailure { Log.w(LOG_TAG, "Could not remove the downloaded update", it) }
        Unit
    }

    private fun showMessage(message: String) {
        Toast.makeText(context, message, Toast.LENGTH_LONG).show()
    }
}

@Composable
internal fun AppUpdateCoordinator(editorOpen: Boolean) {
    val context = LocalContext.current
    val controller = (context.applicationContext as KakeiboApplication).appUpdateController
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val lifecycleState by lifecycle.currentStateFlow.collectAsState()
    val resumed = lifecycleState.isAtLeast(Lifecycle.State.RESUMED)
    val state by controller.state.collectAsState()
    var installAllowed by remember { mutableStateOf(context.packageManager.canRequestPackageInstalls()) }
    var permissionRequestVersion by rememberSaveable { mutableStateOf<String?>(null) }
    var deferredPermissionVersion by rememberSaveable { mutableStateOf<String?>(null) }

    val installSettingsLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            installAllowed = context.packageManager.canRequestPackageInstalls()
            if (!installAllowed) deferredPermissionVersion = permissionRequestVersion
            permissionRequestVersion = null
        }

    LaunchedEffect(lifecycle, controller) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            controller.checkForUpdate()
        }
    }

    LaunchedEffect(resumed) {
        if (resumed) installAllowed = context.packageManager.canRequestPackageInstalls()
    }

    LaunchedEffect(resumed, editorOpen, state, installAllowed, permissionRequestVersion) {
        if (!resumed || editorOpen || permissionRequestVersion != null) return@LaunchedEffect
        when (val update = state) {
            is AppUpdateState.Ready -> if (installAllowed) controller.install(update)
            is AppUpdateState.ConfirmationRequired -> {
                val intent = controller.takeConfirmation(update) ?: return@LaunchedEffect
                try {
                    context.startActivity(intent)
                } catch (error: Exception) {
                    controller.onConfirmationFailed(update.version, error)
                }
            }
            else -> Unit
        }
    }

    val ready = state as? AppUpdateState.Ready
    if (resumed && !editorOpen && ready != null && !installAllowed &&
        permissionRequestVersion == null && deferredPermissionVersion != ready.version
    ) {
        AlertDialog(
            onDismissRequest = { deferredPermissionVersion = ready.version },
            title = { Text("更新の許可が必要です") },
            text = { Text("このアプリからのインストールを許可すると、My 家計簿 ${ready.version} に更新します。") },
            dismissButton = {
                TextButton(onClick = { deferredPermissionVersion = ready.version }) { Text("あとで") }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        permissionRequestVersion = ready.version
                        try {
                            installSettingsLauncher.launch(
                                Intent(
                                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                    Uri.parse("package:${context.packageName}"),
                                ),
                            )
                        } catch (error: Exception) {
                            Log.w(LOG_TAG, "Could not open installation settings", error)
                            permissionRequestVersion = null
                            deferredPermissionVersion = ready.version
                            Toast.makeText(context, "インストール設定を開けませんでした", Toast.LENGTH_LONG).show()
                        }
                    },
                ) { Text("設定を開く") }
            },
        )
    }
}

package jp.local.kakeibo.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.IntentCompat
import androidx.core.content.IntentSanitizer
import jp.local.kakeibo.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap

internal enum class AppInstallResult {
    INSTALLED,
    CANCELLED,
    BUSY,
}

/** Installs a verified, downloaded APK and forwards only a vetted system confirmation intent. */
internal class AppUpdateInstaller(
    context: Context,
) {
    private val appContext = context.applicationContext

    suspend fun install(
        apk: File,
        expectedVersion: String,
        onConfirmationRequired: (Intent) -> Unit,
    ): AppInstallResult =
        withContext(Dispatchers.IO) {
            verifyArchive(apk, expectedVersion)
            val packageInstaller = appContext.packageManager.packageInstaller
            val previousSessions = packageInstaller.mySessions.filter { it.appPackageName == appContext.packageName }
            if (previousSessions.any { it.isActive }) return@withContext AppInstallResult.BUSY
            previousSessions.forEach { abandonQuietly(packageInstaller, it.sessionId) }

            val params =
                PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                    setAppPackageName(appContext.packageName)
                    setSize(apk.length())
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
                    }
                }
            val sessionId = packageInstaller.createSession(params)
            val events = InstallEvents.register(sessionId)
            var callback: PendingIntent? = null
            var installed = false

            try {
                packageInstaller.openSession(sessionId).use { session ->
                    apk.inputStream().use { input ->
                        session.openWrite("base.apk", 0, apk.length()).use { output ->
                            input.copyTo(output)
                            session.fsync(output)
                        }
                    }
                    // PackageInstaller fills in the status extras on this explicit callback.
                    val mutableFlag =
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
                    val pendingIntent =
                        PendingIntent.getBroadcast(
                            appContext,
                            sessionId,
                            Intent(appContext, AppUpdateInstallReceiver::class.java).apply {
                                action = INSTALL_RESULT_ACTION
                                putExtra(PackageInstaller.EXTRA_SESSION_ID, sessionId)
                            },
                            PendingIntent.FLAG_UPDATE_CURRENT or mutableFlag,
                        )
                    callback = pendingIntent
                    session.commit(pendingIntent.intentSender)
                }
                val outcome = awaitInstallResult(events, onConfirmationRequired)
                installed = outcome == AppInstallResult.INSTALLED
                outcome
            } finally {
                InstallEvents.unregister(sessionId)
                callback?.cancel()
                if (!installed) abandonQuietly(packageInstaller, sessionId)
            }
        }

    private suspend fun awaitInstallResult(
        events: Channel<InstallEvent>,
        onConfirmationRequired: (Intent) -> Unit,
    ): AppInstallResult {
        while (true) {
            when (val event = events.receive()) {
                is InstallEvent.Confirmation -> onConfirmationRequired(event.intent)
                is InstallEvent.Failure -> throw event.error
                is InstallEvent.Finished -> return event.result
            }
        }
    }

    private fun verifyArchive(
        apk: File,
        expectedVersion: String,
    ) {
        require(apk.isFile && apk.length() > 0L) { "APK is missing or empty" }
        require(isVersionNewer(expectedVersion, BuildConfig.VERSION_NAME)) { "Expected version is not newer" }
        @Suppress("DEPRECATION")
        val archive = appContext.packageManager.getPackageArchiveInfo(apk.absolutePath, 0)
            ?: throw IllegalArgumentException("APK archive is not a package")
        require(archive.packageName == appContext.packageName) { "APK package does not match this app" }
        require(archive.longVersionCode > BuildConfig.VERSION_CODE.toLong()) { "APK is not newer" }
        require(archive.versionName == expectedVersion) { "APK version does not match the release" }
    }

    private fun abandonQuietly(
        packageInstaller: PackageInstaller,
        sessionId: Int,
    ) {
        runCatching { packageInstaller.abandonSession(sessionId) }
    }
}

/** Receives the explicit mutable PendingIntent result; it never launches received intents. */
internal class AppUpdateInstallReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        if (intent.action != INSTALL_RESULT_ACTION) return
        val sessionId = intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, INVALID_SESSION_ID)
        if (sessionId == INVALID_SESSION_ID || !InstallEvents.isExpected(sessionId)) return

        val event = when (val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, Int.MIN_VALUE)) {
            PackageInstaller.STATUS_SUCCESS -> InstallEvent.Finished(AppInstallResult.INSTALLED)
            PackageInstaller.STATUS_FAILURE_ABORTED -> InstallEvent.Finished(AppInstallResult.CANCELLED)
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirmation = runCatching {
                    IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)
                        ?.let { vettedConfirmation(context, it, sessionId) }
                }.getOrNull()
                confirmation?.let { InstallEvent.Confirmation(it) }
                    ?: InstallEvent.Failure(SecurityException("Invalid install confirmation intent"))
            }
            else -> InstallEvent.Failure(IllegalStateException("APK installation failed with status $status"))
        }
        InstallEvents.send(sessionId, event)
    }
}

private sealed interface InstallEvent {
    data class Finished(val result: AppInstallResult) : InstallEvent
    data class Confirmation(
        val intent: Intent,
    ) : InstallEvent

    data class Failure(
        val error: Throwable,
    ) : InstallEvent
}

private const val INSTALL_RESULT_ACTION = "jp.local.kakeibo.update.INSTALL_RESULT"
private const val CONFIRM_INSTALL_ACTION = "android.content.pm.action.CONFIRM_INSTALL"
private const val INVALID_SESSION_ID = -1

private object InstallEvents {
    private val channels = ConcurrentHashMap<Int, Channel<InstallEvent>>()

    fun register(sessionId: Int): Channel<InstallEvent> =
        Channel<InstallEvent>(Channel.BUFFERED).also { channels[sessionId] = it }

    fun unregister(sessionId: Int) {
        channels.remove(sessionId)?.close()
    }

    fun isExpected(sessionId: Int): Boolean = channels.containsKey(sessionId)

    fun send(
        sessionId: Int,
        event: InstallEvent,
    ) {
        channels[sessionId]?.trySend(event)
    }
}

private fun vettedConfirmation(
    context: Context,
    untrusted: Intent,
    sessionId: Int,
): Intent? {
    if (untrusted.action != CONFIRM_INSTALL_ACTION) return null
    if (untrusted.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, INVALID_SESSION_ID) != sessionId) return null

    val packageManager = context.packageManager
    val requestedPackage = untrusted.component?.packageName ?: untrusted.`package`
    val resolved =
        packageManager.resolveActivity(
            Intent(CONFIRM_INSTALL_ACTION).setPackage(requestedPackage),
            PackageManager.MATCH_SYSTEM_ONLY,
        ) ?: return null
    val activity = resolved.activityInfo ?: return null
    if (!activity.exported) return null

    val component = ComponentName(activity.packageName, activity.name)
    val explicit =
        Intent(CONFIRM_INSTALL_ACTION)
            .setPackage(activity.packageName)
            .setComponent(component)
            .putExtra(PackageInstaller.EXTRA_SESSION_ID, sessionId)

    return IntentSanitizer.Builder()
        .allowAction(CONFIRM_INSTALL_ACTION)
        .allowPackage(activity.packageName)
        .allowComponent(component)
        .allowExtra(PackageInstaller.EXTRA_SESSION_ID, Integer::class.java)
        .allowFlags(0)
        .build()
        .sanitizeByFiltering(explicit)
}

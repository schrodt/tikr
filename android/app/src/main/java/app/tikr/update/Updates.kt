package app.tikr.update

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.tikr.BuildConfig
import app.tikr.R
import app.tikr.TikrApp
import app.tikr.data.SettingsStore
import app.tikr.health.ProblemNotifier
import app.tikr.i18n.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/** Update-Hinweis: Suche, Benachrichtigung und Zeitplan. */
class Updates(
    private val context: Context,
    private val settings: SettingsStore,
    private val http: OkHttpClient,
    private val installed: String = BuildConfig.VERSION_NAME,
    private val enabled: Boolean = BuildConfig.UPDATE_CHECK,
    private val installer: () -> String? = { installerOf(context) },
    private val url: String = UpdateCheck.RELEASES_URL,
) {
    val store = UpdateStore(context)

    /** Nur die GitHub-APK sucht selbst: nicht in der Play-Version und nicht, wenn ein Store sie installiert hat. */
    val supported: Boolean by lazy { enabled && installer() !in UpdateCheck.STORES }

    val version get() = installed

    /** Sucht jetzt. false, wenn die Suche gescheitert ist. */
    suspend fun check(now: Long = System.currentTimeMillis()): Boolean {
        if (!supported) return true
        return try {
            val release = withContext(Dispatchers.IO) {
                UpdateCheck.fetch(http, installed, settings.current.updatePrereleases, url)
            }
            store.found(release, now)
            notifyIfNew()
            true
        } catch (e: kotlin.coroutines.cancellation.CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.i("tikr", "Suche nach Updates fehlgeschlagen: ${e.message}")
            store.failed()
            false
        }
    }

    fun hide(version: String) {
        store.hide(version)
        NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)
    }

    /** Je Version höchstens einmal, und nur, wenn die Benachrichtigung für Hinweise eingeschaltet ist. */
    private fun notifyIfNew() {
        val manager = NotificationManagerCompat.from(context)
        val release = store.state.value.hint(installed)
        if (release == null) {
            manager.cancel(NOTIFICATION_ID)
            return
        }
        if (!settings.current.notifyProblems) return
        val prefs = context.getSharedPreferences("update_check", Context.MODE_PRIVATE)
        if (prefs.getString("notified", null) == release.version) return
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        ProblemNotifier.createChannel(context)
        val open = PendingIntent.getActivity(
            context, NOTIFICATION_ID, Intent(Intent.ACTION_VIEW, Uri.parse(release.url)),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        manager.notify(
            NOTIFICATION_ID,
            NotificationCompat.Builder(context, ProblemNotifier.CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(tr(R.string.update_available, release.version))
                .setContentText(tr(R.string.update_download))
                .setContentIntent(open)
                .setAutoCancel(true)
                .build(),
        )
        prefs.edit().putString("notified", release.version).apply()
    }

    /** Einmal täglich suchen, solange die Einstellung an ist. */
    fun schedule(on: Boolean) {
        val wm = WorkManager.getInstance(context)
        if (!on || !supported) {
            wm.cancelUniqueWork(PERIODIC)
            NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)
            return
        }
        wm.enqueueUniquePeriodicWork(
            PERIODIC, ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<UpdateCheckWorker>(24, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build(),
        )
    }

    companion object {
        const val NOTIFICATION_ID = 8
        private const val PERIODIC = "update-check"

        fun installerOf(context: Context): String? = runCatching {
            val pm = context.packageManager
            if (Build.VERSION.SDK_INT >= 30) {
                pm.getInstallSourceInfo(context.packageName).installingPackageName
            } else {
                @Suppress("DEPRECATION")
                pm.getInstallerPackageName(context.packageName)
            }
        }.getOrNull()
    }
}

class UpdateCheckWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        // Fehler nicht wiederholen: Der nächste tägliche Lauf sucht erneut.
        (applicationContext as TikrApp).container.updates.check()
        return Result.success()
    }
}

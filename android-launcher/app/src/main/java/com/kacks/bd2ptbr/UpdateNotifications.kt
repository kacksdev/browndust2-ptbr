package com.kacks.bd2ptbr

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import com.kacks.bd2ptbr.core.Manifest as ModManifest
import com.kacks.bd2ptbr.core.UpdateNoticePolicy
import com.kacks.bd2ptbr.core.compareVersions
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.atomic.AtomicBoolean
import org.json.JSONObject

object UpdateNotifications {
    const val JOB_ID = 5501
    const val REQUEST_PERMISSION = 103
    const val OPEN_UPDATES = "com.kacks.bd2ptbr.OPEN_UPDATES"
    private const val CHANNEL = "translation-updates"
    private const val NOTICE_ID = 5505
    private const val PREFS = "update-notifications"
    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    fun enabled(context: Context) = prefs(context).getBoolean("enabled", false)
    private fun manager(context: Context) = context.getSystemService(NotificationManager::class.java)
    fun permitted(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return false
        val nm = manager(context)
        return nm.areNotificationsEnabled() && nm.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE
    }
    fun setEnabled(context: Context, enabled: Boolean) {
        check(prefs(context).edit().putBoolean("enabled", enabled).commit()) { "Não foi possível salvar a preferência." }
        if (enabled) ensureChannel(context) else manager(context).cancel(NOTICE_ID)
        reconcile(context)
    }
    fun reconcile(context: Context) {
        val scheduler = context.getSystemService(JobScheduler::class.java)
        if (!enabled(context) || !permitted(context)) {
            scheduler.cancel(JOB_ID)
            return
        }
        ensureChannel(context)
        if (scheduler.getPendingJob(JOB_ID) == null) {
            val job = JobInfo.Builder(JOB_ID, ComponentName(context, TranslationUpdateJob::class.java))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setRequiresBatteryNotLow(true)
                .setPersisted(true)
                .setPeriodic(6 * 60 * 60 * 1000L, 60 * 60 * 1000L)
                .build()
            check(scheduler.schedule(job) == JobScheduler.RESULT_SUCCESS) { "O Android não agendou a consulta. Tente novamente mais tarde." }
        }
    }
    private fun ensureChannel(context: Context) {
        manager(context).createNotificationChannel(NotificationChannel(CHANNEL, "Atualizações da tradução", NotificationManager.IMPORTANCE_LOW).apply {
            description = "Avisos opcionais de novos catálogos compatíveis. Sem downloads automáticos."
            setShowBadge(false)
            enableVibration(false)
            setSound(null, null)
        })
    }
    internal fun checkOnce(context: Context, stopped: AtomicBoolean): String {
        if (!enabled(context) || !permitted(context) || stopped.get()) return "disabled-or-not-permitted"
        val stateRoot = File(context.noBackupFilesDir, "mod-state")
        if (File(stateRoot, "pending.json").exists()) return "recovery-pending"
        val file = File(stateRoot, "state.json")
        if (!file.isFile || file.length() !in 1..2L*1024*1024) return "not-installed"
        val installed = ModManifest.parse(JSONObject(file.readText()).getString("manifest")).modVersion
        val client = gameIdentity(context) // Public package metadata only. No game banks or paired ADB access.
        val source = if (BuildConfig.DEBUG) context.getSharedPreferences("connection", Context.MODE_PRIVATE)
            .getString("qaFeed", BuildConfig.ANDROID_FEED)!! else BuildConfig.ANDROID_FEED
        val feed = UpdateClient(context) { _, _ -> }.feed(source)
        val release = feed.mods.filter { it.clients.any { expected -> expected.matches(client) } }
            .maxWithOrNull { a, b -> compareVersions(a.asset.version, b.asset.version) }
        val version = release?.asset?.version
        val settings = prefs(context)
        if (!UpdateNoticePolicy.shouldNotify(enabled(context), permitted(context), installed, version,
                settings.getString("lastNotifiedVersion", null)) || stopped.get()) return "nothing-new"
        ensureChannel(context)
        val open = Intent(context, MainActivity::class.java).setAction(OPEN_UPDATES)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val click = PendingIntent.getActivity(context, NOTICE_ID, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val notification = Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_translation)
            .setContentTitle("Nova tradução PT-BR disponível")
            .setContentText("Versão $version. Toque para conferir no launcher.")
            .setContentIntent(click)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_RECOMMENDATION)
            .build()
        if (stopped.get() || !enabled(context) || !permitted(context)) return "stopped"
        // A download or install may have completed during the network request.
        if (File(stateRoot, "pending.json").exists() || !file.isFile ||
            ModManifest.parse(JSONObject(file.readText()).getString("manifest")).modVersion != installed) return "state-changed"
        // Claim before posting: a process interruption must not cause repeated notices.
        check(settings.edit().putString("lastNotifiedVersion", version).commit()) { "Não foi possível registrar o aviso." }
        manager(context).notify(NOTICE_ID, notification)
        return "notified:$version"
    }
}

/** Native, bounded periodic job. Never installs, downloads a package or writes game files. */
class TranslationUpdateJob : JobService() {
    private var task: Future<*>? = null
    private var stopped = AtomicBoolean(false)
    private val executor = Executors.newSingleThreadExecutor { work -> Thread({
        try { android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND) } catch (_: SecurityException) { }
        work.run()
    }, "BD2-update-notice") }
    override fun onStartJob(params: JobParameters): Boolean {
        stopped = AtomicBoolean(false)
        val cancellation = stopped
        task = executor.submit {
            var result = "unavailable"
            try { result = UpdateNotifications.checkOnce(applicationContext, cancellation) }
            catch (_: Exception) { /* A failed optional check must not affect the game or installer. */ }
            finally {
                if (BuildConfig.DEBUG) getSharedPreferences("update-notifications", MODE_PRIVATE)
                    .edit().putString("qaLastCheck", result).apply()
                if (!cancellation.get()) jobFinished(params, false)
            }
        }
        return true
    }
    override fun onStopJob(params: JobParameters): Boolean {
        stopped.set(true)
        task?.cancel(true)
        return UpdateNotifications.enabled(this) && UpdateNotifications.permitted(this)
    }
    override fun onDestroy() { stopped.set(true); executor.shutdownNow(); super.onDestroy() }
}

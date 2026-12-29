package com.kacks.bd2ptbr

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import com.kacks.bd2ptbr.core.*
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.Executors

data class DependencyInstallState(val busy: Boolean = false, val message: String = "", val confirmation: Boolean = false, val installed: Boolean = false)

/** Installs the unmodified upstream APK. No commands, pairing credentials or game access. */
class ShizukuInstaller private constructor(private val context: Context) {
    companion object {
        const val ASSET = "dependencies/shizuku-v13.6.0.apk"
        const val PERMISSION_REQUEST = 104
        @Volatile private var instance: ShizukuInstaller? = null
        fun get(context: Context) = instance ?: synchronized(this) {
            instance ?: ShizukuInstaller(context.applicationContext).also { instance = it }
        }
    }
    private val handler = Handler(Looper.getMainLooper())
    private val observers = CopyOnWriteArraySet<(DependencyInstallState) -> Unit>()
    private val worker = Executors.newSingleThreadExecutor { task -> Thread(task, "BD2-Shizuku-installer") }
    private val prefs = context.getSharedPreferences("shizuku-install", Context.MODE_PRIVATE)
    @Volatile var state = DependencyInstallState(message = prefs.getString("message", "") ?: "")
        private set
    private var pendingConfirmation: Intent? = null
    fun observe(observer: (DependencyInstallState) -> Unit) { observers.add(observer); observer(state) }
    fun stopObserving(observer: (DependencyInstallState) -> Unit) { observers.remove(observer) }
    private fun update(value: DependencyInstallState) {
        state = value
        prefs.edit().putString("message", value.message).apply()
        handler.post { observers.forEach { it(state) } }
    }
    @Synchronized fun takeConfirmation(): Intent? = pendingConfirmation.also { pendingConfirmation = null }
    @Synchronized fun returnConfirmation(intent: Intent) { pendingConfirmation = intent }
    fun validate(file: File) {
        @Suppress("DEPRECATION")
        val flags = if(Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES or PackageManager.GET_SIGNATURES else PackageManager.GET_SIGNATURES
        val info = context.packageManager.getPackageArchiveInfo(file.absolutePath, flags)
            ?: throw IllegalArgumentException("Não foi possível conferir o instalador do Shizuku.")
        @Suppress("DEPRECATION") val signatures = if(Build.VERSION.SDK_INT >= 28) info.signingInfo?.apkContentsSigners else info.signatures
        val signers = signatures.orEmpty().map { hex(MessageDigest.getInstance("SHA-256").digest(it.toByteArray())) }.toSet()
        @Suppress("DEPRECATION") val code = if(Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()
        ShizukuApkPolicy.validate(file.length(), sha(file), info.packageName, code, signers)
        try {
            @Suppress("DEPRECATION") val installed = context.packageManager.getPackageInfo(ShizukuApkPolicy.PACKAGE, flags)
            @Suppress("DEPRECATION") val currentCode = if(Build.VERSION.SDK_INT >= 28) installed.longVersionCode else installed.versionCode.toLong()
            require(currentCode <= code) { "Você já tem um Shizuku mais recente. Abra-o e inicie o acesso." }
            @Suppress("DEPRECATION") val current = if(Build.VERSION.SDK_INT >= 28) installed.signingInfo?.apkContentsSigners else installed.signatures
            require(current.orEmpty().map { hex(MessageDigest.getInstance("SHA-256").digest(it.toByteArray())) }.toSet() == signers) {
                "O Shizuku instalado usa outra assinatura. Atualize pela mesma origem em que você o instalou."
            }
        } catch(_: PackageManager.NameNotFoundException) { /* Fresh install. */ }
    }
    @Synchronized fun install() {
        if(state.busy) return
        update(DependencyInstallState(true, "Conferindo o instalador oficial…"))
        worker.execute {
            var sessionId: Int? = null
            try {
                require(context.packageManager.canRequestPackageInstalls()) { "Autorize o BD2 PT-BR a instalar o Shizuku e tente novamente." }
                val directory = File(context.cacheDir, "shizuku-official").apply { mkdirs() }
                require(directory.usableSpace > ShizukuApkPolicy.BYTES * 2 + 16 * 1024 * 1024) { "Libere um pouco de espaço no aparelho antes de instalar o Shizuku." }
                val file = File(directory, "${ShizukuApkPolicy.HASH}.apk")
                if(!file.isFile || file.length() != ShizukuApkPolicy.BYTES || sha(file) != ShizukuApkPolicy.HASH) {
                    val temporary = File(directory, "${ShizukuApkPolicy.HASH}.partial")
                    try {
                        context.assets.open(ASSET).use { input -> FileOutputStream(temporary).use { output ->
                            val buffer = ByteArray(65536); var total = 0L
                            while(true) { val n = input.read(buffer); if(n < 0) break; total += n
                                require(total <= ShizukuApkPolicy.BYTES) { "Instalador incluído excessivo." }; output.write(buffer, 0, n) }
                            output.fd.sync()
                        } }
                        validate(temporary)
                        java.nio.file.Files.move(temporary.toPath(), file.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
                    } finally { temporary.delete() }
                }
                validate(file)
                val installer = context.packageManager.packageInstaller
                // Abandon only our previous unfinished dependency session, never an app update.
                val previous = prefs.getInt("session", -1)
                installer.mySessions.firstOrNull { it.sessionId == previous && it.appPackageName == ShizukuApkPolicy.PACKAGE }
                    ?.let { installer.abandonSession(it.sessionId) }
                val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                    setAppPackageName(ShizukuApkPolicy.PACKAGE); setSize(file.length())
                    if(Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED)
                }
                val id = installer.createSession(params); sessionId = id
                prefs.edit().putInt("session", id).apply()
                installer.openSession(id).use { session ->
                    session.openWrite("shizuku.apk", 0, file.length()).use { output ->
                        file.inputStream().use { it.copyTo(output) }; session.fsync(output)
                    }
                    val result = Intent(context, ShizukuInstallReceiver::class.java).setAction("${context.packageName}.SHIZUKU_INSTALL_RESULT")
                    val flags = PendingIntent.FLAG_UPDATE_CURRENT or if(Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
                    val callback = PendingIntent.getBroadcast(context, id, result, flags)
                    update(DependencyInstallState(true, "Aguardando a confirmação do Android…"))
                    session.commit(callback.intentSender)
                }
            } catch(error: Exception) {
                sessionId?.let { try { context.packageManager.packageInstaller.abandonSession(it) } catch(_: Exception) { } }
                update(DependencyInstallState(message = error.message ?: "Não foi possível preparar o Shizuku. Tente novamente."))
            }
        }
    }
    fun received(status: Int, confirmation: Intent?) {
        when(status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                synchronized(this) { pendingConfirmation = confirmation }
                update(DependencyInstallState(false, "Confirme Instalar na janela do Android.", confirmation != null))
            }
            PackageInstaller.STATUS_SUCCESS -> {
                prefs.edit().remove("session").apply()
                update(DependencyInstallState(message = "Shizuku instalado. Vamos iniciar o acesso.", installed = true))
            }
            else -> {
                prefs.edit().remove("session").apply()
                update(DependencyInstallState(message = if(status == PackageInstaller.STATUS_FAILURE_ABORTED)
                    "Instalação cancelada. Você pode tentar novamente quando quiser."
                    else "O Android não concluiu a instalação. Tente novamente ou use a Google Play."))
            }
        }
    }
}

class ShizukuInstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        @Suppress("DEPRECATION") val confirmation = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
        ShizukuInstaller.get(context).received(intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE), confirmation)
    }
}

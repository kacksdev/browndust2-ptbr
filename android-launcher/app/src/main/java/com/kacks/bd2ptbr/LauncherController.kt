package com.kacks.bd2ptbr

import android.Manifest as Permissions
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import com.kacks.bd2ptbr.core.*
import com.kacks.bd2ptbr.core.Bundle as ModBundle
import java.io.File
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.Executors

data class LauncherState(
    val busy: Boolean = false,
    val initialized: Boolean = false,
    val title: String = "Identificando jogo…",
    val detail: String = "Preparando o launcher",
    val percent: Int = 0,
    val client: Client? = null,
    val inspection: Inspection? = null,
    val accessReady: Boolean = false,
    val recoveryPending: Boolean = false,
    val offeredVersion: String? = null,
    val appRelease: AppRelease? = null,
    val history: String = ""
) {
    val primary get() = LauncherPolicy.primary(accessReady, recoveryPending, inspection?.installed, offeredVersion)
}

/**
 * One application-scoped worker. Activities only observe it: recreating a screen
 * cannot start a second transaction, discard progress or close its connection.
 * Process death remains covered by the engine's durable journal.
 */
class LauncherController private constructor(private val context: Context) {
    companion object {
        @Volatile private var instance: LauncherController? = null
        fun get(context: Context): LauncherController = instance ?: synchronized(this) {
            instance ?: LauncherController(context.applicationContext).also { instance = it }
        }
    }
    private val lock = Any()
    private val main = Handler(Looper.getMainLooper())
    private val observers = CopyOnWriteArraySet<(LauncherState) -> Unit>()
    private val worker = Executors.newSingleThreadExecutor { task ->
        Thread({
            try { android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND) }
            catch (_: SecurityException) { /* Scheduling is optional; keep normal operation if the platform declines. */ }
            task.run()
        }, "BD2-launcher-operation")
    }
    private val prefs = context.getSharedPreferences("connection", Context.MODE_PRIVATE)
    private val root = File(context.noBackupFilesDir, "mod-state")
    private val shizuku = ShizukuAccess(context)
    @Volatile private var closedConfirmed = false
    @Volatile var state = LauncherState()
        private set
    private var selected: ModRelease? = null
    private var bundled: Manifest? = null
    private var bundledFile: File? = null
    private var lastProgress = 0L
    val hasBundledPackage get() = (BuildConfig.DEBUG || BuildConfig.OWNER_PREVIEW) && BuildConfig.QA_BUNDLE_SHA256.isNotEmpty()

    fun observe(observer: (LauncherState) -> Unit) { observers.add(observer); observer(state) }
    fun stopObserving(observer: (LauncherState) -> Unit) { observers.remove(observer) }
    private fun update(change: (LauncherState) -> LauncherState) {
        synchronized(lock) { state = change(state) }
        main.post { val current = state; observers.forEach { it(current) } }
    }
    private fun log(message: String) = update { it.copy(history = (it.history + "\n" + message.take(1500)).takeLast(18000)) }
    private fun progress(message: String, percent: Int) {
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - lastProgress < 120 && percent != 100) return
        lastProgress = now
        update { it.copy(detail = message, percent = percent.coerceIn(0, 100)) }
    }
    private fun run(title: String, block: () -> Unit) {
        synchronized(lock) {
            if (state.busy) return
            state = state.copy(busy = true, title = title, detail = "Preparando…", percent = 0)
        }
        update { it }
        worker.execute {
            try { block() }
            catch (error: Exception) {
                val message = error.message ?: error.javaClass.simpleName
                log(message)
                update { it.copy(title = "Operação não concluída", detail = userMessage(message),
                    recoveryPending = File(root, "pending.json").exists(), accessReady = accessReady()) }
            } finally {
                shizuku.release()
                closedConfirmed = false
                update { it.copy(busy = false, initialized = true) }
            }
        }
    }
    private fun userMessage(message: String): String = when {
        message.contains("Cliente, assinatura ou ABI mudou") || message.contains("Conjunto de bancos oficiais mudou") ||
            message.contains("Fonte desconhecida") -> "O jogo mudou. Busque uma tradução compatível com a versão instalada."
        message.contains("Assinatura incompatível") -> "A atualização não corresponde a este launcher. Confira o canal de atualização."
        message.contains("Espaço", ignoreCase = true) -> "Libere espaço no aparelho antes de continuar. Os backups foram preservados."
        message.contains("Diretório oficial ausente") -> "Abra o jogo oficial e conclua os downloads. Depois confira o acesso no launcher."
        message.contains("Data/") -> "Os arquivos precisam de conferência. Mantenha o launcher instalado e consulte os detalhes."
        message.contains("/data/") || message.contains("Exception") -> "Não foi possível concluir. Consulte os detalhes da operação para conferir o motivo."
        else -> message.take(240)
    }
    fun accessStatus(): AccessStatus {
        val force = (BuildConfig.DEBUG || BuildConfig.OWNER_PREVIEW) && prefs.getBoolean("qaForceShizuku", false)
        val legacy = !force && Build.VERSION.SDK_INT <= 29 &&
            (Build.VERSION.SDK_INT < 29 || android.os.Environment.isExternalStorageLegacy())
        return if (legacy) AccessStatus(
            if (context.checkSelfPermission(Permissions.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED)
                AccessStep.READY else AccessStep.STORAGE, true) else shizuku.status()
    }
    private fun accessReady() = accessStatus().step == AccessStep.READY
    fun accessPermissionDenied() = shizuku.deniedPermanently()
    private fun backend(): GameFiles {
        requireThat(accessReady(), "Reative o acesso pelo assistente. Sua tradução e os backups foram preservados.")
        return if (accessStatus().legacy) LegacyFileOps(context) { closedConfirmed } else shizuku.files()
    }
    private fun engine() = Engine(root, backend(), BuildConfig.VERSION_NAME, ::progress)
    private fun loadBundled() {
        if (!hasBundledPackage || bundled != null) return
        // The APK signature protects this small descriptor. Full package and
        // delta validation remain mandatory when the user actually applies it.
        bundled = BundledPayload.readManifest { context.assets.open(BundledPayload.ASSET) }
    }
    private fun prepareBundledFile(): File {
        loadBundled()
        bundledFile?.let { return it }
        val file = BundledPayload.materialize(File(context.cacheDir, "bundled-qa"),
            BuildConfig.QA_BUNDLE_SHA256, BuildConfig.QA_BUNDLE_BYTES,
            { context.assets.open(BundledPayload.ASSET) },
            { count -> progress("Preparando tradução incluída", (100 * count / BuildConfig.QA_BUNDLE_BYTES).toInt()) })
        bundledFile = file
        return file
    }
    private fun offered(): String? {
        val current = state.client ?: return null
        val installed = state.inspection?.installed
        val candidates = listOfNotNull(selected?.asset?.version,
            bundled?.takeIf { it.client.matches(current) && compareVersions(BuildConfig.VERSION_NAME, it.minimum) >= 0 }?.modVersion)
        return candidates.filter { installed == null || compareVersions(it, installed) >= 0 }
            .maxWithOrNull { a, b -> compareVersions(a, b) }
    }
    private fun inspectLocal() {
        val current = try { gameIdentity(context) } catch (error: PackageManager.NameNotFoundException) {
            update { it.copy(client = null, inspection = null, offeredVersion = null, accessReady = accessReady(),
                title = "Instale o BrownDust II oficial", detail = "O launcher procura o jogo instalado pela Google Play.") }
            return
        }
        val ready = accessReady()
        val pending = File(root, "pending.json").exists()
        update { it.copy(client = current, accessReady = ready, recoveryPending = pending) }
        if (!ready || pending) {
            update { it.copy(inspection = if(!pending) cachedInspection() else null, title = if (pending) "Instalação interrompida" else "Prepare o acesso à tradução",
                detail = if (pending) "Feche o jogo e use Recuperar instalação para concluir a recuperação."
                         else "Seus registros e backups continuam salvos. O assistente mostra o que falta para conferir os arquivos.") }
            return
        }
        val inspected = engine().inspectReadOnly()
        update { it.copy(inspection = inspected, recoveryPending = false,
            title = when { inspected.issues.isNotEmpty() -> "Alguns arquivos foram alterados"
                           inspected.installed != null -> "Tradução verificada"
                           else -> "Pronto para instalar" },
            detail = if (inspected.issues.isNotEmpty()) "Use Verificar para conferir os detalhes antes de reparar."
                     else "O jogo oficial será aberto normalmente.") }
    }
    private fun cachedInspection(): Inspection? = try {
        val file=File(root,"state.json")
        if(!file.isFile || file.length() !in 1..2L*1024*1024) null
        else Manifest.parse(org.json.JSONObject(file.readText()).getString("manifest")).let {
            Inspection(it.modVersion,it.reference,it.patches.sumOf { patch->patch.changedEntries },emptyList(),File(root,"restore.json").exists())
        }
    }catch(_:Exception){null}
    fun initialize() { if (!state.initialized && !state.busy) refresh(network = !hasBundledPackage) }
    fun refresh(network: Boolean = true) = run(if (network) "Buscando atualizações…" else "Conferindo instalação…") {
        selected = null
        try { inspectLocal() } catch (error: Exception) {
            log("Conferência local: " + (error.message ?: error.javaClass.simpleName))
            update { it.copy(inspection = null, title = "Instalação precisa de conferência", detail = error.message ?: "Confira o acesso ao jogo.") }
        }
        loadBundled()
        if (network) {
            val source = if (BuildConfig.DEBUG) prefs.getString("qaFeed", BuildConfig.ANDROID_FEED)!! else BuildConfig.ANDROID_FEED
            try {
                val feed = UpdateClient(context, ::progress).feed(source)
                selected = feed.mods.filter { release ->
                    state.client?.let { current -> release.clients.any { it.matches(current) } } == true &&
                    compareVersions(BuildConfig.VERSION_NAME, release.minimum) >= 0 &&
                    (state.inspection?.installed?.let { compareVersions(release.asset.version, it) >= 0 } ?: true)
                }.maxWithOrNull { a, b -> compareVersions(a.asset.version, b.asset.version) }
                val app = feed.launcher?.takeIf { it.code > BuildConfig.VERSION_CODE && it.packageName == context.packageName }
                update { it.copy(appRelease = app) }
                if (selected == null) log("Nenhum novo pacote compatível neste canal; instalação preservada.")
            } catch (error: Exception) {
                log("Busca de atualizações: " + (error.message ?: error.javaClass.simpleName))
                update { it.copy(appRelease = null, detail = "Consulta indisponível. Verificação, remoção e restauração usam os backups locais.") }
            }
        }
        val version = offered()
        update { it.copy(offeredVersion = version, title = when {
            it.recoveryPending || !it.accessReady || it.client == null -> it.title
            version != null && it.inspection?.installed == null -> "Tradução disponível"
            version != null && compareVersions(version, it.inspection?.installed ?: version) > 0 -> "Atualização da tradução disponível"
            it.inspection?.issues?.isNotEmpty() == true -> "Alguns arquivos foram alterados"
            it.inspection?.installed != null -> "Tradução instalada"
            else -> "Aguardando pacote compatível"
        }) }
    }
    fun confirmGameClosed() { closedConfirmed = true }
    fun leftScreen() { if (!state.busy) closedConfirmed = false }
    fun recheckEnvironment() {
        if (!state.initialized || state.busy) return
        worker.execute {
            if (state.busy) return@execute
            val current = try { gameIdentity(context) } catch (_: Exception) { null }
            if (state.busy) return@execute
            if (current != state.client || accessReady() != state.accessReady) {
                selected = null
                update { it.copy(client = current, inspection = null, accessReady = accessReady(),
                    title = if (current == null) "Jogo oficial não identificado" else "O jogo ou o acesso mudou",
                    detail = "Busque atualizações para conferir a compatibilidade.", offeredVersion = null) }
            }
        }
    }
    private fun operation(title: String, action: () -> String) = run(title) {
        requireThat(closedConfirmed, "Feche o jogo antes desta operação.")
        val message = action()
        inspectLocal()
        update { it.copy(offeredVersion = offered(), title = message, detail = "Operação concluída", percent = 100) }
        log(message)
    }
    fun install() = operation("Instalando tradução…") {
        val current = gameIdentity(context)
        requireThat(state.client?.matches(current) == true, "O jogo foi atualizado. Busque um pacote compatível antes de instalar.")
        val version = offered() ?: throw java.io.IOException("Busque um pacote compatível antes de instalar.")
        val remote = selected?.takeIf { it.asset.version == version }
        val file = if (remote != null) UpdateClient(context, ::progress).download(remote.asset)
                   else prepareBundledFile()
        ModBundle.open(file).use { bundle ->
            if (remote != null) requireThat(bundle.manifest.modVersion == remote.asset.version &&
                bundle.manifest.minimum == remote.minimum && remote.clients.any { it == bundle.manifest.client }, "O pacote diverge do canal.")
            else requireThat(bundle.manifest.raw == bundled?.raw && bundle.manifest.modVersion == version,
                "O pacote incluído diverge dos metadados.")
            engine().install(bundle)
        }
        "Tradução instalada e verificada"
    }
    fun verify() = operation("Verificando tradução…") { engine().verify(); "Integridade confirmada" }
    fun remove() = operation("Removendo tradução…") { engine().remove(); "Tradução removida; originais restaurados" }
    fun restore() = operation("Restaurando versão anterior…") { engine().restore(); "Versão anterior restaurada" }
    fun recover() = operation("Recuperando instalação…") { engine().inspect(); "Instalação recuperada" }
    fun requestAccessPermission() {
        try { shizuku.requestPermission() }
        catch (error: Exception) { update { it.copy(detail = error.message ?: "Abra o Shizuku e tente novamente.") } }
    }
    private fun accessChanged() {
        if (observers.isNotEmpty() && !state.busy) refresh(network = false)
    }
    init {
        rikka.shizuku.Shizuku.addBinderReceivedListenerSticky { accessChanged() }
        rikka.shizuku.Shizuku.addBinderDeadListener { accessChanged() }
        rikka.shizuku.Shizuku.addRequestPermissionResultListener { _, _ -> accessChanged() }
    }
    fun updateApplication() = run("Preparando atualização do launcher…") {
        val release = state.appRelease ?: throw java.io.IOException("Busque atualizações antes de continuar.")
        val file = UpdateClient(context, ::progress).download(release.asset)
        AppUpdate.install(context, file, release)
        update { it.copy(title = "Atualização preparada", detail = "Confirme a instalação na janela do Android.") }
    }
}

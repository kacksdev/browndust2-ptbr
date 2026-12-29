package com.kacks.bd2ptbr

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.View
import android.view.ViewGroup
import android.widget.*
import com.kacks.bd2ptbr.core.GAME_PACKAGE
import com.kacks.bd2ptbr.core.LauncherAction

/** Native presentation only. All work and durable state belong to the controller. */
class MainActivity : Activity() {
    private val controller by lazy { LauncherController.get(this) }
    private val prefs by lazy { getSharedPreferences("connection", MODE_PRIVATE) }
    private val inkColor = Color.rgb(243, 242, 239)
    private val secondary = Color.rgb(181, 186, 193)
    private lateinit var content: LauncherScreen
    private var detailLog: TextView? = null
    private var observed = false
    private val observer: (LauncherState) -> Unit = { state ->
        if (::content.isInitialized) content.render(state)
        detailLog?.text = operationDetails(state)
    }
    private fun dp(value: Int) = (resources.displayMetrics.density * value).toInt()
    private fun text(parent: LinearLayout, value: String, size: Float = 14f, color: Int = inkColor) =
        TextView(this).apply {
            text = value; textSize = size; setTextColor(color)
            setPadding(0, dp(5), 0, dp(5)); parent.addView(this)
        }
    @Suppress("DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        if (Build.VERSION.SDK_INT >= 30) window.setDecorFitsSystemWindows(false)
        else window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
            View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        content = LauncherScreen(this, object : LauncherScreen.Actions {
            override fun primary() = primaryAction()
            override fun openGame() = openOfficialGame()
            override fun verify() = withClosedGame("Verificar instalação", "Conferir os arquivos da tradução sem baixar outro pacote.", controller::verify)
            override fun remove() = withClosedGame("Remover tradução", "Restaurar os arquivos originais preservados pelo launcher.", controller::remove)
            override fun restore() = withClosedGame("Restaurar versão anterior", "Recuperar a versão anterior compatível preservada neste aparelho.", controller::restore)
            override fun search() = controller.refresh()
            override fun updateApp() = confirmApplicationUpdate()
            override fun access() = showAccess()
            override fun details() = showDetails()
            override fun help() = showHelp()
        })
        setContentView(content)
        content.requestApplyInsets()
        if (intent.action == UpdateNotifications.OPEN_UPDATES) controller.refresh() else controller.initialize()
        try { UpdateNotifications.reconcile(this) } catch (_: Exception) { /* Optional notices do not block the launcher. */ }
        if (savedInstanceState?.getBoolean("accessGuideOpen") == true) content.post {
            if(!isFinishing && !isDestroyed) showAccess(savedInstanceState.getString("accessGuidePage"), savedInstanceState.getBoolean("accessGuideReview"))
        }
    }
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.action == UpdateNotifications.OPEN_UPDATES && !controller.state.busy) controller.refresh()
    }
    private fun openOfficialGame() {
        try {
            val intent = packageManager.getLaunchIntentForPackage(GAME_PACKAGE)
                ?: throw IllegalStateException("Instale o BrownDust II oficial primeiro.")
            controller.leftScreen()
            startActivity(intent)
        } catch (error: Exception) { message(error.message ?: "Não foi possível abrir o jogo.") }
    }
    private fun primaryAction() {
        when (controller.state.primary.action) {
            LauncherAction.ACCESS -> showAccess()
            LauncherAction.CHECK -> controller.refresh()
            LauncherAction.RECOVER -> withClosedGame("Recuperar instalação",
                "Concluir a recuperação da operação interrompida usando os backups preservados.", controller::recover)
            else -> withClosedGame("Aplicar tradução",
                "Instalar ou atualizar a tradução e verificar o resultado. Os arquivos originais serão preservados.", controller::install)
        }
    }
    private fun withClosedGame(title: String, action: String, run: () -> Unit) {
        AlertDialog.Builder(this).setTitle(title)
            .setMessage("Feche o BrownDust II antes de continuar.\n\n" + action)
            .setNegativeButton("CANCELAR", null)
            .setPositiveButton("JÁ FECHEI · CONTINUAR") { _, _ -> controller.confirmGameClosed(); run() }.show()
    }
    private fun confirmApplicationUpdate() {
        AlertDialog.Builder(this).setTitle("Atualizar o launcher")
            .setMessage("A tradução instalada será preservada. O Android pedirá sua confirmação.")
            .setNegativeButton("CANCELAR", null)
            .setPositiveButton("CONTINUAR") { _, _ ->
                if (packageManager.canRequestPackageInstalls()) controller.updateApplication()
                else startActivityForResult(AppUpdate.permissionIntent(this), 102)
            }.show()
    }
    private fun operationDetails(state: LauncherState): String = buildString {
        appendLine(state.title)
        appendLine(state.detail)
        appendLine("Aplicativo " + BuildConfig.VERSION_NAME)
        appendLine("Jogo " + (state.client?.versionName ?: "não identificado"))
        state.inspection?.let {
            appendLine("Mod " + (it.installed ?: "não instalado"))
            appendLine("Referência " + (it.reference ?: "—") + " · " + it.translated + " entradas")
            if (it.issues.isNotEmpty()) appendLine(it.issues.joinToString("\n"))
        }
        if (state.history.isNotBlank()) append("\n" + state.history)
    }
    private fun showDetails() {
        val log = TextView(this).apply {
            textSize = 13f; setTextColor(inkColor); setPadding(dp(20), dp(8), dp(20), dp(16))
            setTextIsSelectable(true); text = operationDetails(controller.state)
        }
        detailLog = log
        AlertDialog.Builder(this).setTitle("Detalhes da operação")
            .setView(ScrollView(this).apply { addView(log) }).setPositiveButton("FECHAR", null)
            .create().apply { setOnDismissListener { detailLog = null }; show() }
    }
    private fun showHelp() {
        val items = arrayOf("Sobre a tradução", "Notificações de atualização", "GitHub e suporte", "GameBanana", "Licenças", "Wi-Fi e acesso depois de instalar", "Jogo fechado, mas o aviso continua")
        AlertDialog.Builder(this).setTitle("BD2 PT-BR")
            .setItems(items) { _, which -> when (which) {
                0 -> message("Tradução comunitária gratuita e independente.\n\nNo jogo oficial, selecione Inglês para os textos. As vozes ficam à sua escolha. Os textos anteriores à entrada no jogo permanecem no original.\n\nAtualize o jogo pela Google Play. O launcher confere a compatibilidade antes de aplicar a tradução.\n\nAntes de desinstalar este aplicativo, remova a tradução por ele. Os backups ficam aqui.\n\nAplicativo " + BuildConfig.VERSION_NAME, "Sobre a tradução")
                1 -> showNotificationSettings()
                2 -> startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/kacksdev/browndust2-ptbr")))
                3 -> startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://gamebanana.com/mods/706840")))
                4 -> message(assets.open("THIRD_PARTY_NOTICES.txt").bufferedReader().use { it.readText() }, "Licenças e código")
                5 -> message("Depois de instalar a tradução, você pode sair do Wi-Fi e jogar usando 4G/5G. O jogo continua precisando de internet.\n\nParar o Shizuku também não desativa a tradução instalada. Ele só é usado para instalar, atualizar, reparar ou remover os arquivos.\n\nQuando precisar gerenciar a tradução novamente, talvez seja necessário reativar o Shizuku no Wi-Fi, principalmente após reiniciar o celular.", "Posso sair do Wi-Fi?")
                6 -> showGameCloseHelp()
            } }.setNegativeButton("FECHAR", null).show()
    }
    private fun showGameCloseHelp() {
        AlertDialog.Builder(this).setTitle("O BD2 já está fechado?")
            .setMessage("O Android pode manter um processo do BD2 em segundo plano, mesmo sem o jogo aparecer na tela ou nos aplicativos recentes. O launcher bloqueia a instalação enquanto esse processo existir.\n\n1. Toque em Abrir ajustes abaixo.\n2. Na tela do BrownDust II, toque em Forçar parada e confirme.\n3. Volte diretamente ao launcher e tente a operação novamente, sem abrir o jogo.\n\nForçar parada apenas encerra o jogo. Não use Limpar dados, Limpar armazenamento ou Desinstalar. Não é necessário refazer o Shizuku.")
            .setNegativeButton("FECHAR", null)
            .setPositiveButton("ABRIR AJUSTES") { _, _ ->
                try { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$GAME_PACKAGE"))) }
                catch (_: Exception) { message("Abra Configurações → Aplicativos → BrownDust II → Forçar parada. Depois volte ao launcher.") }
            }.show()
    }
    private fun showNotificationSettings() {
        val enabled = UpdateNotifications.enabled(this)
        val status = when {
            enabled && UpdateNotifications.permitted(this) -> "Avisos ativados."
            enabled -> "Preferência ativada; o Android está bloqueando os avisos."
            else -> "Avisos desativados."
        }
        AlertDialog.Builder(this).setTitle("Novas versões da tradução")
            .setMessage(status + "\n\nReceba um aviso discreto quando houver uma tradução mais recente compatível com o jogo instalado. A consulta é periódica; o Android escolhe o horário conforme rede e bateria.\n\nNada é baixado ou instalado automaticamente. O mesmo catálogo não será avisado repetidamente.")
            .setNegativeButton("FECHAR", null)
            .setNeutralButton("AJUSTES DO ANDROID") { _, _ ->
                startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
            }
            .setPositiveButton(if (enabled) "DESATIVAR" else "ATIVAR") { _, _ ->
                try {
                    if (enabled) UpdateNotifications.setEnabled(this, false)
                    else if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
                        requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), UpdateNotifications.REQUEST_PERMISSION)
                    else if (!UpdateNotifications.permitted(this)) message("Autorize as notificações nas configurações do Android e ative a opção novamente.")
                    else UpdateNotifications.setEnabled(this, true)
                } catch (error: Exception) { message(error.message ?: "Não foi possível configurar os avisos.") }
            }.show()
    }
    private fun input(parent: LinearLayout, hint: String, value: String = "", numeric: Boolean = false) =
        EditText(this).apply {
            this.hint = hint
            setText(value)
            setTextColor(inkColor)
            setHintTextColor(secondary)
            isSingleLine = true
            if (numeric) inputType = InputType.TYPE_CLASS_NUMBER
            parent.addView(this, ViewGroup.LayoutParams(-1, -2))
        }
    private var accessDialog: GuidedAccessDialog? = null
    private fun showAccess(page: String? = null, review: Boolean = false) {
        accessDialog?.dismiss()
        accessDialog=GuidedAccessDialog(this,controller,page,review).also { it.show() }
    }
    override fun onSaveInstanceState(outState: Bundle) {
        accessDialog?.takeIf { it.isShowing }?.let {
            outState.putBoolean("accessGuideOpen", true)
            outState.putString("accessGuidePage", it.currentPage)
            outState.putBoolean("accessGuideReview", it.reviewing)
        }
        super.onSaveInstanceState(outState)
    }
    override fun onDestroy() {
        accessDialog?.dismiss()
        super.onDestroy()
    }
    private fun message(value: String, title: String = "BD2 PT-BR") {
        AlertDialog.Builder(this).setTitle(title).setMessage(value).setPositiveButton("FECHAR", null).show()
    }
    override fun onStart() {
        super.onStart()
        controller.observe(observer)
        observed = true
    }
    override fun onResume() {
        super.onResume()
        controller.recheckEnvironment()
        accessDialog?.onHostResumed()
        try { UpdateNotifications.reconcile(this) } catch (_: Exception) { /* Respect permission changes made in Android settings. */ }
    }
    override fun onStop() {
        if (observed) controller.stopObserving(observer)
        observed = false
        super.onStop()
    }
    override fun onPause() { super.onPause(); controller.leftScreen() }
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 101) controller.refresh(network = false)
        if (requestCode == UpdateNotifications.REQUEST_PERMISSION) {
            if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
                try { UpdateNotifications.setEnabled(this, true) }
                catch (error: Exception) { message(error.message ?: "Não foi possível agendar os avisos.") }
            } else message("A permissão não foi concedida. Os avisos continuam desativados.")
        }
    }
    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 102) {
            if (packageManager.canRequestPackageInstalls()) controller.updateApplication()
            else message("A atualização precisa da autorização do Android. Sua tradução foi preservada.")
        }
        if (requestCode == ShizukuInstaller.PERMISSION_REQUEST) accessDialog?.onInstallPermissionReturned()
    }
}

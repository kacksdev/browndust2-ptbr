package com.kacks.bd2ptbr.core

enum class GuidePhase { STORAGE, INSTALL, START, AUTHORIZE, READY }
enum class GuideAction { NONE, STORAGE, INSTALL, WIFI, ABOUT, DEVELOPER, SHIZUKU, WIRELESS, NOTIFICATIONS, AUTHORIZE, FINISH, COMPUTER }
data class GuidePage(
    val id: String, val part: Int, val title: String, val instruction: String,
    val expected: String, val screen: String, val rows: List<String>, val highlight: Int,
    val action: GuideAction = GuideAction.NONE, val button: String = ""
)

/** Presentation only: browsing a slide never grants access or marks setup complete. */
object AccessGuide {
    fun pages(api: Int, manufacturer: String): List<GuidePage> {
        val samsung = manufacturer.equals("samsung", true)
        val developerRoute = if (samsung)
            "Abra Sobre o telefone → Informações do software. Toque 7 vezes em Número de compilação. Se o Android pedir seu PIN, informe apenas na tela do sistema."
        else "Em Sobre o telefone, procure Número da versão ou Número de compilação e toque 7 vezes. Em Xiaomi/POCO, procure Versão do SO ou da MIUI. Os nomes variam por marca."
        val prepare = listOf(
            GuidePage("overview", 0, "Vamos preparar o acesso", "São três partes. Você pode deslizar para os lados, usar Voltar e Próximo ou fechar e continuar depois.",
                "Nenhum arquivo do jogo será alterado durante este guia.", "BD2 PT-BR", listOf("1  Instalar Shizuku", "2  Iniciar o acesso", "3  Autorizar o launcher"), 0),
            GuidePage("install", 1, "Instale o Shizuku oficial", "O instalador oficial já acompanha este launcher. Toque abaixo; não é preciso procurar um APK nem baixar outro arquivo.",
                "O Android mostrará o nome Shizuku e pedirá sua confirmação.", "Instalar aplicativo", listOf("Shizuku", "Deseja instalar este app?", "Instalar"), 2, GuideAction.INSTALL, "Instalar Shizuku"),
            GuidePage("install-permission", 1, "Autorize a instalação pelo launcher", "O Android pode pedir autorização para o BD2 PT-BR instalar o Shizuku. Abra os ajustes abaixo, ative Permitir desta fonte e volte pelo botão Voltar do celular.",
                "Essa permissão autoriza o instalador. Ela não libera a pasta do jogo.", "Instalar apps desconhecidos", listOf("BD2 PT-BR", "Permitir desta fonte", "Depois, volte ao launcher"), 1, GuideAction.INSTALL, "Abrir autorização do Android"),
            GuidePage("install-confirm", 1, "Confirme a instalação do Shizuku", "Toque em Instalar agora e confirme Instalar na janela do Android. Aguarde terminar e volte ao BD2 PT-BR. Se aparecer Abrir, você também pode abrir o Shizuku por ali.",
                "O launcher reconhece o Shizuku instalado e libera a próxima parte.", "Instalar aplicativo", listOf("Shizuku", "Instalar", "Instalação concluída"), 1, GuideAction.INSTALL, "Instalar agora")
        )
        val wireless = listOf(
            GuidePage("wifi", 2, "Conecte o celular ao Wi-Fi", "Para iniciar o acesso sem cabo, use uma rede Wi-Fi. Mantenha o celular conectado enquanto faz o pareamento e inicia o Shizuku.",
                "O Wi-Fi deve aparecer conectado nas configurações.", "Internet / Wi-Fi", listOf("Wi-Fi ativado", "Sua rede · Conectado", "Outras redes"), 1, GuideAction.WIFI, "Abrir Wi-Fi"),
            GuidePage("developer", 2, "Libere as opções do desenvolvedor", developerRoute,
                "O Android avisará que o modo desenvolvedor foi ativado. Se já estiver ativo, avance.", "Sobre o telefone", if(samsung) listOf("Informações do software", "Número de compilação", "Toque 7 vezes") else listOf("Informações do software", "Número da versão / compilação", "Toque 7 vezes"), 1, GuideAction.ABOUT, "Abrir informações do celular"),
            GuidePage("usb", 2, "Ative a depuração USB", "Abra Opções do desenvolvedor e ative Depuração USB. Confirme a mensagem do Android. Não é necessário ativar todas as opções desse menu.",
                "A chave Depuração USB ficará ligada.", "Opções do desenvolvedor", listOf("Opções do desenvolvedor · Ativadas", "Depuração USB", "Depuração sem fio / por Wi-Fi"), 1, GuideAction.DEVELOPER, "Abrir opções do desenvolvedor"),
            GuidePage("pairing", 2, "No Shizuku, toque em Pareamento", "Abra o Shizuku. Na seção de depuração sem fio, toque em Pareamento. Se ele pedir permissão para mostrar notificações, permita: é por elas que você enviará o código.",
                "O Shizuku ficará procurando o serviço de pareamento.", "Shizuku", listOf("Shizuku não está em execução", "Começar via depuração sem fio", "Pareamento", "Começar"), 2, GuideAction.SHIZUKU, "Abrir Shizuku"),
            GuidePage("wireless", 2, "Ative a depuração sem fio", "Nas opções do desenvolvedor, entre em Depuração sem fio, Depuração por Wi-Fi ou Depuração sem fios. Ative a chave e confirme o acesso à sua rede, se o Android perguntar.",
                "Abra a própria linha do menu, além de ligar a chave.", "Depuração sem fio", listOf("Usar depuração sem fio", "Parear dispositivo com código", "Dispositivos pareados"), 0, GuideAction.WIRELESS, "Abrir depuração sem fio"),
            GuidePage("code", 2, "Escolha o pareamento por código", "Toque em Parear dispositivo com código de pareamento. Não escolha a opção de QR code. O Android mostrará seis números; deixe essa janela aberta.",
                "Use os números exibidos no seu celular, não um código de exemplo.", "Depuração sem fio", listOf("Parear com QR code", "Parear dispositivo com código", "Código de pareamento: ••••••"), 1, GuideAction.WIRELESS, "Voltar à depuração sem fio"),
            GuidePage("notification", 2, "Envie os seis números ao Shizuku", "Com a janela do código ainda aberta, puxe as notificações do topo da tela. Na notificação do Shizuku, toque em Inserir código de pareamento, digite os seis números e envie.",
                "Aguarde a confirmação de pareamento. Se o código expirar, gere outro.", "Notificações", listOf("Shizuku · Serviço encontrado", "Inserir código de pareamento", "Seu código: ••••••   Enviar"), 1, GuideAction.NOTIFICATIONS, "Se a notificação não aparecer"),
            GuidePage("start", 2, "Volte ao Shizuku e toque em Começar", "Depois de parear, volte ao Shizuku e toque em Começar (ou Iniciar), na seção de depuração sem fio. Espere o início terminar e retorne ao BD2 PT-BR.",
                "No topo do Shizuku deve aparecer: Shizuku em execução.", "Shizuku", listOf("Shizuku não está em execução", "Pareamento", "Começar", "Depois: Shizuku em execução"), 2, GuideAction.SHIZUKU, "Abrir Shizuku")
        )
        val computer = listOf(GuidePage("computer", 2, "Este Android precisa de um computador", "Se o acesso comum não estiver disponível no Android 10 ou anterior, o Shizuku precisa ser iniciado com ajuda de um computador. O pareamento sem fio só está disponível a partir do Android 11.",
            "Use o guia oficial para a inicialização por cabo. Seus backups continuam preservados.", "Shizuku", listOf("Comece conectando-se a um computador", "Ler a ajuda", "Ver o comando"), 1, GuideAction.COMPUTER, "Abrir guia oficial por cabo"))
        return prepare + (if(api >= 30) wireless else computer) + listOf(
            GuidePage("authorize", 3, "Autorize o BD2 PT-BR", "Com o Shizuku em execução, toque abaixo. Na janela do Shizuku, confira o nome BD2 PT-BR e escolha Permitir o tempo todo. O launcher identifica a autorização automaticamente.",
                "Se você negou antes, abra Aplicativos autorizados no Shizuku e permita o BD2 PT-BR.", "Permissão do Shizuku", listOf("BD2 PT-BR", "Permitir o tempo todo", "Negar"), 1, GuideAction.AUTHORIZE, "Autorizar BD2 PT-BR"),
            GuidePage("done", 3, "Acesso pronto", "Feche o jogo e instale a tradução. Depois, abra o BD2 oficial com os textos em Inglês. Após reiniciar o celular, talvez seja preciso iniciar o Shizuku novamente apenas para gerenciar a tradução.",
                "Após instalar, você pode sair do Wi-Fi e jogar no 4G/5G. A tradução não depende do Shizuku durante a jogatina.", "BD2 PT-BR", listOf("Acesso autorizado", "Instalar tradução", "Abrir jogo oficial"), 0, GuideAction.FINISH, "Voltar ao launcher")
        )
    }
    fun firstPage(phase: GuidePhase, api: Int, completedBefore: Boolean, remembered: String?): String = when(phase) {
        GuidePhase.STORAGE -> "storage"
        GuidePhase.INSTALL -> remembered?.takeIf { it in setOf("install", "install-permission", "install-confirm") } ?: "install"
        GuidePhase.AUTHORIZE -> "authorize"
        GuidePhase.READY -> "done"
        GuidePhase.START -> {
            val available = pages(api, "").filter { it.part == 2 }.map { it.id }
            when {
                remembered in available -> remembered!!
                completedBefore && api >= 30 -> "start"
                api >= 30 -> "wifi"
                else -> "computer"
            }
        }
    }
}

object ShizukuApkPolicy {
    const val PACKAGE = "moe.shizuku.privileged.api"
    const val VERSION = "13.6.0.r1086.2650830c"
    const val CODE = 1086L
    const val BYTES = 2571773L
    const val HASH = "6e273ab0e991c4e79bc8b1bbb9b9dd739ccac1a8712a541a214078886b7b790f"
    const val SIGNER = "268b5590e868fb08bae7e0ac413564cd1ff88f5ccff74af9dbd0dc918e30db30"
    fun validate(bytes: Long, hash: String, packageName: String, code: Long, signers: Set<String>) {
        require(bytes == BYTES && hash == HASH) { "O instalador incluído não passou na conferência." }
        require(packageName == PACKAGE && code == CODE && signers == setOf(SIGNER)) { "A identidade do Shizuku oficial não foi confirmada." }
    }
}

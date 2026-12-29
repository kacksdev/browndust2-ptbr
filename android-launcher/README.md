# Launcher BD2 PT-BR Android

Aplicativo Kotlin nativo, sem Compose, para o jogo oficial da Google Play.
Usa Shizuku guiado quando o acesso comum não está disponível e inclui seu
instalador oficial não modificado. Mod e launcher têm versões independentes:
tradução0.5.5 e aplicativo0.2.8.

## Compilação de produção

Em PowerShell7, defina `JAVA_HOME` e `ANDROID_HOME` e execute nesta pasta:

```powershell
./tools/Build-PrivateRelease.ps1 -OutputDirectory ../saida-android -GradleExecutable ./gradlew.bat
```

O script executa testes e lint e preserva a assinatura fora do checkout.
Cada desenvolvedor deve usar sua própria chave; a chave oficial não é
distribuída. Atualizações precisam manter pacote e assinatura anteriores.
A produção usa `com.kacks.bd2ptbr`, sem tradução incluída no APK, e consulta
`https://raw.githubusercontent.com/kacksdev/browndust2-ptbr/main/updates/android/stable.json`.
O canal é ativado somente na publicação aprovada pelo mantenedor.

## Build reproduzível

JDK17; AGP8.13.2; Gradle8.13; Kotlin2.3.10; compile/targetSDK36; minSDK26; BuildTools37.0.0. Instale SDK fora do checkout, aponte `sdk.dir` em `local.properties` (ignorado) ou `ANDROID_HOME` apenas para o processo. Não executar ADB para compilar.

Artefatos oficiais usados nesta sessão:

- Gradle: https://services.gradle.org/distributions/gradle-8.13-bin.zip — SHA256 `20f1b1176237254a6fc204d8434196fa11a4cfb387567519c61556e8710aed78` (wrapper também verifica).
- WrapperJAR8.13: SHA256 `81a82aaea5abcc8ff68b3dfcb58b3c3c429378efd98e7433460610fecd7ae45f`.
- SDKPlatform36r02: https://dl.google.com/android/repository/platform-36_r02.zip — SHA1 Google `2c1a80dd4d9f7d0e6dd336ec603d9b5c55a6f576`, publicado em repository2-1.xml.
- BuildTools37.0.0 oficial já obtido e copiado; PlatformTools37.0.3 já conferido foi copiado ao SDK isolado para satisfazer metadados AGP. A compilação não inicia ADB. Os testes reais no BlueStacks usam o SDK separadamente e mantêm recibos em `docs/ANDROID_NOTEBOOK_RESUME.md`.
- Shizuku API e Provider13.1.5, Maven Central, MIT. O instalador oficial do
  Shizuku13.6.0 acompanha o APK e pede confirmação normal do Android.
  Fontes, origem e licenças em `SOURCES.md` e assets.

No Windows/PowerShell7, `./tools/Build-Qa.ps1` prepara uma chave **somente QA** persistente em `%LOCALAPPDATA%/Kacks/BD2PTBR/qa-signing`, senha cifrada por DPAPI para o usuário atual e pasta com ACL restrita. Depois executa build debug, testes JVM e lint. Essa chave é mantida para futuras atualizações de `com.kacks.bd2ptbr.qa`; não copie para Git nem publique senha/chave. `gradlew.bat :app:assembleDebug :app:testDebugUnitTest :app:lintDebug` também funciona com a debug key padrão da máquina, mas prefira o script para QA durável.

APK QA: `app/build/outputs/apk/debug/app-debug.apk`. Relatórios em `app/build/reports`.
Use `-Minify` para testar R8 e redução de recursos com o mesmo certificado QA.
Sem `-BundledPayload`, o aplicativo baixa o pacote por um canal compatível.

Release: `com.kacks.bd2ptbr`, sem fallback debug. `tools/Build-PrivateRelease.ps1`
mantém uma chave de produção separada em `%LOCALAPPDATA%/Kacks/BD2PTBR/release-signing`,
com ACL restrita e senha protegida por DPAPI. A primeira execução cria a chave;
as seguintes a reutilizam e recusam identidade diferente ou arquivos incompletos.
O script exige `-OutputDirectory` novo e `-GradleExecutable`, executa testes/lint,
confere assinatura, pacote e ausência do catálogo QA e congela um recibo local.
Ele não instala, publica ou envia nada. A assinatura0.2.3 já foi criada; não
regenerar. Chave/senha ficam fora do Git; planejar cópia privada recuperável antes
de trocar Windows/aparelho de desenvolvimento. QA e release têm pacotes distintos.

### Build no notebook

`Build-Qa.ps1` limita o Gradle a dois workers e desativa tarefas paralelas. O compilador Kotlin usa o processo do Gradle para evitar uma JVM adicional. Use `-MaxWorkers 1` quando o HDD estiver ocupado pelo emulador. Para reutilizar a distribuição Gradle restaurada, sem baixar outra cópia pelo wrapper, informe `-GradleExecutable 'CAMINHO/gradle-8.13/bin/gradle.bat'`. Sem essa opção, o wrapper verificado continua sendo usado. Aponte `JAVA_HOME` para o JDK17 e `ANDROID_HOME` para o SDK36 apenas no processo de build; caminhos antigos do PC não precisam ser recriados.

Os relatórios do builder preservam os caminhos originais como evidência. Ao empacotar cópias restauradas em outra unidade, use `tools/android_payload.py build --source-root ORIGINAIS --target-root BANCOS_GERADOS` além dos argumentos existentes. Cada pasta deve conter `Data/`. As duas opções são obrigatórias em conjunto; caminhos permitidos, tamanhos e hashes continuam sendo conferidos, sem reescrever os recibos. Esses caminhos são de arquivos de trabalho, nunca da instalação do jogo.

`Build-Qa.ps1 -BundledPayload PACOTE.zip` inclui um único pacote de dados no APK debug, com tamanho e SHA-256 fixados no build. A opção é exclusiva de QA. O runner debug oferece `bundlecheck` para conferir a materialização e `installbundled` para instalar pelo motor transacional normal, com jogo fechado confirmado e cliente correspondente. Os mesmos controles de fontes, deltas, backups e recuperação continuam ativos. O pacote de produção não incorpora esse atalho de laboratório.

## Experimento de exibição PT-BR

`tools/android_typography.py` deriva uma candidata de laboratório a partir do SHA-256 exato do catálogo base. Acrescenta um único envelope TMP com a fonte registrada `notosanscjkkr-medium sdf` aos textos com caracteres PT-BR; preserva o texto inteiro, placeholders, tags existentes e palavras contíguas para busca. Intro e valores que já controlam fonte, estilo ou `noparse` ficam fora dessa transformação. O catálogo editorial original permanece imutável. A ferramenta não instala arquivos nem aprova qualidade visual geral.

Execute `python tools/test_android_typography.py` na raiz do repositório. Para derivar dados, use `python tools/android_typography.py --candidate CANDIDATA.jsonl --output PASTA_NOVA --expected-sha256 SHA256_DA_BASE`. Saída existente, fonte divergente, registros inválidos ou chaves duplicadas são recusados; falhas não geram recibo de sucesso. O builder e a reextração independente continuam obrigatórios antes de instalar. A fonte passou em amostras de menus na2.41.13; estilos e textos longos ainda exigem QA. Consulte `../docs/ANDROID_NOTEBOOK_RESUME.md`.

## Uso e limites

### Interface vertical e horizontal

A tela principal usa a mesma imagem do launcher PC. No vertical, a personagem
fica centralizada acima do painel de ações; no horizontal, a imagem inteira é
preservada e as ações ficam em duas colunas de um único painel. Proporção, margens, barras do sistema
e recortes de tela são tratados sem esticar a imagem. A tela principal não tem
rolagem: estado, versões, progresso, ação principal, abrir jogo, buscar atualização,
verificar, remover e versão anterior ficam visíveis. Ajuda, acesso e detalhes
abrem janelas separadas; textos técnicos e licenças não ocupam o painel principal.

O fundo é um bitmap nativo compartilhado entre recriações da tela, com preferência
por RGB565 e gradientes estáticos. Não usa WebView, vídeo, blur ou temporizador de
animação do fundo. Isso descreve a implementação; custos de memória e abertura
precisam ser medidos, sem presumir impacto zero. A distribuição separa aplicativo
e dados. Uma build QA pode incluir um pacote de teste por `-BundledPayload`.
Nesse caso, a candidata consulta apenas o manifesto limitado desse pacote;
o SHA-256 completo e todos os deltas continuam sendo validados antes de aplicar
ou reparar. O fluxo de acesso e a tradução foram avaliados em aparelho físico; consulte os limites nas notas da Release.

### Instalação e acesso

Em Configurações → Idioma do jogo, selecione **Inglês** para exibir a tradução,
como no PC. O idioma das vozes fica à escolha do jogador. Esta candidata abre
o jogo oficial; os textos anteriores à entrada no jogo permanecem no original.

Android até10: o acesso comum só é usado se o sistema disponibilizar o
armazenamento legado e o usuário conceder a permissão. O aplicativo não presume
acesso apenas pela versão do Android. Uma lista vazia de processos no UID do
launcher não prova que o jogo esteja fechado; a confirmação continua obrigatória.
Um único botão principal oferece instalar, atualizar ou reparar conforme o estado.
Verificação, remoção e restauração continuam disponíveis separadamente.

Sem armazenamento legado disponível: o assistente orienta instalar, iniciar e
autorizar o Shizuku. No Android11+, o pareamento é feito no próprio Shizuku com
Depuração sem fio e Wi-Fi; nosso launcher não tem campos de IP, porta ou código.
Após reiniciar o aparelho, pode ser necessário iniciar o Shizuku novamente para
gerenciar a tradução. O acesso não é necessário durante a jogatina. Em aparelhos
antigos sem acesso comum, iniciar Shizuku pode exigir um computador. O teste de
pareamento físico no Android moderno continua separado da qualificação API28.

As operações usam um controlador no contexto do aplicativo. A interface observa o estado e pode ser recriada sem iniciar outra transação ou fechar a conexão em uso. Isso não garante execução ilimitada em segundo plano: se o Android encerrar o processo, o journal preserva a recuperação. A conferência inicial não grava nos arquivos do jogo; uma operação interrompida aparece como Recuperar instalação e exige confirmação com o jogo fechado.

O serviço Shizuku usa Binder/AIDL e descritores de arquivo, limitado aos catálogos
declarados do BD2. Não oferece execução de comandos arbitrários. Revalida caminho,
origem e jogo fechado, usa estágio no destino com sincronização e renomeação
atômica e confere o resultado. `.gamedata_filelist` é somente leitura. O serviço
do launcher é encerrado após a operação; não é um componente dentro do jogo.

O motor mantém backups originais imutáveis/hashados e snapshots por transação no armazenamento privado. Journal é gravado antes de qualquer banco. Cada arquivo usa estágio no mesmo diretório, hash/reconferência e substituição; **não existe atomicidade entre todos os bancos**. Morte de processo exige voltar ao aplicativo com jogo fechado/acesso restabelecido; recuperação é avaliada antes de operação seguinte. Fonte externa desconhecida, backup corrompido ou mudança oficial de cliente bloqueiam em vez de sobrescrever. Repair preserva o último ponto bom. Não apague dados do launcher enquanto depender de backups para remover/restaurar. Backups antigos não são limpos automaticamente nesta candidata.

Verificar/remover/restaurar funcionam localmente com acesso e estado preservados. Instalar/reparar exigem consulta válida do canal; o cache é reaproveitado apenas por tamanho/hash. Falha de rede não altera bancos. Consulta não baixa automaticamente. A atualização APK compara assinatura do arquivo com o launcher **instalado**, valida pacote/versão/hash e exige confirmação normal do Android. Não há promessa de rollback automático de versão APK.

## Feed Android e pacotes

Release aceita somente HTTPS, feed fixo `https://raw.githubusercontent.com/kacksdev/browndust2-ptbr/main/updates/android/stable.json`, assets no repositório oficial e redirects GitHub explicitamente permitidos. SHA256 é integridade, não assinatura independente de catálogo. Uma conta publicadora comprometida não é coberta por esse modelo de confiança. O manifesto/delta é o contrato `ANDROID_PRODUCT_CONTRACT.md` externo, não o contrato PC.

```json
{"schema":1,"platform":"android","releases":[{"modVersion":"0.1.0","minimumLauncherVersion":"0.1.0","url":"https://github.com/kacksdev/browndust2-ptbr/releases/download/EXEMPLO/mod.zip","bytes":123,"sha256":"64hex","clients":[{"versionName":"2.41.12","versionCode":241012,"signerSha256":"64hex","abi":"arm64-v8a","backend":"il2cpp","integrationProfile":"perfil-qualificado"}]}],"launcher":null}
```

`launcher`, se presente: `version` (versionName exato APK), `versionCode`, `packageName`, `url`, `bytes`, `sha256`, `signerSha256`. APK QA deve declarar pacote `.qa`, versão maior e mesma chave QA. Release deve declarar pacote sem `.qa` e mesma assinatura release instalada.

Debug permite endpoint **HTTP loopback** (127.0.0.1/localhost) no botão CANAL DE
TESTE do assistente de acesso. Release não exibe esse campo e recusa HTTP,
inclusive loopback. Debug não relaxa assinatura APK nem validação de bancos,
ZIPs e deltas. Um servidor local pode entregar os artefatos reais nos testes;
ele não substitui o motor de instalação nem seu resultado.

## Qualificação atual e pendências

Os **38 testes JVM** cobrem deltas, ZIPs, caminhos, perfis de cliente, transações,
backups, recuperação, armazenamento atômico, downloads e assinaturas APK. A
build minificada0.2.2 passou com lint0erros/22avisos. R2 corrigida aplicada pela UI:
90/90 arquivos exatos antes e após abrir/sair do jogo oficial. Restauração real
R2→R1→R2 pelo Shizuku também passou, com90/90 hashes em cada estado. Instalação
do APK por SDK e autoupdate por PackageInstaller são provas distintas; consultar
o [estado vigente](../docs/ANDROID_GUIDED_ACCESS_STATUS.md) antes de distribuir.

A fonte passou em amostras de menu, Códice, Histórias Cotidianas, Glossário e busca;
isso não aprova todos os estilos/dispositivos nem mede desempenho no telefone.
Ainda são necessários testes físicos de acesso e notificações Android13+,
retrato/paisagem e avaliação do mantenedor. Textos da abertura ficam no original
conforme autorização do usuário; o banco Intro oficial é preservado porque o jogo
reverteu a versão traduzida. Ver [pendências da0.5.5](../docs/V055_REMAINING_WORK.md).

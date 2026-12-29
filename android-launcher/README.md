# Launcher BD2 PT-BR para Android

Aplicativo Kotlin nativo para instalar e gerenciar a tradução no cliente oficial
da Google Play. O jogo, a tradução e o launcher têm versões independentes.

## Requisitos de compilação

- JDK 17, Android SDK 36 e Build Tools 37.0.0.
- Gradle 8.13, Android Gradle Plugin 8.13.2 e Kotlin 2.3.10, fixados no projeto.
- Dependências de terceiros descritas em [SOURCES.md](./SOURCES.md).

Configure `JAVA_HOME` e `ANDROID_HOME`, ou um `local.properties` local com `sdk.dir`.
Execute nesta pasta:

```powershell
./gradlew.bat :app:testReleaseUnitTest :app:lintRelease
```

Para gerar um APK assinado próprio no Windows com PowerShell 7:

```powershell
./tools/Build-PrivateRelease.ps1 -OutputDirectory ../saida-android -GradleExecutable ./gradlew.bat
```

Use uma pasta de saída nova e sua própria chave. O script preserva a chave fora
do checkout e confere a assinatura do APK. As chaves oficiais não são distribuídas;
uma compilação própria não substitui o aplicativo oficial com outra assinatura.

## Integração e acesso

A integração mantém o cliente original, o login e a atualização oficial do jogo.
O acesso comum aos arquivos é usado quando disponível. Nos sistemas que protegem
a pasta do jogo, o launcher utiliza o Shizuku com autorização do usuário.
O instalador oficial não modificado do Shizuku está incluído com suas licenças.

O serviço de acesso existe apenas durante as operações. O launcher e o Shizuku
não precisam permanecer abertos para jogar com a tradução já instalada.

## Integridade e recuperação

Antes de alterar arquivos, o motor confere a identidade do cliente, a lista de
arquivos de origem e seus hashes. Os deltas são preparados a partir de originais
verificados. Arquivos desconhecidos e backups inválidos bloqueiam a operação.

As operações usam bloqueio de concorrência, registro de transação, cópias de
recuperação e reconferência antes da substituição. Cada arquivo é substituído
separadamente; não há garantia de atomicidade simultânea entre todos os bancos.
Após uma interrupção, preserve os dados do launcher para permitir a recuperação.

## Atualizações

O canal Android usa HTTPS e as Releases oficiais do projeto. O download confere
tamanho e SHA-256. Uma atualização do APK também precisa corresponder ao pacote,
à versão e à assinatura instalada. Traduções e APKs exigem confirmação do usuário.

As notificações são opcionais e agendadas pelo Android, respeitando permissões,
rede e bateria. Elas consultam novidades compatíveis e não instalam arquivos.

## Uso e compatibilidade

Use Inglês para os textos do jogo. A dublagem é independente. A abertura Android
permanece no idioma original. Atualizações oficiais podem exigir outro pacote
de tradução; não force arquivos de uma base anterior.

Consulte o [guia de instalação](https://github.com/kacksdev/browndust2-ptbr/blob/main/docs/INSTALACAO.md)
e os [clientes compatíveis](https://github.com/kacksdev/browndust2-ptbr/releases/latest).

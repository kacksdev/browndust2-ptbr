# Fontes e licenças

## Imagem do launcher

`app/src/main/res/drawable-nodpi/launcher_background.png` é a mesma imagem já
usada no launcher PC, copiada de `installer/BD2PTBR.Installer/Assets/installer-background.png`
por solicitação do usuário. SHA-256 da fonte: `5d1332c94be5828720cf84e7ae879b5856a141d26260f75b72f3807294c2cb89`.
O aplicativo faz somente enquadramento na exibição, sem gerar outra ilustração.
A arte e os créditos NEOWIZ/GAMFS não são relicenciados pela licença do código.

O ícone adaptativo reutiliza `installer/BD2PTBR.Installer/Assets/kacks-hub-icon.png`,
o Glutti em preto e branco, com esboço clean e K na língua aprovado pelo usuário, sem alterar a imagem,
em `app/src/main/res/drawable-nodpi/project_mark.png`. SHA-256 da fonte:
`f3b2cb7dbf01c43b98237edfa8eb23d1bbdab1beb7bb3768724fb5867ae682e4`.
O enquadramento é feito pelos recursos nativos do Android. O antigo **K no
quadrado** está em desuso e não deve ser reutilizado; ver a
[identidade vigente](../assets/brand/README.md).

## Bibliotecas atuais

Shizuku API e Provider13.1.5 são dependências Maven Central sob MIT:
https://github.com/RikkaApps/Shizuku-API. Licença integral no APK em
app/src/main/assets/licenses/shizuku-api-MIT.txt.

O APK oficial **não modificado** `Shizuku13.6.0.r1086.2650830c`, fornecido por
RikkaApps em https://github.com/RikkaApps/Shizuku/releases/tag/v13.6.0,
acompanha o launcher como `assets/dependencies/shizuku-v13.6.0.apk` (2.571.773bytes).
SHA256: `6e273ab0e991c4e79bc8b1bbb9b9dd739ccac1a8712a541a214078886b7b790f`.
Certificado oficial SHA256: `268b5590e868fb08bae7e0ac413564cd1ff88f5ccff74af9dbd0dc918e30db30`.
Identidade e assinatura conferidas com apksigner37.0.0; não compilamos o Shizuku,
não alteramos seu manifesto e não substituímos sua assinatura. O APK será
instalado como aplicativo separado, com confirmação normal do Android.
Licença e condições da tag correspondente preservadas ao lado desse recurso;
a restrição de distribuir uma compilação própria do Shizuku é respeitada.
O ícone e a identidade do launcher BD2 continuam sendo os do projeto.

As telas do guia são esquemas próprios desenhados com controles/Canvas nativos,
identificados como ilustrações. Não são capturas de aparelhos reais. O blur usa
uma única amostra pequena da própria janela do launcher, nunca de outro app;
é descartado ao fechar o assistente. Não há captura de PIN ou código de pareamento.

O launcher e seu serviço AIDL estão integralmente neste módulo, sob Apache-2.0.
O serviço aceita apenas os caminhos de catálogo definidos em core/Contract.kt.
Não expõe comandos arbitrários nem caminhos de contas/dados privados.
Recompilar: JDK17, SDK36/build-tools37 e Gradle8.13, conforme tools/Build-Qa.ps1.
Pode-se assinar a compilação própria com outra chave; o Android não a instala
sobre uma candidata de assinatura diferente. Preserve os backups antes de trocar.

A integração anterior com LibADB/SPAKE2/Conscrypt/BouncyCastle e os respectivos
fontes/licenças continuam no histórico Git (af8217b). Essas bibliotecas e os ZIPs
de fonte SPAKE2 foram retirados da candidata atual, pois o pareamento agora é
realizado pelo aplicativo Shizuku. Alguns textos históricos de licença permanecem
no diretório licenses por transparência.

As fontes e os materiais de build correspondentes acompanham o pacote
`BD2PTBR-Codigo-Fonte-0.5.5.zip`. A distribuição usa o pacote permanente
`com.kacks.bd2ptbr`; compilações de desenvolvimento usam outra identidade.
O código-fonte não inclui chaves privadas, dados pessoais nem arquivos do jogo.

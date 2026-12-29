# Compilação e testes

## Requisitos

Windows x64, PowerShell 7, Python 3.12 e SDK .NET 8 ou posterior. Para compilar o plugin, prepare as referências de uma instalação legítima local com BepInEx; as DLLs do jogo não são publicadas neste repositório.

```powershell
pwsh -File tools/Prepare-References.ps1 -GameRoot "D:\Jogos\BrownDust2_10000002"
python tools/audit_public_catalog.py
$catalog = Get-Content catalog/manifest.json -Raw | ConvertFrom-Json
dotnet run --project tools/CatalogSourceAudit -c Release -- catalog
python tools/materialize_catalog.py --output work/catalogo-reconstruido

# Qualificação real das correções escopadas: exige o cliente e os dados locais.
dotnet run --project tools/RuntimeCatalogAudit -c Release -- catalog $catalog.expectedEffectiveEntries "D:\Jogos\BrownDust2_10000002\BrownDust II_Data" "$env:USERPROFILE\AppData\LocalLow\Gamfs\BrownDust II"
dotnet build src/BD2PTBR.Plugin/BD2PTBR.csproj -c Release
pwsh -File tools/Build-UniversalLauncher.ps1 -OutputRoot dist/launcher-local
dotnet run --project tools/UpdaterTests -c Release -- work/updater-tests-local
```

Use pastas de saída novas. A contagem do comando de auditoria deve corresponder a `expectedEffectiveEntries` em `catalog/manifest.json`; ela identifica o snapshot, não um critério editorial.

## Pacote de atualização

O catálogo no Git está dividido em partes menores que o limite de arquivo do GitHub. `materialize_catalog.py` verifica tamanho e SHA-256 de cada parte e reconstrói `complete.jsonl` e `hardcoded.jsonl` com os bytes exatos do snapshot de distribuição. A saída deve ser uma pasta nova. O processo não substitui arquivos existentes.

Prepare um staging isolado com a distribuição oficial BepInEx indicada nos avisos de terceiros, o plugin compilado, os avisos de licença e os dois JSONL reconstruídos, em `BepInEx/plugins/BD2PTBR/translations`. Não use a pasta real do jogo como staging nem inclua suas DLLs proprietárias.

```powershell
pwsh -File tools/New-UpdatePackage.ps1 -PayloadRoot work/payload-staging -GameRoot "D:\Jogos\BrownDust2_10000002" -ModVersion $catalog.modVersion -OutputRoot dist/payload-local
```

O empacotador verifica o escopo dos arquivos e registra a identidade do cliente local. Essa operação produz um candidato; não comprova compatibilidade real nem autoriza publicação. O candidato precisa passar pela auditoria, pela matriz do artefato e pelo teste no jogo.

Os scripts históricos Build-Installer, Build-Release, Install-Local e Test-Installer foram desativados para impedir que o fluxo antigo gere ou instale um catálogo obsoleto. O histórico completo permanece no Git.

## Publicação

`CatalogSourceAudit` confere os marcadores e o conteúdo dos pares registrados, testa sua recusa sem qualificação e recusa mutações de fonte/alvo e da retenção original. Essa auditoria não possui arquivos do jogo e informa explicitamente que não aprovou uma build física. O `RuntimeCatalogAudit` normal continua recusando os pares sem os arquivos locais qualificados; seu resultado positivo deve ser obtido no cliente declarado, separadamente. A CI não simula a posse desses arquivos nem remove essa proteção do plugin.

Depois dos gates, publique os artefatos na Release, confira tamanho e SHA-256 por download e só então atualize `updates/stable.json`. Mantenha o README e a página do GameBanana permanentes; alterações específicas, cobertura e compatibilidade ficam na Release e no feed. O feed mantém a atualização do catálogo separada da atualização do aplicativo. O campo `launcher` informa versão, URL, tamanho e SHA-256 do executável. Cada pacote declara `integrationProfile`, versão mínima do aplicativo e a referência do cliente testado; a estrutura suportada é conferida antes da aplicação. Aplicativos antigos sem atualização própria podem exigir uma migração inicial.

## Launcher Android

Os fontes e instruções estão em [android-launcher/README.md](../android-launcher/README.md). O build usa JDK 17 e as versões de SDK/Gradle fixadas no projeto. Uma compilação própria deve usar sua chave; as chaves oficiais não são publicadas. Os próximos APKs oficiais preservam a assinatura de produção para manter dados e backups.

Os pacotes Android dependem de arquivos de origem qualificados e são distribuídos separadamente na Release. O JSONL do PC não substitui esses pacotes. Após disponibilizar e conferir os assets públicos, ative também updates/android/stable.json.

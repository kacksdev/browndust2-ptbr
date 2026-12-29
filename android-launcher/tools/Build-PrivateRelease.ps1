#Requires -Version 7.0
[CmdletBinding()]
param(
    [Parameter(Mandatory)][string]$OutputDirectory,
    [Parameter(Mandatory)][string]$GradleExecutable,
    [ValidateRange(1, 8)][int]$MaxWorkers = 1
)
$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest
$project = Split-Path $PSScriptRoot -Parent
$output = [IO.Path]::GetFullPath($OutputDirectory)
if (Test-Path -LiteralPath $output) { throw 'Preserve a saída existente; use outra pasta.' }
$gradle = (Resolve-Path -LiteralPath $GradleExecutable).Path
$signing = Join-Path $env:LOCALAPPDATA 'Kacks/BD2PTBR/release-signing'
$keystore = Join-Path $signing 'bd2-android-release.p12'
$credential = Join-Path $signing 'password.dpapi.xml'
if ((Test-Path -LiteralPath $keystore) -xor (Test-Path -LiteralPath $credential)) {
    throw 'Assinatura de produção incompleta. Não regenerar ou trocar a chave.'
}
New-Item -ItemType Directory -Force -Path $signing | Out-Null
$acl = Get-Acl -LiteralPath $signing
$sid = [Security.Principal.WindowsIdentity]::GetCurrent().User
$rules = @($acl.GetAccessRules($true, $true, [Security.Principal.SecurityIdentifier]))
$restricted = $acl.AreAccessRulesProtected -and $rules.Count -eq 1 -and
    $rules[0].IdentityReference -eq $sid -and
    $rules[0].AccessControlType -eq [Security.AccessControl.AccessControlType]::Allow -and
    $rules[0].FileSystemRights -eq [Security.AccessControl.FileSystemRights]::FullControl -and
    $rules[0].InheritanceFlags -eq ([Security.AccessControl.InheritanceFlags]::ContainerInherit -bor [Security.AccessControl.InheritanceFlags]::ObjectInherit) -and
    $rules[0].PropagationFlags -eq [Security.AccessControl.PropagationFlags]::None
if (-not $restricted) {
    # Change only our directory's DACL. Reapplying Get-Acl wholesale may request
    # SACL/owner privileges even when the existing access is already correct.
    $restrictedAcl = [Security.AccessControl.DirectorySecurity]::new()
    $restrictedAcl.SetAccessRuleProtection($true, $false)
    $restrictedAcl.AddAccessRule([Security.AccessControl.FileSystemAccessRule]::new($sid, 'FullControl', 'ContainerInherit,ObjectInherit', 'None', 'Allow'))
    [IO.FileSystemAclExtensions]::SetAccessControl([IO.DirectoryInfo]::new($signing), $restrictedAcl)
}
$names = @('BD2_ANDROID_KEYSTORE', 'BD2_ANDROID_STORE_PASSWORD', 'BD2_ANDROID_KEY_ALIAS', 'BD2_ANDROID_KEY_PASSWORD')
$previous = @{}
foreach ($name in $names) { $previous[$name] = [Environment]::GetEnvironmentVariable($name, 'Process') }
try {
    if (-not (Test-Path -LiteralPath $keystore)) {
        $randomBytes = New-Object byte[] 32
        [Security.Cryptography.RandomNumberGenerator]::Fill($randomBytes)
        $secret = [Convert]::ToHexString($randomBytes)
        [Array]::Clear($randomBytes)
        $secure = ConvertTo-SecureString $secret -AsPlainText -Force
        $secure | Export-Clixml -LiteralPath $credential
        $env:BD2_ANDROID_STORE_PASSWORD = $secret
        $secret = $null
        & keytool -genkeypair -keystore $keystore -storetype PKCS12 -storepass:env BD2_ANDROID_STORE_PASSWORD -keypass:env BD2_ANDROID_STORE_PASSWORD -alias bd2-release -keyalg RSA -keysize 3072 -validity 10000 -dname 'CN=BD2 PT-BR'
        if ($LASTEXITCODE -ne 0) { throw 'Falha na criação da assinatura. Preserve os arquivos para recuperação.' }
    } else {
        $secure = Import-Clixml -LiteralPath $credential
        $env:BD2_ANDROID_STORE_PASSWORD = [Net.NetworkCredential]::new('', $secure).Password
    }
    $env:BD2_ANDROID_KEYSTORE = $keystore
    $env:BD2_ANDROID_KEY_ALIAS = 'bd2-release'
    $env:BD2_ANDROID_KEY_PASSWORD = $env:BD2_ANDROID_STORE_PASSWORD
    $certificate = Join-Path $signing 'release-certificate.cer'
    & keytool -exportcert -keystore $keystore -alias bd2-release -storepass:env BD2_ANDROID_STORE_PASSWORD -file $certificate
    if ($LASTEXITCODE -ne 0) { throw 'Não foi possível conferir o certificado de produção.' }
    $certificateHash = (Get-FileHash -LiteralPath $certificate -Algorithm SHA256).Hash.ToLowerInvariant()
    $identityFile = Join-Path $signing 'signing-identity.json'
    if (Test-Path -LiteralPath $identityFile) {
        $identity = Get-Content -LiteralPath $identityFile -Raw | ConvertFrom-Json
        if ($identity.signerSha256 -ne $certificateHash -or $identity.packageName -ne 'com.kacks.bd2ptbr') {
            throw 'Identidade de produção mudou. Preserve a assinatura existente.'
        }
    } else {
        [ordered]@{ packageName = 'com.kacks.bd2ptbr'; signerSha256 = $certificateHash; alias = 'bd2-release'; createdUtc = [DateTime]::UtcNow.ToString('o') } |
            ConvertTo-Json | Set-Content -LiteralPath $identityFile -Encoding utf8
    }
    Push-Location $project
    try {
        & $gradle :app:assembleRelease :app:testReleaseUnitTest :app:lintRelease --no-daemon --no-parallel "--max-workers=$MaxWorkers" '-Pkotlin.compiler.execution.strategy=in-process'
        if ($LASTEXITCODE -ne 0) { throw 'Build ou validação da release falhou.' }
    } finally { Pop-Location }
    $apk = Join-Path $project 'app/build/outputs/apk/release/app-release.apk'
    $sdk = if ($env:ANDROID_HOME) { $env:ANDROID_HOME } else { throw 'Defina ANDROID_HOME para conferir o APK.' }
    $tools = Join-Path $sdk 'build-tools/37.0.0'
    $signature = & (Join-Path $tools 'apksigner.bat') verify --print-certs $apk
    if ($LASTEXITCODE -ne 0) { throw 'Assinatura APK inválida.' }
    $signers = @($signature | Select-String '^(?:Signer #\d+|V\d Signer:)\s+certificate SHA-256 digest: ([a-f0-9]{64})$' | ForEach-Object { $_.Matches[0].Groups[1].Value } | Sort-Object -Unique)
    if ($signers.Count -ne 1 -or $signers[0] -ne $certificateHash) { throw 'Certificado do APK difere da identidade preservada.' }
    $badging = & (Join-Path $tools 'aapt2.exe') dump badging $apk
    if ($LASTEXITCODE -ne 0 -or $badging[0] -notmatch "name='com.kacks.bd2ptbr' versionCode='(\d+)' versionName='([^']+)'") {
        throw 'Identidade do APK release incorreta.'
    }
    $code = [long]$Matches[1]; $version = $Matches[2]
    $zip = [IO.Compression.ZipFile]::OpenRead($apk)
    try {
        if (@($zip.Entries | Where-Object { $_.FullName -like 'assets/*qa-mod*' -or $_.FullName -like '*spake2*.zip' }).Count) {
            throw 'Material QA ou biblioteca antiga encontrada na release.'
        }
    } finally { $zip.Dispose() }
    $tests = 0; $failures = 0
    foreach ($path in Get-ChildItem (Join-Path $project 'app/build/test-results/testReleaseUnitTest/TEST-*.xml')) {
        [xml]$result = Get-Content -LiteralPath $path.FullName
        $tests += [int]$result.testsuite.tests
        $failures += [int]$result.testsuite.failures + [int]$result.testsuite.errors
    }
    if ($tests -lt 38 -or $failures) { throw 'Suíte release não foi aprovada.' }
    [xml]$lint = Get-Content -LiteralPath (Join-Path $project 'app/build/reports/lint-results-release.xml')
    $errors = @($lint.issues.issue | Where-Object severity -In @('Error', 'Fatal')).Count
    if ($errors) { throw 'Lint release tem erros.' }
    New-Item -ItemType Directory -Path $output | Out-Null
    $destination = Join-Path $output "BD2PTBR-Android-Launcher-$version.apk"
    Copy-Item -LiteralPath $apk -Destination $destination
    $sha = (Get-FileHash -LiteralPath $destination -Algorithm SHA256).Hash.ToLowerInvariant()
    if ($sha -ne (Get-FileHash -LiteralPath $apk -Algorithm SHA256).Hash.ToLowerInvariant()) { throw 'Cópia da APK divergente.' }
    [ordered]@{ packageName = 'com.kacks.bd2ptbr'; versionName = $version; versionCode = $code; signerSha256 = $certificateHash;
        apkSha256 = $sha; apkBytes = (Get-Item -LiteralPath $destination).Length; jvmTests = $tests; lintErrors = $errors;
        lintWarnings = @($lint.issues.issue | Where-Object severity -EQ Warning).Count; bundledTranslation = $false;
        installed = $false; releaseApproved = $false; published = $false } |
        ConvertTo-Json | Set-Content -LiteralPath (Join-Path $output 'build-proof.json') -Encoding utf8
    Write-Host "Release local construída: $destination"
    Write-Host 'A chave privada e a senha DPAPI permanecem fora do Git. Nenhum envio foi realizado.'
} finally {
    foreach ($name in $names) { [Environment]::SetEnvironmentVariable($name, $previous[$name], 'Process') }
}

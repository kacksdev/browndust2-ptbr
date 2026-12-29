param(
    [switch]$SkipChecks,
    [switch]$DeviceProbe,
    [switch]$Minify,
    [switch]$ProductionRuntime,
    [string]$BundledPayload,
    [ValidateRange(1, 64)][int]$MaxWorkers = 2,
    [string]$GradleExecutable
)
$ErrorActionPreference = 'Stop'
$project = Split-Path $PSScriptRoot -Parent
if ($ProductionRuntime -and $DeviceProbe) { throw 'A prévia otimizada usa a interface e a conferência independente; não inclui instrumentação debug.' }
$variant = if ($ProductionRuntime) { 'preview' } else { 'debug' }
$taskVariant = if ($ProductionRuntime) { 'Preview' } else { 'Debug' }
$gradle = if ($GradleExecutable) { (Resolve-Path -LiteralPath $GradleExecutable).Path } else { Join-Path $project 'gradlew.bat' }
$signing = Join-Path $env:LOCALAPPDATA 'Kacks/BD2PTBR/qa-signing'
$keystore = Join-Path $signing 'bd2-android-qa.p12'
$credential = Join-Path $signing 'password.dpapi.xml'
New-Item -ItemType Directory -Force -Path $signing | Out-Null
if ((Test-Path -LiteralPath $keystore) -xor (Test-Path -LiteralPath $credential)) {
    throw 'Assinatura QA incompleta. Preserve os arquivos; não regenerar a chave silenciosamente.'
}
$previousStore = $env:BD2_ANDROID_QA_KEYSTORE
$previousPassword = $env:BD2_ANDROID_QA_PASSWORD
$previousBundleHash = $env:BD2_ANDROID_QA_BUNDLE_SHA256
$previousBundleBytes = $env:BD2_ANDROID_QA_BUNDLE_BYTES
$bundleStaged = $false
$bundleAsset = Join-Path $project '.qa-bundle-assets/qa-mod.zip'
try {
    if (-not (Test-Path -LiteralPath $keystore)) {
        $secretBytes = New-Object byte[] 32
        [Security.Cryptography.RandomNumberGenerator]::Fill($secretBytes)
        $env:BD2_ANDROID_QA_PASSWORD = [Convert]::ToHexString($secretBytes)
        $secure = ConvertTo-SecureString $env:BD2_ANDROID_QA_PASSWORD -AsPlainText -Force
        $secure | Export-Clixml -LiteralPath $credential
        & keytool -genkeypair -keystore $keystore -storetype PKCS12 -storepass:env BD2_ANDROID_QA_PASSWORD -keypass:env BD2_ANDROID_QA_PASSWORD -alias bd2-qa -keyalg RSA -keysize 3072 -validity 10000 -dname 'CN=BD2 PT-BR QA'
        if ($LASTEXITCODE -ne 0) { throw 'Falha ao criar chave QA. Preserve os arquivos de diagnóstico.' }
        $acl = Get-Acl -LiteralPath $signing
        $acl.SetAccessRuleProtection($true, $false)
        $sid = [Security.Principal.WindowsIdentity]::GetCurrent().User
        $rule = [Security.AccessControl.FileSystemAccessRule]::new($sid, 'FullControl', 'ContainerInherit,ObjectInherit', 'None', 'Allow')
        $acl.AddAccessRule($rule)
        Set-Acl -LiteralPath $signing -AclObject $acl
    } else {
        $secure = Import-Clixml -LiteralPath $credential
        $env:BD2_ANDROID_QA_PASSWORD = [Net.NetworkCredential]::new('', $secure).Password
    }
    $env:BD2_ANDROID_QA_KEYSTORE = $keystore
    $env:BD2_ANDROID_QA_BUNDLE_SHA256 = $null
    $env:BD2_ANDROID_QA_BUNDLE_BYTES = $null
    if ($BundledPayload) {
        $payloadInfo = Get-Item -LiteralPath $BundledPayload
        if ($payloadInfo.PSIsContainer -or $payloadInfo.Length -le 0 -or $payloadInfo.Length -gt 512MB) { throw 'Pacote QA inválido ou excessivo.' }
        $descriptor = [IO.Compression.ZipFile]::OpenRead($payloadInfo.FullName)
        try {
            if ($descriptor.Entries.Count -eq 0 -or $descriptor.Entries[0].FullName -ne 'manifest.json' -or $descriptor.Entries[0].Length -gt 2MB) {
                throw 'O pacote QA deve começar pelo manifesto limitado, para consulta leve sem ler os deltas.'
            }
        } finally { $descriptor.Dispose() }
        if (Test-Path -LiteralPath $bundleAsset) { throw 'Estágio QA anterior existe; preserve e confira antes de substituir.' }
        $env:BD2_ANDROID_QA_BUNDLE_SHA256 = (Get-FileHash -LiteralPath $payloadInfo.FullName -Algorithm SHA256).Hash.ToLowerInvariant()
        $env:BD2_ANDROID_QA_BUNDLE_BYTES = [string]$payloadInfo.Length
        New-Item -ItemType Directory -Force -Path (Split-Path $bundleAsset -Parent) | Out-Null
        Copy-Item -LiteralPath $payloadInfo.FullName -Destination $bundleAsset
        $bundleStaged = $true
    }
    Push-Location $project
    try {
        # Recreate the generated APK instead of retaining unused ZIP regions
        # after switching between builds with and without the bundled catalog.
        $debugApk = Join-Path $project "app/build/outputs/apk/$variant/app-$variant.apk"
        if (Test-Path -LiteralPath $debugApk -PathType Leaf) {
            Remove-Item -LiteralPath $debugApk -Force
        }
        $tasks = @((':app:assemble' + $taskVariant))
        if ($Minify -and -not $ProductionRuntime) { $tasks += '-Pbd2QaMinify=true' }
        if ($DeviceProbe) { $tasks += ':app:assembleDebugAndroidTest' }
        if (-not $SkipChecks) { $tasks += @((':app:test' + $taskVariant + 'UnitTest'), (':app:lint' + $taskVariant)) }
        & $gradle @tasks --no-daemon --no-parallel "--max-workers=$MaxWorkers" '-Pkotlin.compiler.execution.strategy=in-process'
        if ($LASTEXITCODE -ne 0) { throw 'Build/validação QA falhou.' }
        $archive = [IO.Compression.ZipFile]::OpenRead($debugApk)
        try {
            $compressedBytes = [long]0
            foreach ($entry in $archive.Entries) { $compressedBytes += $entry.CompressedLength }
            $overhead = (Get-Item -LiteralPath $debugApk).Length - $compressedBytes
            if ($overhead -gt (3MB + $archive.Entries.Count * 16384)) {
                throw 'APK com espaço obsoleto de compilação. Preserve o log; não distribuir este artefato.'
            }
        } finally { $archive.Dispose() }
    } finally { Pop-Location }
} finally {
    $env:BD2_ANDROID_QA_KEYSTORE = $previousStore
    $env:BD2_ANDROID_QA_PASSWORD = $previousPassword
    $env:BD2_ANDROID_QA_BUNDLE_SHA256 = $previousBundleHash
    $env:BD2_ANDROID_QA_BUNDLE_BYTES = $previousBundleBytes
    if ($bundleStaged -and (Test-Path -LiteralPath $bundleAsset)) { Remove-Item -LiteralPath $bundleAsset -Force }
}

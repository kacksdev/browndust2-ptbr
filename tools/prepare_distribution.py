"""Stage final public assets and update catalogs. Never performs network writes."""
from __future__ import annotations

import argparse
import hashlib
import json
from pathlib import Path
import re
import shutil
import subprocess
import zipfile


def require(value, message):
    if not value:
        raise ValueError(message)


def sha(path):
    with path.open('rb') as stream:
        return hashlib.file_digest(stream, 'sha256').hexdigest()


def read(path):
    return json.loads(path.read_text(encoding='utf-8-sig'))


def emit(path, value):
    path.parent.mkdir(parents=True, exist_ok=True)
    data = (json.dumps(value, ensure_ascii=False, indent=2) + '\n').encode('utf-8')
    if path.exists():
        require(path.read_bytes() == data, 'Preserve a different existing file: ' + str(path))
    else:
        path.write_bytes(data)


def stage(source, destination):
    destination.parent.mkdir(parents=True, exist_ok=True)
    if destination.exists():
        require(sha(source) == sha(destination), 'Preserve existing asset: ' + str(destination))
    else:
        shutil.copy2(source, destination)
    require(source.stat().st_size == destination.stat().st_size and sha(source) == sha(destination), 'Asset copy differs')


def source_archive(repo, destination, git):
    names = subprocess.check_output([str(git), '-C', str(repo), 'ls-files', '--cached', '--others', '--exclude-standard', '-z']).decode('utf-8').split('\0')
    single = {'LICENSE', 'THIRD-PARTY-NOTICES.md', 'assets/brand/README.md', 'tools/Build-UniversalLauncher.ps1', 'tools/New-KacksInstallerIcon.ps1',
              'tools/New-LauncherArchive.ps1', 'tools/Prepare-References.ps1', 'tools/audit_executable_icon.py',
              'tools/New-UpdatePackage.ps1', 'tools/prepare_distribution.py', 'tools/DistributionChannelProbe.cs', 'tools/AndroidChannelProbe.java'}
    selected = []
    for name in sorted(set(filter(None, names))):
        allowed = name in single or name.startswith(('installer/BD2PTBR.Installer/', 'src/BD2PTBR.Plugin/'))
        if name.startswith('android-launcher/'):
            allowed = (name.startswith(('android-launcher/app/src/main/', 'android-launcher/app/src/test/',
                                       'android-launcher/gradle/', 'android-launcher/tools/')) or
                       name in {'android-launcher/app/build.gradle.kts', 'android-launcher/app/proguard-rules.pro',
                                'android-launcher/build.gradle.kts', 'android-launcher/settings.gradle.kts',
                                'android-launcher/gradle.properties', 'android-launcher/gradlew',
                                'android-launcher/gradlew.bat', 'android-launcher/README.md', 'android-launcher/SOURCES.md'})
        if not allowed:
            continue
        path = Path(name)
        require(not set(path.parts) & {'build', 'bin', 'obj', 'Payload', '.gradle', '.git'}, 'Generated directory in source selection')
        require(path.suffix.lower() not in {'.p12', '.pfx', '.key', '.sqlite3', '.db', '.exe', '.dll'}, 'Private/binary file in source selection')
        if path.suffix.lower() == '.apk':
            require(name == 'android-launcher/app/src/main/assets/dependencies/shizuku-v13.6.0.apk', 'Unexpected nested APK')
        source = repo / path
        require(source.is_file() and source.resolve().is_relative_to(repo.resolve()), 'Invalid source path')
        selected.append((name, source))
    require(selected and any(n.endswith('MainActivity.kt') for n, _ in selected), 'Source archive incomplete')
    require(not destination.exists(), 'Preserve previous source archive')
    manifest = []
    with zipfile.ZipFile(destination, 'x', compression=zipfile.ZIP_DEFLATED, compresslevel=9) as archive:
        for name, path in selected:
            manifest.append({'path': name, 'bytes': path.stat().st_size, 'sha256': sha(path)})
            archive.writestr(name, path.read_bytes())
        archive.writestr('ARQUIVOS-FONTE.json', json.dumps(manifest, ensure_ascii=False, indent=2) + '\n')
        archive.writestr('LEIA-ME-CODIGO.md', '# Brown Dust 2 PT-BR — fontes 0.5.5\n\n'
            'Inclui os launchers PC/Android, o plugin PC e scripts de compilação.\n'
            'Android: consulte android-launcher/README.md e SOURCES.md.\n'
            'PC: obtenha as referências da sua instalação legítima com tools/Prepare-References.ps1; '
            'compile src/BD2PTBR.Plugin/BD2PTBR.csproj e installer/BD2PTBR.Installer/BD2PTBR.Installer.csproj com o SDK .NET.\n'
            'As traduções são distribuídas nos pacotes de dados da mesma versão.\n'
            'Chaves de assinatura, bancos editoriais, backups pessoais e DLLs do jogo não fazem parte deste arquivo.\n')
    return len(selected)


def main():
    p = argparse.ArgumentParser(description=__doc__)
    for key in ('root', 'repo', 'git', 'pc_record', 'previous_feed', 'android_apk', 'android_proof', 'android_payload', 'feed_source'):
        p.add_argument('--' + key.replace('_', '-'), type=Path, required=True)
    a = p.parse_args()
    assets = a.root / 'Arquivos-publicos'
    pc = read(a.pc_record)
    proof = read(a.android_proof)
    version = pc['modVersion']
    require(version == '0.5.5' and re.fullmatch(r'\d+\.\d+\.\d+', proof['versionName']), 'Final versions required')
    require(proof['packageName'] == 'com.kacks.bd2ptbr' and not proof['bundledTranslation'], 'Production APK required')
    require(proof['signerSha256'] == 'da709a7926902649902ddc93c9f628248f6f0c562e2bfa4bf581949df8298e3e', 'Production signer changed')
    require(sha(a.android_apk) == proof['apkSha256'] and a.android_apk.stat().st_size == proof['apkBytes'], 'APK differs from its build proof')
    require(sha(assets / 'BD2PTBR-payload-0.5.5.zip') == pc['sha256'].lower(), 'PC package changed')
    with zipfile.ZipFile(a.android_payload) as archive:
        m = json.loads(archive.read('manifest.json'))
    require(sha(a.android_payload) == 'e4be495e5598bc2769d2e5aaa39710b58b34247641f9b371cef31a05ebea9d67', 'Frozen Android payload changed')
    require(m['modVersion'] == version and m['platform'] == 'android', 'Android mod version differs')
    with zipfile.ZipFile(a.android_apk) as archive:
        require('assets/qa-mod.zip' not in archive.namelist(), 'Evaluation payload in production APK')
        for name in archive.namelist():
            if re.fullmatch(r'classes\d*\.dex', name):
                body = archive.read(name)
                require('KACKS · PRÉVIA LOCAL'.encode() not in body and b'no original nesta candidata' not in body, 'Evaluation label in production UI')
    stage(a.android_apk, assets / 'BD2PTBR-Android.apk')
    stage(a.android_payload, assets / 'BD2PTBR-Android-0.5.5.zip')
    with zipfile.ZipFile(assets / 'BD2PTBR.zip') as archive:
        require(archive.namelist() == ['BD2PTBR.exe'] and hashlib.sha256(archive.read('BD2PTBR.exe')).hexdigest() == sha(assets / 'BD2PTBR.exe'), 'PC launcher archive differs')
    source_count = source_archive(a.repo, assets / 'BD2PTBR-Codigo-Fonte-0.5.5.zip', a.git)
    base = 'https://github.com/kacksdev/browndust2-ptbr/releases/download/v0.5.5/'
    def asset(name):
        path = assets / name
        return {'url': base + name, 'bytes': path.stat().st_size, 'sha256': sha(path)}
    previous = read(a.previous_feed)
    require(previous['schemaVersion'] == 1 and all(r['modVersion'] != version for r in previous['releases']), 'Review existing public version before replacing it')
    pc_feed = {'schemaVersion': 1, 'releases': [pc] + previous['releases'], 'launcher': {'version': '0.3.2', **asset('BD2PTBR.exe')}}
    client = {k: m[k] for k in ('versionName', 'versionCode', 'signerSha256', 'abi', 'backend', 'integrationProfile')}
    android_feed = {'schema': 1, 'platform': 'android', 'releases': [
        {'modVersion': version, 'minimumLauncherVersion': m['minimumLauncherVersion'], 'clients': [client], **asset('BD2PTBR-Android-0.5.5.zip')}],
        'launcher': {'version': proof['versionName'], 'versionCode': proof['versionCode'], 'packageName': proof['packageName'],
                     'signerSha256': proof['signerSha256'], **asset('BD2PTBR-Android.apk')}}
    for name, value in [('updates/stable.json', pc_feed), ('updates/android/stable.json', android_feed)]:
        emit(a.root / 'Canais' / name, value)
        emit(a.feed_source / name, value)
    records = [{'file': f.name, 'bytes': f.stat().st_size, 'sha256': sha(f)} for f in sorted(assets.iterdir()) if f.is_file()]
    require(len(records) == 6 and not any(re.search(r'qa|preview|previa|beta|teste', r['file'], re.I) for r in records), 'Unexpected public asset names')
    emit(assets / 'release-manifest.json', {'schemaVersion': 1, 'modVersion': version, 'pcLauncherVersion': '0.3.2',
        'androidLauncherVersion': proof['versionName'], 'testedClientVersion': m['versionName'], 'files': records})
    sums = ''.join(sha(f) + '  ' + f.name + '\n' for f in sorted(assets.iterdir()) if f.is_file())
    (assets / 'SHA256SUMS.txt').write_text(sums, encoding='ascii')
    result = {'prepared': True, 'published': False, 'publicAssetCount': len(records) + 2, 'sourceFiles': source_count,
              'preservedPcReleaseVersions': [r['modVersion'] for r in previous['releases']], 'androidMinimumMatchesPayload': True,
              'productionPackage': proof['packageName'], 'notificationsPhysicalTestDeferredByOwner': True}
    emit(a.root / 'Preparacao.json', result)
    print(json.dumps(result, ensure_ascii=False))


if __name__ == '__main__':
    main()

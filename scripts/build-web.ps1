# Packages the download site: web/index.html + web/downloads/{BLOXA-Desktop-Windows.zip, BLOXA-Android.apk, manifest.json}.
# Run after building the apps (scripts/build-all.ps1, or `gradlew dist` in desktop/ and android/).
# Upload the whole web/ folder to any static host (Netlify, Cloudflare Pages, GitHub Pages, your own server).
#
#   powershell -ExecutionPolicy Bypass -File scripts/build-web.ps1
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$web = Join-Path $root 'web'
$out = Join-Path $web 'downloads'
$desktopDir = Join-Path $root 'dist/desktop/BLOXA-Desktop'
$apk = Join-Path $root 'dist/android/BLOXA-Android.apk'

New-Item -ItemType Directory -Force $out | Out-Null
$files = [ordered]@{}

if (Test-Path (Join-Path $desktopDir 'BLOXA-Desktop.exe')) {
    $zip = Join-Path $out 'BLOXA-Desktop-Windows.zip'
    if (Test-Path $zip) { Remove-Item $zip -Force }
    Write-Host 'Zipping desktop app...'
    Compress-Archive -Path $desktopDir -DestinationPath $zip -CompressionLevel Optimal
    $unpacked = (Get-ChildItem $desktopDir -Recurse -File | Measure-Object Length -Sum).Sum
    $files['windows'] = [ordered]@{
        name = 'BLOXA-Desktop-Windows.zip'; size = (Get-Item $zip).Length; unpacked = [long]$unpacked
        sha256 = (Get-FileHash $zip -Algorithm SHA256).Hash.ToLowerInvariant()
    }
} else {
    Write-Warning "Desktop build not found ($desktopDir). Run: cd desktop; ./gradlew dist"
}

if (Test-Path $apk) {
    Copy-Item $apk (Join-Path $out 'BLOXA-Android.apk') -Force
    $files['android'] = [ordered]@{
        name = 'BLOXA-Android.apk'; size = (Get-Item $apk).Length
        sha256 = (Get-FileHash $apk -Algorithm SHA256).Hash.ToLowerInvariant()
    }
} else {
    Write-Warning "Android build not found ($apk). Run: cd android; ./gradlew dist"
}

$version = '2.0.0'
$gradle = Join-Path $root 'desktop/build.gradle'
if (Test-Path $gradle) {
    $m = Select-String -Path $gradle -Pattern "^\s*version\s*=\s*['""]([0-9.]+)['""]" | Select-Object -First 1
    if ($m) { $version = $m.Matches[0].Groups[1].Value }
}

$manifest = [ordered]@{ version = $version; built = (Get-Date -Format 'yyyy-MM-dd'); files = $files }
$json = $manifest | ConvertTo-Json -Depth 4
[System.IO.File]::WriteAllText((Join-Path $out 'manifest.json'), $json, (New-Object System.Text.UTF8Encoding($false)))

Write-Host ''
Write-Host "Download site ready in $web"
foreach ($k in $files.Keys) { Write-Host ("  {0,-8} {1}  {2:N1} MB" -f $k, $files[$k].name, ($files[$k].size / 1MB)) }
Write-Host 'Preview locally:  cd web; python -m http.server 8080   then open http://localhost:8080'

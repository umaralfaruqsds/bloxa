# Builds, tests and packages everything that can be built on this machine. Prints a summary; never hides failures.
#   pwsh scripts/build-all.ps1        (Windows PowerShell 5.1 works too)
# Requirements: Node 18+, JDK 17 (JAVA_HOME), Android SDK+NDK for the APK, and for the C++ host tests either
# CMake + a C++17 compiler or WSL with g++.
$ErrorActionPreference = 'Continue'
$root = Split-Path -Parent $PSScriptRoot
$results = [ordered]@{}

Push-Location "$root/scripts/contracts"
npm install --no-audit --no-fund | Out-Null
node validate.mjs; $results['contracts'] = $LASTEXITCODE
Pop-Location

Push-Location "$root/desktop"
& ./gradlew.bat test screenshots dist --no-daemon; $results['desktop'] = $LASTEXITCODE
if ($LASTEXITCODE -eq 0) {
    $p = Start-Process "$root/dist/desktop/BLOXA-Desktop/BLOXA-Desktop.exe" -ArgumentList '--self-check', "$root/dist/desktop/self-check.txt" -Wait -PassThru -NoNewWindow
    $results['desktop-exe'] = $p.ExitCode
}
Pop-Location

if (Get-Command cmake -ErrorAction SilentlyContinue) {
    $nativeBuild = "$root/build/native"
    cmake -S "$root/android/native" -B $nativeBuild -DCMAKE_BUILD_TYPE=Release
    if ($LASTEXITCODE -eq 0) { cmake --build $nativeBuild --config Release }
    if ($LASTEXITCODE -eq 0) { ctest --test-dir $nativeBuild -C Release --output-on-failure }
    $results['native'] = $LASTEXITCODE
} elseif (Get-Command wsl.exe -ErrorAction SilentlyContinue) {
    $wslRoot = (wsl.exe wslpath -a ($root -replace '\\', '/')).Trim()
    wsl.exe -e sh "$wslRoot/scripts/run-native-tests.sh"; $results['native'] = $LASTEXITCODE
} else {
    $results['native'] = 'SKIPPED (no CMake or WSL)'
}

$sdk = if ($env:ANDROID_HOME) { $env:ANDROID_HOME } elseif ($env:ANDROID_SDK_ROOT) { $env:ANDROID_SDK_ROOT } else { "$env:LOCALAPPDATA/Android/Sdk" }
if ((Test-Path "$sdk/ndk") -or (Test-Path "$root/android/local.properties")) {
    Push-Location "$root/android"
    & ./gradlew.bat assembleDebug dist --no-daemon; $results['android'] = $LASTEXITCODE
    Pop-Location
} else {
    $results['android'] = 'SKIPPED (no Android SDK/NDK)'
}

"`n==== BLOXA build summary ===="
$results.GetEnumerator() | ForEach-Object { "{0,-12} {1}" -f $_.Key, $(if ($_.Value -eq 0) { 'OK' } else { "FAILED/$($_.Value)" }) }
"`nDistributables: $root/dist"

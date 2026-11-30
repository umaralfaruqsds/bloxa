# Builds and tests everything that can be built on this machine. Prints a summary; never hides failures.
#   pwsh scripts/build-all.ps1
# Requirements: Node 18+, JDK 17 (JAVA_HOME), CMake 3.22+ with a C++17 compiler, Android SDK+NDK for the APK.
$ErrorActionPreference = 'Continue'
$root = Split-Path -Parent $PSScriptRoot
$results = [ordered]@{}

Push-Location "$root/scripts/contracts"
npm install --no-audit --no-fund | Out-Null
node validate.mjs; $results['contracts'] = $LASTEXITCODE
Pop-Location

Push-Location "$root/desktop"
& ./gradlew.bat test fatJar --no-daemon; $results['desktop'] = $LASTEXITCODE
Pop-Location

$nativeBuild = "$root/build/native"
cmake -S "$root/android/native" -B $nativeBuild -DCMAKE_BUILD_TYPE=Release
if ($LASTEXITCODE -eq 0) { cmake --build $nativeBuild --config Release }
if ($LASTEXITCODE -eq 0) { ctest --test-dir $nativeBuild -C Release --output-on-failure }
$results['native'] = $LASTEXITCODE

if ($env:ANDROID_HOME -or $env:ANDROID_SDK_ROOT) {
    Push-Location "$root/android"
    & ./gradlew.bat assembleDebug --no-daemon; $results['android'] = $LASTEXITCODE
    Pop-Location
} else {
    $results['android'] = 'SKIPPED (no ANDROID_HOME)'
}

"`n==== BLOXA build summary ===="
$results.GetEnumerator() | ForEach-Object { "{0,-10} {1}" -f $_.Key, $(if ($_.Value -eq 0) { 'OK' } else { "FAILED/$($_.Value)" }) }

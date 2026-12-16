$ErrorActionPreference = "Stop"
$ProjectDir = $PSScriptRoot
$GradleExe = $null

if ($env:GRADLE_HOME) {
    $candidate = Join-Path $env:GRADLE_HOME "bin\gradle.bat"
    if (Test-Path $candidate) { $GradleExe = $candidate }
}
if (-not $GradleExe) {
    $command = Get-Command gradle -ErrorAction SilentlyContinue
    if ($command) { $GradleExe = $command.Source }
}
if (-not $GradleExe) {
    throw "Gradle 9.6+ was not found. Set GRADLE_HOME or add Gradle to PATH."
}

$java = Get-Command java -ErrorAction SilentlyContinue
if (-not $java) { throw "Java 17 is required. Set JAVA_HOME and PATH." }
$javaVersionText = (& $java.Source -version 2>&1 | Out-String)
if ($javaVersionText -notmatch 'version\s+"(?<major>\d+)') {
    throw "Could not determine Java version: $javaVersionText"
}
$JavaMajor = [int]$Matches.major
if ($JavaMajor -lt 17) { throw "Java 17 or newer is required. Found Java $JavaMajor." }

$gradleVersionText = (& $GradleExe --version 2>&1 | Out-String)
if ($gradleVersionText -notmatch 'Gradle\s+(?<version>\d+\.\d+(?:\.\d+)?)') {
    throw "Could not determine Gradle version: $gradleVersionText"
}
$GradleVersion = [version]$Matches.version
if ($GradleVersion -lt [version]"9.6.0") {
    throw "Gradle 9.6.0 or newer is required. Found $GradleVersion."
}

Write-Host "=== Marfa TV Control build ===" -ForegroundColor Cyan
Write-Host "Project: $ProjectDir"
Write-Host "Gradle:  $GradleExe"
Write-Host "Java:    $($java.Source)"
Push-Location $ProjectDir
try {
    Write-Host "Using Gradle $GradleVersion and Java $JavaMajor"
    & $GradleExe --no-daemon testDebugUnitTest assembleDebug
    if ($LASTEXITCODE -ne 0) { throw "TV Control build failed with exit code $LASTEXITCODE." }

    $apk = Join-Path $ProjectDir "app\build\outputs\apk\debug\app-debug.apk"
    if (-not (Test-Path $apk)) { throw "Gradle succeeded but APK was not found: $apk" }
    $item = Get-Item $apk
    Write-Host "BUILD SUCCEEDED" -ForegroundColor Green
    Write-Host "APK: $($item.FullName)"
    Write-Host "Size: $($item.Length) bytes"
}
finally {
    Pop-Location
}

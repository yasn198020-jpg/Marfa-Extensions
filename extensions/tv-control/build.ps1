$ErrorActionPreference = "Stop"
$ProjectDir = $PSScriptRoot
$GradleExe = $null

# First use an explicitly configured Gradle installation.
if ($env:GRADLE_HOME) {
    $candidate = Join-Path $env:GRADLE_HOME "bin\gradle.bat"
    if (Test-Path $candidate) { $GradleExe = $candidate }
}

# Then try Gradle from PATH.
if (-not $GradleExe) {
    $command = Get-Command gradle -ErrorAction SilentlyContinue
    if ($command) { $GradleExe = $command.Source }
}

# DevBridge may start this script in a process that does not inherit
# GRADLE_HOME from the project launcher. Search the standard Gradle wrapper cache.
if (-not $GradleExe) {
    $wrapperRoot = Join-Path $env:USERPROFILE ".gradle\wrapper\dists"
    $cachedGradles = @()

    if (Test-Path $wrapperRoot) {
        foreach ($distribution in (Get-ChildItem -LiteralPath $wrapperRoot -Directory -ErrorAction SilentlyContinue)) {
            if ($distribution.Name -match '^gradle-(?<version>\d+(?:\.\d+)+)-bin$') {
                $version = [version]$Matches.version
                if ($version -ge [version]"9.6.0") {
                    foreach ($cacheEntry in (Get-ChildItem -LiteralPath $distribution.FullName -Directory -ErrorAction SilentlyContinue)) {
                        $candidateHome = Join-Path $cacheEntry.FullName ("gradle-" + $version.ToString())
                        $candidateExe = Join-Path $candidateHome "bin\gradle.bat"
                        if (Test-Path $candidateExe) {
                            $cachedGradles += [pscustomobject]@{
                                Version = $version
                                Executable = $candidateExe
                            }
                        }
                    }
                }
            }
        }
    }

    if ($cachedGradles.Count -gt 0) {
        $GradleExe = ($cachedGradles | Sort-Object Version -Descending | Select-Object -First 1).Executable
    }
}

if (-not $GradleExe) {
    throw "Gradle 9.6+ was not found. Set GRADLE_HOME, add Gradle to PATH, or install it in the standard Gradle wrapper cache."
}

# Resolve Java independently because the DevBridge process may have a different PATH.
$java = Get-Command java -ErrorAction SilentlyContinue
if (-not $java -and $env:JAVA_HOME) {
    $javaCandidate = Join-Path $env:JAVA_HOME "bin\java.exe"
    if (Test-Path $javaCandidate) {
        $java = [pscustomobject]@{ Source = $javaCandidate }
    }
}
if (-not $java) {
    $adoptiumRoot = Join-Path $env:ProgramFiles "Eclipse Adoptium"
    if (Test-Path $adoptiumRoot) {
        $jdkCandidates = Get-ChildItem -LiteralPath $adoptiumRoot -Directory -ErrorAction SilentlyContinue |
            Where-Object { $_.Name -match '^jdk-17' } |
            Sort-Object Name -Descending
        foreach ($jdk in $jdkCandidates) {
            $javaCandidate = Join-Path $jdk.FullName "bin\java.exe"
            if (Test-Path $javaCandidate) {
                $env:JAVA_HOME = $jdk.FullName
                $env:PATH = (Join-Path $jdk.FullName "bin") + ";" + $env:PATH
                $java = [pscustomobject]@{ Source = $javaCandidate }
                break
            }
        }
    }
}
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

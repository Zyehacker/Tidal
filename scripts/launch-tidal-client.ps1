param(
    [switch]$DebugJvm,
    [switch]$GlassDebug
)

$ErrorActionPreference = 'Stop'
$logDirectory = Join-Path $env:LOCALAPPDATA 'Tidal\logs'
New-Item -ItemType Directory -Force -Path $logDirectory | Out-Null

$logName = 'minecraft-26.2-{0}.log' -f [Guid]::NewGuid().ToString('N')
$logPath = Join-Path $logDirectory $logName
$gradleWrapper = Join-Path $PSScriptRoot '..\gradlew.bat'
if (-not (Test-Path -LiteralPath $gradleWrapper -PathType Leaf)) {
    throw "Gradle wrapper not found: $gradleWrapper"
}

$PSNativeCommandUseErrorActionPreference = $false
$ErrorActionPreference = 'Continue'
$javaHomes = @()
if ($env:JAVA_HOME) {
    $javaHomes += $env:JAVA_HOME
}
$installedJavaDirectory = Join-Path $env:ProgramFiles 'Java'
if (Test-Path -LiteralPath $installedJavaDirectory -PathType Container) {
    $javaHomes += Get-ChildItem -LiteralPath $installedJavaDirectory -Directory |
        Sort-Object -Property Name -Descending |
        Select-Object -ExpandProperty FullName
}
$pathJava = Get-Command java.exe -ErrorAction SilentlyContinue
if ($pathJava) {
    $javaHomes += Split-Path -Parent (Split-Path -Parent $pathJava.Source)
}

$javaHome = $null
$javaMajor = 0
foreach ($candidate in ($javaHomes | Select-Object -Unique)) {
    $javaExecutable = Join-Path $candidate 'bin\java.exe'
    if (-not (Test-Path -LiteralPath $javaExecutable -PathType Leaf)) {
        continue
    }
    $javaVersion = (& $javaExecutable -version 2>&1 | Out-String)
    if ($javaVersion -match '"(?<major>\d+)') {
        $candidateMajor = [int]$Matches['major']
        if ($candidateMajor -ge 25) {
            $javaHome = $candidate
            $javaMajor = $candidateMajor
            break
        }
    }
}
if (-not $javaHome) {
    throw "Fabric Loom requires Java 25 or newer. Set JAVA_HOME to a JDK 25+ installation. Launch log: $logPath"
}

$env:JAVA_HOME = $javaHome
$env:PATH = "$javaHome\bin;$env:PATH"

$gradleArgs = @(':fabric:26.2:runClient', '--configure-on-demand')
if ($GlassDebug) {
    $glassDebugProperty = '-Dtidal.glass.debug=true'
    if ($env:JAVA_TOOL_OPTIONS) {
        $env:JAVA_TOOL_OPTIONS = "$env:JAVA_TOOL_OPTIONS $glassDebugProperty"
    } else {
        $env:JAVA_TOOL_OPTIONS = $glassDebugProperty
    }
    $gradleArgs += '--no-daemon'
}
if ($DebugJvm) {
    $gradleArgs += '--debug-jvm'
}

$header = "Using Java $javaMajor at $javaHome`nTidal client launch arguments: $($gradleArgs -join ' ')`nTidal client log: $logPath"
if ($GlassDebug) {
    $header += "`nGlass diagnostics enabled: $glassDebugProperty"
}
$header | Tee-Object -FilePath $logPath
& $gradleWrapper @gradleArgs 2>&1 | Tee-Object -FilePath $logPath -Append
$exitCode = $LASTEXITCODE
if ($null -eq $exitCode) {
    $exitCode = 1
}

$summary = "Tidal client exit code: $exitCode`nTidal client log: $logPath"
$summary | Tee-Object -FilePath $logPath -Append
exit $exitCode

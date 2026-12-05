# Run once in the Windows account that owns the trusted local signing installation.
[CmdletBinding()]
param(
    [string]$SigningDirectory,
    [string]$BuildTools,
    [string]$Keytool,
    [string]$ReleaseOutput
)
$ErrorActionPreference = 'Stop'
$SignerHome = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path
if (-not $SigningDirectory) { $SigningDirectory = Read-Host 'Existing private signing directory path' }
if (-not $BuildTools) {
    $sdk = $env:ANDROID_HOME
    if (-not $sdk) { $sdk = Join-Path $env:LOCALAPPDATA 'Android\Sdk' }
    $BuildTools = Join-Path $sdk 'build-tools\36.0.0'
    if (-not (Test-Path -LiteralPath (Join-Path $BuildTools 'apksigner.bat'))) {
        $BuildTools = Read-Host 'Android SDK build-tools 36.0.0 directory'
    }
}
if (-not $Keytool) {
    if ($env:JAVA_HOME) { $Keytool = Join-Path $env:JAVA_HOME 'bin\keytool.exe' }
    if (-not $Keytool -or -not (Test-Path -LiteralPath $Keytool)) {
        $Keytool = Read-Host 'Full path to JDK 17 keytool.exe'
    }
}
if (-not $ReleaseOutput) { $ReleaseOutput = Join-Path $env:LOCALAPPDATA 'SaldoVault\owner-releases' }
$SigningDirectory = (Resolve-Path -LiteralPath $SigningDirectory).Path
$BuildTools = (Resolve-Path -LiteralPath $BuildTools).Path
$Keytool = (Resolve-Path -LiteralPath $Keytool).Path
$ReleaseOutput = [IO.Path]::GetFullPath($ReleaseOutput)
if ($SigningDirectory.StartsWith($SignerHome.TrimEnd('\') + '\', [StringComparison]::OrdinalIgnoreCase) -or
    $SigningDirectory -eq $SignerHome -or
    $ReleaseOutput.StartsWith($SigningDirectory.TrimEnd('\') + '\', [StringComparison]::OrdinalIgnoreCase) -or
    $ReleaseOutput -eq $SigningDirectory) {
    throw 'Keep the private signing directory outside the trusted tool installation and release output.'
}
foreach ($file in @('SaldoVault-Release.p12','signing-credentials.json')) {
    if (-not (Test-Path -LiteralPath (Join-Path $SigningDirectory $file) -PathType Leaf)) {
        throw "Required existing signing file is missing: $file"
    }
}
foreach ($file in @('apksigner.bat','aapt2.exe','zipalign.exe')) {
    if (-not (Test-Path -LiteralPath (Join-Path $BuildTools $file) -PathType Leaf)) {
        throw "Required Android build tool is missing: $file"
    }
}
if (-not (Get-Command py -ErrorAction SilentlyContinue)) { throw 'Install Python 3.11 from the official Python distribution.' }
if (-not (Get-Command gh -ErrorAction SilentlyContinue)) { throw 'Install GitHub CLI from the official GitHub distribution.' }
py -3.11 --version
if ($LASTEXITCODE -ne 0) { throw 'Python 3.11 is required.' }
$config = @{
    SALDOVAULT_SIGNER_HOME = $SignerHome
    SALDOVAULT_SIGNING_DIR = $SigningDirectory
    SALDOVAULT_BUILD_TOOLS = $BuildTools
    SALDOVAULT_KEYTOOL = $Keytool
    SALDOVAULT_RELEASE_OUTPUT = $ReleaseOutput
}
New-Item -ItemType Directory -Path $ReleaseOutput -Force | Out-Null
foreach ($item in $config.GetEnumerator()) {
    [Environment]::SetEnvironmentVariable($item.Key, $item.Value, 'User')
    [Environment]::SetEnvironmentVariable($item.Key, $item.Value, 'Process')
}
Write-Output 'Configured the local signer paths. Restart the dedicated runner or reopen the terminal to load them.'

# Run using the configured owner signing account. Never copies the private key to GitHub.
[CmdletBinding()]
param(
    [Parameter(Mandatory)][string]$Manifest,
    [Parameter(Mandatory)][string]$Inputs
)
$ErrorActionPreference = 'Stop'
foreach ($name in @('SALDOVAULT_SIGNER_HOME','SALDOVAULT_SIGNING_DIR','SALDOVAULT_BUILD_TOOLS','SALDOVAULT_KEYTOOL','SALDOVAULT_RELEASE_OUTPUT')) {
    if (-not [Environment]::GetEnvironmentVariable($name)) {
        $stored = [Environment]::GetEnvironmentVariable($name, 'User')
        if (-not $stored) { throw "Run configure_owner_signer.ps1 first. Missing $name." }
        [Environment]::SetEnvironmentVariable($name, $stored, 'Process')
    }
}
$Manifest = (Resolve-Path -LiteralPath $Manifest).Path
$Inputs = (Resolve-Path -LiteralPath $Inputs).Path
$data = Get-Content -LiteralPath $Manifest -Raw | ConvertFrom-Json
if ($data.version_name -notmatch '^0\.1\.0-dev\.[1-9][0-9]*(-fix[0-9]+)?$') { throw 'Invalid reviewed release version.' }
$Output = Join-Path $env:SALDOVAULT_RELEASE_OUTPUT $data.version_name
$script = Join-Path $env:SALDOVAULT_SIGNER_HOME 'scripts\publish_owner_release.py'
py -3.11 $script --manifest $Manifest --inputs $Inputs --build-tools $env:SALDOVAULT_BUILD_TOOLS --keytool $env:SALDOVAULT_KEYTOOL --signing-dir $env:SALDOVAULT_SIGNING_DIR --output $Output --publish
if ($LASTEXITCODE -ne 0) { throw 'Owner release failed. The published artifact check must succeed.' }

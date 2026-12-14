# Uploads the Qanat signing key made by qanat-signing-key.ps1 to GitHub Actions secrets,
# using the GitHub CLI. The values go straight from the files to GitHub and are never printed.
#
#   powershell -ExecutionPolicy Bypass -File tools\qanat-upload-secrets.ps1
#
# Needs the GitHub CLI: winget install --id GitHub.cli -e

$ErrorActionPreference = 'Stop'
$Repository = 'Karam360/husi360'
$Alias = 'qanat'

function Find-GitHubCli {
    $command = Get-Command gh -ErrorAction SilentlyContinue
    if ($command) { return $command.Source }
    foreach ($path in @(
        "$env:ProgramFiles\GitHub CLI\gh.exe",
        "$env:LOCALAPPDATA\Programs\GitHub CLI\gh.exe"
    )) {
        if (Test-Path $path) { return $path }
    }
    throw 'GitHub CLI was not found. Install it with: winget install --id GitHub.cli -e'
}

$gh = Find-GitHubCli
$folder = Join-Path ([Environment]::GetFolderPath('MyDocuments')) 'Qanat-signing'
$keystore = Join-Path $folder 'qanat-release.keystore'
$notes = Join-Path $folder 'qanat-release-key.txt'
if (-not (Test-Path $keystore) -or -not (Test-Path $notes)) {
    throw "No Qanat key in $folder. Run tools\qanat-signing-key.ps1 first."
}

$passwordLine = Select-String -Path $notes -Pattern '^Password \(keystore and key\): (.+)$' | Select-Object -First 1
if (-not $passwordLine) { throw "Could not read the password from $notes." }
$password = $passwordLine.Matches[0].Groups[1].Value.Trim()

# Windows PowerShell turns a native program's stderr into an error record, so with 'Stop' the
# "not logged in" message would end the script. Exit codes are checked by hand from here on.
$ErrorActionPreference = 'Continue'
& $gh auth status *> $null
if ($LASTEXITCODE -ne 0) {
    Write-Host ''
    Write-Host 'Sign in to GitHub: press Enter at each question. Your browser opens;' -ForegroundColor Cyan
    Write-Host 'type the code shown below into it, then click Authorize.' -ForegroundColor Cyan
    Write-Host ''
    & $gh auth login --hostname github.com --git-protocol https --web
    if ($LASTEXITCODE -ne 0) { throw 'GitHub sign-in did not finish.' }
}

$secrets = [ordered]@{
    KEYSTORE_BASE64 = [Convert]::ToBase64String([IO.File]::ReadAllBytes($keystore))
    KEYSTORE_PASS   = $password
    ALIAS_NAME      = $Alias
    ALIAS_PASS      = $password
}
foreach ($name in $secrets.Keys) {
    $secrets[$name] | & $gh secret set $name --repo $Repository
    if ($LASTEXITCODE -ne 0) { throw "Could not set the $name secret." }
}

# qanat-signing-key.ps1 may have left a value on the clipboard.
Set-Clipboard -Value ' '
Write-Host ''
Write-Host 'All four signing secrets are on GitHub. The clipboard was cleared.' -ForegroundColor Green

# Creates Qanat's private release signing key and stores it as GitHub Actions secrets.
#
# Run once, on your own PC:
#   powershell -ExecutionPolicy Bypass -File tools\qanat-signing-key.ps1
#
# Needs Java's keytool. If it is missing, install Java first:
#   winget install EclipseAdoptium.Temurin.21.JDK
#
# The key and its password are saved to Documents\Qanat-signing. Back that folder up
# somewhere safe (a USB stick, a password manager). If the key is lost, every Qanat
# user has to uninstall and reinstall to get updates.

$ErrorActionPreference = 'Stop'
$Repository = 'Karam360/husi360'
$Alias = 'qanat'

function Find-Keytool {
    $command = Get-Command keytool -ErrorAction SilentlyContinue
    if ($command) { return $command.Source }
    $candidates = @(
        "$env:ProgramFiles\Eclipse Adoptium\*\bin\keytool.exe",
        "$env:ProgramFiles\Java\*\bin\keytool.exe",
        "$env:ProgramFiles\Microsoft\*\bin\keytool.exe",
        "$env:ProgramFiles\Android\Android Studio\jbr\bin\keytool.exe"
    )
    foreach ($pattern in $candidates) {
        $found = Get-ChildItem -Path $pattern -ErrorAction SilentlyContinue | Select-Object -First 1
        if ($found) { return $found.FullName }
    }
    throw 'keytool was not found. Install Java with: winget install EclipseAdoptium.Temurin.21.JDK'
}

function New-Password {
    $bytes = New-Object byte[] 32
    [Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($bytes)
    return ([Convert]::ToBase64String($bytes) -replace '[+/=]', '').Substring(0, 32)
}

$keytool = Find-Keytool
$folder = Join-Path ([Environment]::GetFolderPath('MyDocuments')) 'Qanat-signing'
$keystore = Join-Path $folder 'qanat-release.keystore'
$notes = Join-Path $folder 'qanat-release-key.txt'

if (Test-Path $keystore) {
    Write-Host "A Qanat key already exists in $folder. Not creating a new one." -ForegroundColor Yellow
    Write-Host 'Delete that folder first only if you are sure no one uses a build signed with it.'
    exit 1
}

New-Item -ItemType Directory -Force -Path $folder | Out-Null
$password = New-Password

& $keytool -genkeypair -keystore $keystore -storetype PKCS12 -alias $Alias `
    -keyalg RSA -keysize 4096 -validity 10000 `
    -storepass $password -keypass $password `
    -dname 'CN=Qanat, O=Karam360' | Out-Null
if ($LASTEXITCODE -ne 0) { throw 'keytool failed to create the key.' }

$keystoreBase64 = [Convert]::ToBase64String([IO.File]::ReadAllBytes($keystore))
@"
Qanat release signing key
Created: $(Get-Date -Format 'yyyy-MM-dd HH:mm')
Keystore: qanat-release.keystore
Alias: $Alias
Password (keystore and key): $password

Keep this folder private and backed up. Anyone with it can sign apps as Qanat.
"@ | Set-Content -Path $notes -Encoding UTF8

$secrets = [ordered]@{
    KEYSTORE_BASE64 = $keystoreBase64
    KEYSTORE_PASS   = $password
    ALIAS_NAME      = $Alias
    ALIAS_PASS      = $password
}

$gh = Get-Command gh -ErrorAction SilentlyContinue
$ghReady = $false
if ($gh) {
    & gh auth status *> $null
    $ghReady = ($LASTEXITCODE -eq 0)
}

if ($ghReady) {
    foreach ($name in $secrets.Keys) {
        $secrets[$name] | & gh secret set $name --repo $Repository
        if ($LASTEXITCODE -ne 0) { throw "Could not set the $name secret." }
    }
    Write-Host 'All four secrets are set on GitHub.' -ForegroundColor Green
} else {
    Write-Host 'Add four secrets on GitHub. The page opens now; each value is copied to the clipboard in turn.'
    Start-Process "https://github.com/$Repository/settings/secrets/actions/new"
    foreach ($name in $secrets.Keys) {
        Set-Clipboard -Value $secrets[$name]
        Read-Host "Create a secret named $name, paste the clipboard as its value, save it, then press Enter"
    }
    Set-Clipboard -Value ' '
    Write-Host 'Done. The clipboard was cleared.' -ForegroundColor Green
}

Write-Host "Your key and password are in $folder. Back that folder up now." -ForegroundColor Cyan

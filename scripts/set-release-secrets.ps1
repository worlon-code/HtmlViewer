# Checks the release keystore password, saves it to key.properties,
# and sets the four GitHub Actions secrets. No password is stored in this script.
$ErrorActionPreference = 'Stop'

$root = Split-Path -Parent $PSScriptRoot
$keystore = Join-Path $env:USERPROFILE '.android\htmlviewer-release.jks'
$alias = 'htmlviewer'
$keytool = 'C:\Program Files\Microsoft\jdk-17.0.17.10-hotspot\bin\keytool.exe'

$secure = Read-Host 'Keystore password' -AsSecureString
$password = (New-Object System.Net.NetworkCredential('', $secure)).Password

# Stop here if the password is wrong, before anything is changed.
$env:HV_STOREPASS = $password
try {
    & $keytool -list -keystore $keystore -alias $alias '-storepass:env' HV_STOREPASS
    if ($LASTEXITCODE -ne 0) { throw 'That password does not open the keystore. Nothing was changed.' }
} finally {
    Remove-Item Env:HV_STOREPASS
}

# Local builds read key.properties (ignored by Git). Backslashes must be doubled there.
$escaped = $password.Replace('\', '\\')
@(
    '# Release signing. Git ignores this file; do not commit it.'
    "storeFile=$($keystore.Replace('\', '/'))"
    "storePassword=$escaped"
    "keyAlias=$alias"
    "keyPassword=$escaped"
) | Set-Content -Path (Join-Path $root 'key.properties') -Encoding ascii

function Set-RepoSecret($name, $value) {
    $value | gh secret set $name --repo worlon-code/HtmlViewer
    if ($LASTEXITCODE -ne 0) { throw "Could not set $name. Try 'gh auth login', then run this again." }
}

Set-RepoSecret 'KEYSTORE_BASE64' ([Convert]::ToBase64String([IO.File]::ReadAllBytes($keystore)))
Set-RepoSecret 'KEYSTORE_PASSWORD' $password
Set-RepoSecret 'KEY_ALIAS' $alias
Set-RepoSecret 'KEY_PASSWORD' $password

gh secret list --repo worlon-code/HtmlViewer

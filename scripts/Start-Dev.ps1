[CmdletBinding()]
param(
    [string]$AdminEmail = "admin@example.test"
)

$ErrorActionPreference = "Stop"

function Get-OrCreateUserSecret {
    param(
        [Parameter(Mandatory = $true)][string]$Name,
        [Parameter(Mandatory = $true)][int]$ByteCount
    )

    $value = [Environment]::GetEnvironmentVariable($Name, "User")
    if ([string]::IsNullOrWhiteSpace($value)) {
        $randomSource = [Security.Cryptography.RandomNumberGenerator]::Create()
        try {
            $randomBytes = New-Object byte[] $ByteCount
            $randomSource.GetBytes($randomBytes)
            $value = [Convert]::ToBase64String($randomBytes)
        }
        finally {
            $randomSource.Dispose()
        }
        [Environment]::SetEnvironmentVariable($Name, $value, "User")
    }

    return $value
}

if (-not (Test-Path -LiteralPath (Join-Path (Get-Location) "pom.xml"))) {
    throw "Run this script from the Secure EHR project root (the folder containing pom.xml)."
}

if (-not (Get-Command java -ErrorAction SilentlyContinue)) {
    throw "Java was not found. Install JDK 21 or newer and reopen PowerShell."
}
if (-not (Get-Command mvn -ErrorAction SilentlyContinue)) {
    throw "Maven was not found. Install Maven 3.9 or newer and reopen PowerShell."
}

# Persist each developer's generated local secrets for this Windows user.
# These values are not written into the repository.
$env:EHR_JWT_SECRET = Get-OrCreateUserSecret -Name "EHR_JWT_SECRET" -ByteCount 48
$env:EHR_STORAGE_KEY = Get-OrCreateUserSecret -Name "EHR_STORAGE_KEY" -ByteCount 32
$env:SPRING_PROFILES_ACTIVE = "dev"
$env:EHR_BOOTSTRAP_ADMIN_EMAIL = $AdminEmail

$secureAdminPassword = Read-Host "Initial admin password (at least 16 characters)" -AsSecureString
$credential = New-Object System.Net.NetworkCredential("", $secureAdminPassword)
$env:EHR_BOOTSTRAP_ADMIN_PASSWORD = $credential.Password
if ($env:EHR_BOOTSTRAP_ADMIN_PASSWORD.Length -lt 16) {
    throw "The initial administrator password must contain at least 16 characters."
}

Write-Host "Starting Secure EHR with the local H2 development profile. Use synthetic data only."
Write-Host "Open http://localhost:8080/ after Spring Boot starts."
Write-Host "Press Ctrl+C in this window to stop the server."

& mvn spring-boot:run
exit $LASTEXITCODE

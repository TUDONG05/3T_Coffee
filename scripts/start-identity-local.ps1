param(
    [string]$ConfigFile = '.env.identity.local'
)

$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $PSScriptRoot
if (-not [System.IO.Path]::IsPathRooted($ConfigFile)) {
    $ConfigFile = Join-Path $projectRoot $ConfigFile
}
if (-not (Test-Path -LiteralPath $ConfigFile)) {
    throw 'Missing .env.identity.local. See frontend/README.md for local MySQL setup.'
}

$allowedKeys = @('DB_URL', 'DB_USERNAME', 'DB_PASSWORD', 'SERVER_PORT', 'PASSWORD_RESET_BASE_URL', 'GOOGLE_CLIENT_ID', 'TURNSTILE_ENABLED', 'TURNSTILE_SITE_KEY', 'TURNSTILE_SECRET_KEY', 'TURNSTILE_ALLOWED_HOSTNAMES', 'SMTP_ENABLED', 'SMTP_HOST', 'SMTP_PORT', 'SMTP_USERNAME', 'SMTP_PASSWORD', 'SMTP_FROM')
$previousValues = @{}
try {
    foreach ($line in Get-Content -LiteralPath $ConfigFile -Encoding UTF8) {
        if ([string]::IsNullOrWhiteSpace($line) -or $line.TrimStart().StartsWith('#')) { continue }
        $separator = $line.IndexOf('=')
        if ($separator -lt 1) { throw 'Invalid entry in local configuration.' }
        $key = $line.Substring(0, $separator).Trim()
        if ($key -notin $allowedKeys) { throw "Unsupported local setting: $key" }
        if (-not $previousValues.ContainsKey($key)) {
            $previousValues[$key] = [Environment]::GetEnvironmentVariable($key, 'Process')
        }
        [Environment]::SetEnvironmentVariable($key, $line.Substring($separator + 1), 'Process')
    }
    foreach ($key in @('DB_URL', 'DB_USERNAME', 'DB_PASSWORD')) {
        if ([string]::IsNullOrWhiteSpace([Environment]::GetEnvironmentVariable($key, 'Process'))) {
            throw "Missing required local setting: $key"
        }
    }
    Push-Location $projectRoot
    try {
        & (Join-Path $projectRoot 'mvnw.cmd') -B -ntp -pl :identity-service spring-boot:run
        if ($LASTEXITCODE -ne 0) { throw 'Identity service failed. Check the startup log.' }
    } finally {
        Pop-Location
    }
} finally {
    foreach ($key in $previousValues.Keys) {
        [Environment]::SetEnvironmentVariable($key, $previousValues[$key], 'Process')
    }
}

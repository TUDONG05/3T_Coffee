# 3T Coffee - Microservices Local Startup Script
$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $PSScriptRoot
$envFile = Join-Path $projectRoot ".env"

Write-Host "==========================================================" -ForegroundColor Cyan
Write-Host "      3T COFFEE - MICROSERVICES LOCAL LAUNCHER           " -ForegroundColor Cyan
Write-Host "==========================================================" -ForegroundColor Cyan

function Read-DotEnv($path) {
    $map = @{}
    if (-not (Test-Path $path)) { return $map }
    foreach ($rawLine in Get-Content -Path $path -Encoding UTF8) {
        $line = $rawLine.Trim()
        if (-not $line -or $line.StartsWith('#')) { continue }
        $idx = $line.IndexOf('=')
        if ($idx -lt 1) { continue }
        $key = $line.Substring(0, $idx).Trim()
        $val = $line.Substring($idx + 1).Trim()
        if (($val.StartsWith('"') -and $val.EndsWith('"')) -or ($val.StartsWith("'") -and $val.EndsWith("'"))) {
            if ($val.Length -ge 2) { $val = $val.Substring(1, $val.Length - 2) }
        }
        $map[$key] = $val
    }
    return $map
}

function New-RandomSecret {
    $bytes = New-Object byte[] 32
    $rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
    try {
        $rng.GetBytes($bytes)
    } finally {
        if ($rng -is [IDisposable]) { $rng.Dispose() }
    }
    return (($bytes | ForEach-Object { $_.ToString('x2') }) -join '')
}

$dotEnv = Read-DotEnv $envFile

# Ensure a shared local INTERNAL_WEBHOOK_SECRET exists inside .env (never passed via CLI args).
if ([string]::IsNullOrWhiteSpace($dotEnv['INTERNAL_WEBHOOK_SECRET']) -or
    $dotEnv['INTERNAL_WEBHOOK_SECRET'] -eq 'local-internal-secret-replace-me') {
    $generatedSecret = if (-not [string]::IsNullOrWhiteSpace($env:INTERNAL_WEBHOOK_SECRET)) {
        $env:INTERNAL_WEBHOOK_SECRET
    } else {
        New-RandomSecret
    }
    if (Test-Path $envFile) {
        $content = Get-Content -Path $envFile -Raw -Encoding UTF8
        if ($content -match '(?m)^INTERNAL_WEBHOOK_SECRET=[^\r\n]*') {
            $content = [regex]::Replace($content, '(?m)^INTERNAL_WEBHOOK_SECRET=[^\r\n]*', "INTERNAL_WEBHOOK_SECRET=$generatedSecret")
            Set-Content -Path $envFile -Value $content -NoNewline -Encoding UTF8
        } else {
            $prefix = if ($content.Length -gt 0 -and -not $content.EndsWith("`n")) { "`r`n" } else { "" }
            Add-Content -Path $envFile -Value "${prefix}INTERNAL_WEBHOOK_SECRET=$generatedSecret" -Encoding UTF8
        }
    } else {
        Set-Content -Path $envFile -Value "INTERNAL_WEBHOOK_SECRET=$generatedSecret" -Encoding UTF8
    }
    $dotEnv['INTERNAL_WEBHOOK_SECRET'] = $generatedSecret
    Write-Host "[INFO] Auto-generated local INTERNAL_WEBHOOK_SECRET in .env" -ForegroundColor Yellow
}

if ([string]::IsNullOrWhiteSpace($dotEnv['PAYOS_CLIENT_ID']) -or
    [string]::IsNullOrWhiteSpace($dotEnv['PAYOS_API_KEY']) -or
    [string]::IsNullOrWhiteSpace($dotEnv['PAYOS_CHECKSUM_KEY'])) {
    Write-Host "[WARN] PAYOS_CLIENT_ID / PAYOS_API_KEY / PAYOS_CHECKSUM_KEY chua duoc dien trong .env." -ForegroundColor Yellow
    Write-Host "       Thanh toan VietQR that se tra loi cau hinh cho den khi ban dien du 3 key tu my.payos.vn." -ForegroundColor Yellow
}

function Start-ServiceWindow($title, $serviceDir, $port, $dbName, $extraEnv = @{}) {
    # Child processes load .env directly from disk so secrets never appear on process command lines.
    $script = @"
`$host.UI.RawUI.WindowTitle = '$title'
`$envPath = '$envFile'
if (Test-Path `$envPath) {
    foreach (`$rawLine in Get-Content -Path `$envPath -Encoding UTF8) {
        `$line = `$rawLine.Trim()
        if (-not `$line -or `$line.StartsWith('#')) { continue }
        `$idx = `$line.IndexOf('=')
        if (`$idx -lt 1) { continue }
        `$k = `$line.Substring(0, `$idx).Trim()
        `$v = `$line.Substring(`$idx + 1).Trim()
        if ((`$v.StartsWith('"') -and `$v.EndsWith('"')) -or (`$v.StartsWith("'") -and `$v.EndsWith("'"))) {
            if (`$v.Length -ge 2) { `$v = `$v.Substring(1, `$v.Length - 2) }
        }
        if (-not [string]::IsNullOrEmpty(`$k)) {
            [Environment]::SetEnvironmentVariable(`$k, `$v, 'Process')
        }
    }
}
if ([string]::IsNullOrWhiteSpace(`$env:DB_PASSWORD)) { `$env:DB_PASSWORD = '12345678' }
`$env:DB_URL = 'jdbc:mysql://localhost:3306/${dbName}?connectionTimeZone=UTC'
`$env:DB_USERNAME = 'root'
`$env:SERVER_PORT = '$port'
"@
    foreach ($key in $extraEnv.Keys) {
        $val = $extraEnv[$key]
        $script += "`n`$env:$key = '$val'"
    }
    $script += @"

cd '$projectRoot'
.\mvnw.cmd -pl :${serviceDir} spring-boot:run
"@
    $encoded = [Convert]::ToBase64String([Text.Encoding]::Unicode.GetBytes($script))
    Start-Process powershell -ArgumentList "-NoExit", "-EncodedCommand", $encoded
}

Write-Host "[1/6] Starting Identity Service (port 8081)..." -ForegroundColor Green
Start-ServiceWindow "3T Coffee - Identity Service (8081)" "identity-service" "8081" "3t_coffee"

Write-Host "[2/6] Starting Catalog Service (port 8082)..." -ForegroundColor Green
Start-ServiceWindow "3T Coffee - Catalog Service (8082)" "catalog-service" "8082" "coffee_catalog"

Write-Host "[3/6] Starting Cart Service (port 8083)..." -ForegroundColor Green
Start-ServiceWindow "3T Coffee - Cart Service (8083)" "cart-service" "8083" "coffee_cart" @{
    "IDENTITY_SERVICE_URL" = "http://localhost:8081"
    "CATALOG_SERVICE_URL" = "http://localhost:8082"
    "ORDER_SERVICE_URL" = "http://localhost:8084"
}

Write-Host "[4/6] Starting Order Service (port 8084)..." -ForegroundColor Green
Start-ServiceWindow "3T Coffee - Order Service (8084)" "order-service" "8084" "coffee_order" @{
    "CATALOG_SERVICE_URL" = "http://localhost:8082"
    "CART_SERVICE_URL" = "http://localhost:8083"
    "PAYMENT_SERVICE_URL" = "http://localhost:8085"
    "IDENTITY_SERVICE_URL" = "http://localhost:8081"
}

Write-Host "[5/6] Starting Payment Service (port 8085)..." -ForegroundColor Green
Start-ServiceWindow "3T Coffee - Payment Service (8085)" "payment-service" "8085" "coffee_payment" @{
    "ORDER_SERVICE_URL" = "http://localhost:8084"
    "IDENTITY_SERVICE_URL" = "http://localhost:8081"
}

Write-Host "[6/6] Starting Frontend (port 5173)..." -ForegroundColor Green
$feScript = @"
`$host.UI.RawUI.WindowTitle = '3T Coffee - Frontend (5173)'
cd '$projectRoot\frontend'
npm run dev
"@
$feEncoded = [Convert]::ToBase64String([Text.Encoding]::Unicode.GetBytes($feScript))
Start-Process powershell -ArgumentList "-NoExit", "-EncodedCommand", $feEncoded

$ngrokLink = Join-Path $env:LOCALAPPDATA 'Microsoft\WinGet\Links\ngrok.exe'
$tunnelCmd = if (Get-Command ngrok -ErrorAction SilentlyContinue) {
    'ngrok http 8085'
} elseif (Test-Path $ngrokLink) {
    "& `"$ngrokLink`" http 8085"
} else {
    $cfCmd = 'cloudflared'
    $cfDefault = 'C:\Program Files (x86)\cloudflared\cloudflared.exe'
    $cfSys = 'C:\Windows\System32\cloudflared.exe'
    if ((Test-Path $cfSys) -and ((Get-Item $cfSys).Length -eq 0) -and (Test-Path $cfDefault)) {
        $cfCmd = "& `"$cfDefault`""
    }
    "$cfCmd tunnel --url http://localhost:8085"
}

Write-Host "`nAll services have been launched in separate windows!" -ForegroundColor Yellow
Write-Host "Open your browser at: http://localhost:5173" -ForegroundColor Cyan
Write-Host "Admin Login: admin@3tcoffee.vn / Admin12345" -ForegroundColor White
Write-Host "Customer Login: khachhang@gmail.com / Admin12345" -ForegroundColor White
Write-Host "`n--- REAL VIETQR (payOS) WEBHOOK TUNNEL ---" -ForegroundColor Cyan
Write-Host "1. Chay tunnel:  $tunnelCmd" -ForegroundColor White
Write-Host "2. Copy URL https://... va dan webhook vao my.payos.vn:" -ForegroundColor White
Write-Host "   https://<tunnel-domain>/api/payments/payos/webhook" -ForegroundColor Green

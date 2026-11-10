# 3T Coffee - Microservices Local Startup Script
$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $PSScriptRoot

Write-Host "==========================================================" -ForegroundColor Cyan
Write-Host "      3T COFFEE - MICROSERVICES LOCAL LAUNCHER           " -ForegroundColor Cyan
Write-Host "==========================================================" -ForegroundColor Cyan

$dbPassword = if ($env:DB_PASSWORD) { $env:DB_PASSWORD } else { "12345678" }

function Start-ServiceWindow($title, $serviceDir, $port, $dbName, $extraEnv = @{}) {
    $script = @"
`$host.UI.RawUI.WindowTitle = '$title'
`$env:DB_URL = 'jdbc:mysql://localhost:3306/$dbName?connectionTimeZone=UTC'
`$env:DB_USERNAME = 'root'
`$env:DB_PASSWORD = '$dbPassword'
`$env:SERVER_PORT = '$port'
"@
    foreach ($key in $extraEnv.Keys) {
        $val = $extraEnv[$key]
        $script += "`n`$env:$key = '$val'"
    }
    $script += @"

cd '$projectRoot'
.\mvnw.cmd -pl :$serviceDir spring-boot:run
"@
    Start-Process powershell -ArgumentList "-NoExit", "-Command", $script
}

Write-Host "[1/5] Starting Identity Service (port 8081)..." -ForegroundColor Green
Start-ServiceWindow "3T Coffee - Identity Service (8081)" "identity-service" "8081" "3t_coffee"

Write-Host "[2/5] Starting Catalog Service (port 8082)..." -ForegroundColor Green
Start-ServiceWindow "3T Coffee - Catalog Service (8082)" "catalog-service" "8082" "coffee_catalog"

Write-Host "[3/5] Starting Order Service (port 8084)..." -ForegroundColor Green
Start-ServiceWindow "3T Coffee - Order Service (8084)" "order-service" "8084" "coffee_order" @{
    "CATALOG_SERVICE_URL" = "http://localhost:8082"
    "PAYMENT_SERVICE_URL" = "http://localhost:8085"
    "IDENTITY_SERVICE_URL" = "http://localhost:8081"
}

Write-Host "[4/5] Starting Payment Service (port 8085)..." -ForegroundColor Green
Start-ServiceWindow "3T Coffee - Payment Service (8085)" "payment-service" "8085" "coffee_payment" @{
    "ORDER_SERVICE_URL" = "http://localhost:8084"
    "IDENTITY_SERVICE_URL" = "http://localhost:8081"
}

Write-Host "[5/5] Starting Frontend (port 5173)..." -ForegroundColor Green
$feScript = @"
`$host.UI.RawUI.WindowTitle = '3T Coffee - Frontend (5173)'
cd '$projectRoot\frontend'
npm run dev
"@
Start-Process powershell -ArgumentList "-NoExit", "-Command", $feScript

Write-Host "`nAll services have been launched in separate windows!" -ForegroundColor Yellow
Write-Host "Open your browser at: http://localhost:5173" -ForegroundColor Cyan
Write-Host "Admin Login: admin@3tcoffee.vn / Admin12345" -ForegroundColor White
Write-Host "Customer Login: khachhang@gmail.com / Admin12345" -ForegroundColor White

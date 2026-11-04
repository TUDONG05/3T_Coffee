param([string]$BaseUrl = "http://localhost:8080")
$ErrorActionPreference = "Stop"
$BaseUrl = $BaseUrl.TrimEnd('/')
foreach ($path in @("/health", "/health/services/identity", "/health/services/catalog", "/health/services/cart", "/health/services/order", "/health/services/payment", "/health/services/chatbot")) {
    $result = Invoke-RestMethod -Uri "$BaseUrl$path" -TimeoutSec 15
    if ($result.status -ne "UP") { throw "Health check failed: $path" }
    Write-Host "PASS $path"
}
# Verify the gateway routes each API to a service which currently denies business access.
foreach ($path in @("/api/auth/reserved", "/api/products/reserved", "/api/cart/reserved", "/api/orders/reserved", "/api/payments/reserved", "/api/chat/reserved")) {
    $status = 0
    try { $status = [int](Invoke-WebRequest -UseBasicParsing -Uri "$BaseUrl$path" -TimeoutSec 15).StatusCode }
    catch {
        if ($null -eq $_.Exception.Response) { throw }
        $status = [int]$_.Exception.Response.StatusCode
    }
    if ($status -ne 403) { throw "Expected 403 at $path, got $status" }
    Write-Host "PASS $path (403: reserved API)"
}

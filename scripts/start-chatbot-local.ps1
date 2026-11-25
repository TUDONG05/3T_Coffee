param([string]$ConfigFile = '.env.chatbot.local')

$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $PSScriptRoot
if (-not [IO.Path]::IsPathRooted($ConfigFile)) { $ConfigFile = Join-Path $projectRoot $ConfigFile }
if (-not (Test-Path -LiteralPath $ConfigFile)) { throw 'Missing .env.chatbot.local. See docs/rag-knowledge.md.' }
$allowedKeys = @('DB_URL','DB_USERNAME','DB_PASSWORD','SERVER_PORT','IDENTITY_SERVICE_URL',
    'GEMINI_API_KEY','GEMINI_CHAT_MODEL','GEMINI_EMBEDDING_MODEL','GEMINI_EMBEDDING_DIMENSIONS','GEMINI_API_BASE_URL',
    'QDRANT_URL','QDRANT_COLLECTION','QDRANT_API_KEY','KNOWLEDGE_WORKER_ENABLED')
$previous = @{}
try {
    foreach ($line in Get-Content -LiteralPath $ConfigFile -Encoding UTF8) {
        if ([string]::IsNullOrWhiteSpace($line) -or $line.TrimStart().StartsWith('#')) { continue }
        $separator = $line.IndexOf('=')
        if ($separator -lt 1) { throw 'Invalid local configuration entry.' }
        $key = $line.Substring(0, $separator).Trim()
        if ($key -notin $allowedKeys) { throw "Unsupported setting: $key" }
        $previous[$key] = [Environment]::GetEnvironmentVariable($key, 'Process')
        [Environment]::SetEnvironmentVariable($key, $line.Substring($separator + 1), 'Process')
    }
    foreach ($key in @('DB_URL','DB_USERNAME','DB_PASSWORD')) {
        if ([string]::IsNullOrWhiteSpace([Environment]::GetEnvironmentVariable($key,'Process'))) { throw "Missing $key" }
    }
    Push-Location $projectRoot
    try {
        & (Join-Path $projectRoot 'mvnw.cmd') -B -ntp -pl :chatbot-service spring-boot:run
        if ($LASTEXITCODE -ne 0) { throw 'Chatbot startup failed. Check the service log.' }
    } finally { Pop-Location }
} finally {
    foreach ($key in $previous.Keys) { [Environment]::SetEnvironmentVariable($key, $previous[$key], 'Process') }
}

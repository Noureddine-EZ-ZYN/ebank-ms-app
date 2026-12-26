param(
    [string]$KeycloakUrl = "http://localhost:8180",
    [string]$GatewayUrl = "http://localhost:9999",
    [string]$BotServiceUrl = "http://localhost:8060",
    [string]$CreditServiceUrl = "http://localhost:8059",
    [string]$ConversationId = "demo-observability",
    [string]$Query = "",
    [string]$GatewayLog = "$env:TEMP\ebank-observability\gateway-service.log",
    [string]$BotLog = "$env:TEMP\ebank-observability\ebank-bot.log",
    [string]$CreditLog = "$env:TEMP\ebank-observability\credit-service.log",
    [int]$LogWaitMilliseconds = 800,
    [switch]$SkipLogCheck,
    [switch]$SimulateOutage,
    [int]$StartupTimeoutSeconds = 120
)

$ErrorActionPreference = "Stop"
$repoRoot = Split-Path -Parent $PSScriptRoot
$creditUri = [Uri]$CreditServiceUrl
$creditPort = $creditUri.Port

$script:failed = 0

function Write-Step {
    param([string]$Message)
    Write-Host "`n=== $Message ===" -ForegroundColor Cyan
}

function Fail {
    param([string]$Message)
    $script:failed++
    Write-Host "[FAIL] $Message" -ForegroundColor Red
}

function ConvertTo-TextContent {
    param($Content)

    if ($null -eq $Content) {
        return ""
    }
    if ($Content -is [byte[]]) {
        return [Text.Encoding]::UTF8.GetString($Content)
    }
    return [string]$Content
}

function Test-Health {
    param([string]$BaseUrl)

    try {
        $response = Invoke-WebRequest -Method Get -Uri "$BaseUrl/actuator/health" `
            -UseBasicParsing -TimeoutSec 5
        $content = ConvertTo-TextContent $response.Content
        return ($response.StatusCode -eq 200 -and $content -match '"status"\s*:\s*"UP"')
    } catch {
        return $false
    }
}

function Get-KeycloakToken {
    param([hashtable]$Form)

    $encoded = ($Form.GetEnumerator() | ForEach-Object {
        "{0}={1}" -f [uri]::EscapeDataString([string]$_.Key), [uri]::EscapeDataString([string]$_.Value)
    }) -join "&"

    $response = Invoke-RestMethod -Method Post `
        -Uri "$KeycloakUrl/realms/ebank/protocol/openid-connect/token" `
        -ContentType "application/x-www-form-urlencoded" `
        -Body $encoded `
        -TimeoutSec 20
    if (-not $response.access_token) {
        throw "Reponse Keycloak sans access_token."
    }
    return $response.access_token
}

function Get-ApiResult {
    param(
        [string]$Method,
        [string]$Uri,
        [string]$Token = "",
        [hashtable]$Headers = @{}
    )

    $requestHeaders = @{}
    foreach ($key in $Headers.Keys) {
        $requestHeaders[$key] = $Headers[$key]
    }
    if ($Token) {
        $requestHeaders["Authorization"] = "Bearer $Token"
    }

    $params = @{
        Method = $Method
        Uri = $Uri
        Headers = $requestHeaders
        UseBasicParsing = $true
        TimeoutSec = 90
    }

    try {
        $response = Invoke-WebRequest @params
        $traceId = $null
        $contentType = ""
        $retryAfter = ""
        try { $traceId = [string]$response.Headers["X-Trace-Id"] } catch { }
        try { $contentType = [string]$response.Headers["Content-Type"] } catch { }
        try { $retryAfter = [string]$response.Headers["Retry-After"] } catch { }
        return [pscustomobject]@{
            Status = [int]$response.StatusCode
            Content = ConvertTo-TextContent $response.Content
            TraceId = $traceId
            ContentType = $contentType
            RetryAfter = $retryAfter
        }
    } catch {
        $response = $_.Exception.Response
        $status = 0
        $content = ""
        $traceId = $null
        $contentType = ""
        $retryAfter = ""
        if ($response) {
            try { $status = [int]$response.StatusCode } catch { }
            try { $traceId = [string]$response.Headers["X-Trace-Id"] } catch { }
            try { $contentType = [string]$response.Headers["Content-Type"] } catch { }
            try { $retryAfter = [string]$response.Headers["Retry-After"] } catch { }
            try {
                if ($_.ErrorDetails -and $_.ErrorDetails.Message) {
                    $content = ConvertTo-TextContent $_.ErrorDetails.Message
                } elseif ($response -is [System.Net.HttpWebResponse]) {
                    $stream = $response.GetResponseStream()
                    if ($stream) {
                        $reader = New-Object System.IO.StreamReader($stream)
                        $content = $reader.ReadToEnd()
                        $reader.Close()
                    }
                }
            } catch { }
        }
        if (-not $status) {
            throw
        }
        return [pscustomobject]@{
            Status = $status
            Content = $content
            TraceId = $traceId
            ContentType = $contentType
            RetryAfter = $retryAfter
        }
    }
}

function Invoke-Chat {
    param(
        [string]$Token,
        [string]$Conversation,
        [string]$Prompt
    )

    $uri = "$GatewayUrl/EBANK-BOT/chat?query=$([uri]::EscapeDataString($Prompt))" +
           "&conversationId=$([uri]::EscapeDataString($Conversation))"
    return Get-ApiResult -Method Get -Uri $uri -Token $Token
}

function Show-ChatResult {
    param([string]$Label, [object]$Result)

    $meta = "[{0}] HTTP {1}  X-Trace-Id={2}  Content-Type={3}" -f $Label, $Result.Status, $Result.TraceId, $Result.ContentType
    if ($Result.RetryAfter) {
        $meta += "  Retry-After=$($Result.RetryAfter)"
    }
    Write-Host $meta
    $preview = $Result.Content
    if ($preview.Length -gt 900) {
        $preview = $preview.Substring(0, 900) + "..."
    }
    if ($preview) {
        Write-Host $preview
    }
}

function Get-TraceLines {
    param([string]$Path, [string]$TraceId)

    if (-not (Test-Path -LiteralPath $Path)) {
        return @()
    }
    return @(Select-String -LiteralPath $Path -SimpleMatch -Pattern $TraceId -ErrorAction SilentlyContinue |
        ForEach-Object { $_.Line })
}

function Write-SkippedLogCheck {
    param([string]$TraceId)

    Write-Host ("[INFO] Correlation dans les fichiers de logs ignoree (-SkipLogCheck). " +
        "Recherchez traceId={0} dans les consoles Run d'IntelliJ (gateway, bot, credit-service)." -f $TraceId) `
        -ForegroundColor Yellow
}

function Show-TraceInLogs {
    param(
        [string]$TraceId,
        [bool]$ExpectCreditService
    )

    if (-not $TraceId) {
        Fail "Aucun X-Trace-Id recupere : impossible de correler les logs."
        return
    }
    if ($LogWaitMilliseconds -gt 0) {
        Start-Sleep -Milliseconds $LogWaitMilliseconds
    }

    Write-Host "`nCorrelation des logs pour traceId=$TraceId" -ForegroundColor Cyan
    $targets = @(
        [pscustomobject]@{ Service = "gateway-service"; Path = $GatewayLog; Expected = $true },
        [pscustomobject]@{ Service = "ebank-bot"; Path = $BotLog; Expected = $true },
        [pscustomobject]@{ Service = "credit-service"; Path = $CreditLog; Expected = $ExpectCreditService }
    )

    foreach ($target in $targets) {
        if (-not (Test-Path -LiteralPath $target.Path)) {
            Write-Host ("  [{0}] log non disponible : {1}" -f $target.Service, $target.Path) -ForegroundColor Yellow
            Write-Host "      (Redirigez la sortie du service vers ce fichier ou adaptez le parametre de log.)"
            continue
        }

        $lines = @(Get-TraceLines -Path $target.Path -TraceId $TraceId)
        if ($lines.Count -gt 0) {
            if (-not $target.Expected) {
                Fail ("{0} contient le traceId {1} alors que le service devait etre indisponible." -f $target.Service, $TraceId)
                continue
            }
            Write-Host ("  [{0}] {1} ligne(s) avec ce traceId :" -f $target.Service, $lines.Count) -ForegroundColor Green
            $lines | Select-Object -First 8 | ForEach-Object {
                $excerpt = $_.Trim()
                if ($excerpt.Length -gt 240) {
                    $excerpt = $excerpt.Substring(0, 240) + "..."
                }
                Write-Host ("      {0}" -f $excerpt)
            }
        } elseif ($target.Expected) {
            Fail ("Le traceId {0} est absent des logs de {1} ({2})." -f $TraceId, $target.Service, $target.Path)
        } else {
            Write-Host ("  [{0}] aucune ligne avec ce traceId (attendu : le service etait indisponible)." -f $target.Service) -ForegroundColor Green
        }
    }
}

$creditWasRunning = Test-Health $CreditServiceUrl
$creditPid = $null

try {
    Write-Step "1. Etat de sante initial (gateway, bot, credit-service)"
    $gatewayUp = Test-Health $GatewayUrl
    $botUp = Test-Health $BotServiceUrl
    Write-Host ("gateway-service : {0}" -f $(if ($gatewayUp) { "UP" } else { "DOWN" }))
    Write-Host ("ebank-bot       : {0}" -f $(if ($botUp) { "UP" } else { "DOWN" }))
    Write-Host ("credit-service  : {0}" -f $(if ($creditWasRunning) { "UP" } else { "DOWN" }))

    if (-not $gatewayUp -or -not $botUp) {
        Fail "La gateway et ebank-bot doivent etre demarres pour la demonstration."
        exit 1
    }

    $token = Get-KeycloakToken @{
        grant_type = "password"
        client_id = "ebank-front"
        username = "mohammed"
        password = "client123"
        scope = "openid"
    }

    if ($SimulateOutage) {
        Write-Step "2. Simulation d'une indisponibilite de credit-service"
        if ($creditWasRunning) {
            $connection = Get-NetTCPConnection -LocalPort $creditPort -State Listen -ErrorAction SilentlyContinue |
                Select-Object -First 1
            if (-not $connection) {
                Fail "Impossible d'identifier le processus a l'ecoute sur le port $creditPort."
                exit 1
            }
            $creditPid = $connection.OwningProcess
            Write-Host "Arret volontaire de credit-service (PID $creditPid, port $creditPort)..."
            Stop-Process -Id $creditPid -Force
            $stopped = $false
            for ($i = 0; $i -lt 30; $i++) {
                if (-not (Test-Health $CreditServiceUrl)) {
                    $stopped = $true
                    break
                }
                Start-Sleep -Milliseconds 500
            }
            if (-not $stopped) {
                Fail "credit-service repond encore apres l'arret du PID $creditPid."
                exit 1
            }
        } else {
            Write-Host "credit-service est deja indisponible : poursuite du scenario."
        }

        Write-Host ("credit-service  : {0}" -f $(if (Test-Health $CreditServiceUrl) { "UP" } else { "DOWN" }))
        Write-Host ("ebank-bot       : {0}" -f $(if (Test-Health $BotServiceUrl) { "UP" } else { "DOWN" }))

        Write-Step "3. Appel du chatbot pendant la panne"
        $outageConversation = "$ConversationId-outage-" + [Guid]::NewGuid().ToString("N").Substring(0, 8)
        $outagePrompt = if ($Query) { $Query } else { "Je suis le client 1. Quelles sont mes demandes de credit ?" }
        $result = Invoke-Chat -Token $token -Conversation $outageConversation -Prompt $outagePrompt
        Show-ChatResult "chat pendant panne" $result

        if ($result.Status -eq 503) {
            Write-Host "[OK] Le chatbot repond 503." -ForegroundColor Green
        } else {
            Fail "Le chatbot devait repondre 503 pendant l'indisponibilite (obtenu HTTP $($result.Status))."
        }

        if ($result.Content -match "indisponible" -and
            $result.Content -notmatch "Connection refused|McpTransport|Exception|Stack trace") {
            Write-Host "[OK] Le message client est clair et ne contient pas l'erreur technique brute." -ForegroundColor Green
        } else {
            Fail "Le message client attendu est absent ou contient l'erreur technique brute."
        }

        if ($result.TraceId -and $result.Content -match [regex]::Escape($result.TraceId)) {
            Write-Host "[OK] La reference technique communiquee au client correspond au X-Trace-Id : $($result.TraceId)" -ForegroundColor Green
        } else {
            Fail "La reference de trace n'est pas coherente entre l'en-tete et le message client."
        }

        if ($result.RetryAfter -eq "30") {
            Write-Host "[OK] L'en-tete Retry-After vaut 30 secondes." -ForegroundColor Green
        } else {
            Fail "L'en-tete Retry-After devrait valoir 30 (obtenu : '$($result.RetryAfter)')."
        }

        if ($result.ContentType -match "text/plain" -and $result.ContentType -match "charset=UTF-8") {
            Write-Host "[OK] La reponse 503 est en text/plain;charset=UTF-8." -ForegroundColor Green
        } else {
            Fail "La reponse 503 doit etre text/plain;charset=UTF-8 (obtenu : '$($result.ContentType)')."
        }

        if ($SkipLogCheck) {
            Write-SkippedLogCheck $result.TraceId
        } else {
            Show-TraceInLogs -TraceId $result.TraceId -ExpectCreditService $false
        }

        Write-Host "`nLocalisation de la panne :" -ForegroundColor Cyan
        Write-Host "  - gateway-service et ebank-bot repondent UP ; credit-service est DOWN sur le port $creditPort."
        Write-Host "  - L'appel MCP emis par ebank-bot vers http://localhost:$creditPort/mcp echoue (connexion refusee)"
        Write-Host "    avant tout traitement metier : aucune ligne avec traceId=$($result.TraceId) dans credit-service."
        Write-Host "  - Dans ebank-bot, cherchez traceId=$($result.TraceId) : les lignes 'MCP tool call failed ..."
        Write-Host "    creditServiceUnavailable=true' et 'Credit service unavailable, returning friendly 503' localisent la panne."
    } else {
        Write-Step "2. Suivi d'un depot de credit depuis le chatbot"
        $conversation = "$ConversationId-" + [Guid]::NewGuid().ToString("N").Substring(0, 8)

        if ($Query) {
            $result = Invoke-Chat -Token $token -Conversation $conversation -Prompt $Query
            Show-ChatResult "chat" $result
            if ($result.Status -ne 200) {
                Fail "Le chatbot devait repondre 200 (obtenu HTTP $($result.Status))."
            }
        } else {
            $firstPrompt = "Je suis le client 1. Je veux deposer une demande de credit de 12000 MAD sur 24 mois."
            $first = Invoke-Chat -Token $token -Conversation $conversation -Prompt $firstPrompt
            Show-ChatResult "tour 1 - recapitulatif" $first
            if ($first.Status -ne 200) {
                Fail "Le premier tour du chatbot a echoue (HTTP $($first.Status)). Verifiez la cle Gemini de ebank-bot."
                exit 1
            }

            $second = Invoke-Chat -Token $token -Conversation $conversation -Prompt "Oui, je confirme."
            Show-ChatResult "tour 2 - confirmation et depot" $second
            if ($second.Status -ne 200) {
                Fail "Le second tour du chatbot a echoue (HTTP $($second.Status))."
            } else {
                Write-Host "[OK] Reponse du chatbot et X-Trace-Id recuperes." -ForegroundColor Green
                if ($SkipLogCheck) {
                    Write-SkippedLogCheck $second.TraceId
                } else {
                    Show-TraceInLogs -TraceId $second.TraceId -ExpectCreditService $true
                }
            }
            Write-Host "`nTrace suivie de bout en bout :"
            Write-Host "  conversationId = $conversation"
            Write-Host "  X-Trace-Id     = $($second.TraceId)"
            Write-Host "  gateway-service, ebank-bot (appels MCP) et credit-service partagent le meme traceId."
            Write-Host "  Dans credit-service : 'Credit request received' puis 'Credit request saved' portent ce traceId."
        }
    }
} finally {
    if ($SimulateOutage -and $creditWasRunning -and $creditPid) {
        Write-Step "4. Redemarrage de credit-service"
        $restartLogDir = "$env:TEMP\ebank-observability"
        New-Item -ItemType Directory -Force -Path $restartLogDir | Out-Null
        $outLog = Join-Path $restartLogDir "credit-service-restart.log"
        $errLog = Join-Path $restartLogDir "credit-service-restart.err.log"
        Start-Process -FilePath "cmd.exe" `
            -ArgumentList "/c `"cd /d `"$repoRoot`" && .\mvnw.cmd -f credit-service\pom.xml spring-boot:run > `"$outLog`" 2>&1`"" `
            -WorkingDirectory $repoRoot `
            -WindowStyle Hidden | Out-Null

        $deadline = (Get-Date).AddSeconds($StartupTimeoutSeconds)
        $up = $false
        while ((Get-Date) -lt $deadline) {
            if (Test-Health $CreditServiceUrl) {
                $up = $true
                break
            }
            Start-Sleep -Seconds 2
        }
        if ($up) {
            Write-Host ("[OK] credit-service redemarre et operationnel ({0})" -f $CreditServiceUrl) -ForegroundColor Green
            Write-Host ("      Logs de redemarrage : {0}" -f $outLog)
        } else {
            Fail "credit-service n'a pas redemarre dans le delai imparti. Consultez $outLog et $errLog."
        }
    }
}

if ($script:failed -gt 0) {
    exit 1
}
Write-Host "`nTermine." -ForegroundColor Green

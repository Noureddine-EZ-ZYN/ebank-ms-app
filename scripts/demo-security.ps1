param(
    [string]$KeycloakUrl = "http://localhost:8180",
    [string]$GatewayUrl = "http://localhost:9999",
    [string]$CustomerServiceUrl = "http://localhost:8056",
    [string]$EbankServiceUrl = "http://localhost:8057",
    [string]$CreditServiceUrl = "http://localhost:8059",
    [string]$BotServiceUrl = "http://localhost:8060",
    [string]$BotClientSecret = ""
)

$ErrorActionPreference = "Stop"

if (-not $BotClientSecret) {
    if ($env:EBANK_BOT_CLIENT_SECRET) {
        $BotClientSecret = $env:EBANK_BOT_CLIENT_SECRET
    } else {
        $BotClientSecret = "ebank-bot-secret"
    }
}

$script:passed = 0
$script:failed = 0

function Send-ApiRequest {
    param(
        [string]$Method,
        [string]$Uri,
        [string]$Token = "",
        [object]$Body = $null,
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
        TimeoutSec = 20
    }
    if ($null -ne $Body) {
        $params["ContentType"] = "application/json"
        $params["Body"] = ($Body | ConvertTo-Json -Depth 10 -Compress)
    }

    try {
        $response = Invoke-WebRequest @params
        return [pscustomobject]@{ Status = [int]$response.StatusCode; Content = $response.Content }
    } catch {
        $response = $_.Exception.Response
        if ($response -and $response.StatusCode) {
            $content = ""
            try {
                if ($_.ErrorDetails -and $_.ErrorDetails.Message) {
                    $content = $_.ErrorDetails.Message
                } elseif ($response -is [System.Net.HttpWebResponse]) {
                    $stream = $response.GetResponseStream()
                    if ($stream) {
                        $reader = New-Object System.IO.StreamReader($stream)
                        $content = $reader.ReadToEnd()
                        $reader.Close()
                    }
                }
            } catch {
                # Le corps de la reponse d'erreur n'est pas indispensable aux verifications.
            }
            return [pscustomobject]@{ Status = [int]$response.StatusCode; Content = $content }
        }
        throw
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

function Get-TokenSummary {
    param([string]$Token)

    $parts = $Token.Split(".")
    if ($parts.Length -lt 2) {
        return "token opaque"
    }
    $payload = $parts[1].Replace("-", "+").Replace("_", "/")
    switch ($payload.Length % 4) {
        2 { $payload += "==" }
        3 { $payload += "=" }
    }
    $json = [System.Text.Encoding]::UTF8.GetString([System.Convert]::FromBase64String($payload)) | ConvertFrom-Json
    $roles = "-"
    if ($json.realm_access -and $json.realm_access.roles) {
        $roles = ($json.realm_access.roles -join ",")
    }
    $customerId = "-"
    if ($null -ne $json.customer_id) {
        $customerId = [string]$json.customer_id
    }
    return "roles=[$roles] customer_id=$customerId"
}

function Assert-Status {
    param(
        [string]$Name,
        [int]$Expected,
        [object]$Response,
        [int[]]$Alternative = @()
    )

    $ok = ($Response.Status -eq $Expected) -or ($Alternative -contains $Response.Status)
    if ($ok) {
        $script:passed++
        Write-Host ("[OK]   {0} -> HTTP {1}" -f $Name, $Response.Status) -ForegroundColor Green
    } else {
        $suffix = ""
        if ($Alternative.Count -gt 0) {
            $suffix = "/" + ($Alternative -join "/")
        }
        $script:failed++
        Write-Host ("[FAIL] {0} -> HTTP {1} (attendu {2}{3})" -f $Name, $Response.Status, $Expected, $suffix) -ForegroundColor Red
    }
}

function Assert-Allowed {
    param([string]$Name, [object]$Response)

    if ($Response.Status -ge 200 -and $Response.Status -lt 500 -and $Response.Status -ne 401 -and $Response.Status -ne 403) {
        $script:passed++
        Write-Host ("[OK]   {0} -> HTTP {1} (acces autorise)" -f $Name, $Response.Status) -ForegroundColor Green
    } else {
        $script:failed++
        Write-Host ("[FAIL] {0} -> HTTP {1} (acces refuse ou erreur serveur)" -f $Name, $Response.Status) -ForegroundColor Red
    }
}

Write-Host "=== 1. Obtention des jetons aupres de Keycloak ($KeycloakUrl) ===" -ForegroundColor Cyan
try {
    $tokenClient = Get-KeycloakToken @{
        grant_type = "password"; client_id = "ebank-front"; username = "mohammed";
        password = "client123"; scope = "openid"
    }
    $tokenAdvisor = Get-KeycloakToken @{
        grant_type = "password"; client_id = "ebank-front"; username = "conseiller";
        password = "conseiller123"; scope = "openid"
    }
    $tokenBot = Get-KeycloakToken @{
        grant_type = "client_credentials"; client_id = "ebank-bot"; client_secret = $BotClientSecret
    }
} catch {
    Write-Host "[ERREUR] Impossible d'obtenir les jetons Keycloak : $($_.Exception.Message)" -ForegroundColor Red
    Write-Host "Verifiez que Keycloak tourne (docker compose up -d) et que le realm ebank a bien ete importe." -ForegroundColor Yellow
    exit 1
}
Write-Host ("client (mohammed)  : " + (Get-TokenSummary $tokenClient))
Write-Host ("conseiller         : " + (Get-TokenSummary $tokenAdvisor))
Write-Host ("bot (service)      : " + (Get-TokenSummary $tokenBot))

Write-Host "`n=== 2. Gateway : authentification et credits ===" -ForegroundColor Cyan
Assert-Status "Sans jeton, GET /credits est refuse" 401 (Send-ApiRequest -Method Get -Uri "$GatewayUrl/credits")
Assert-Status "CLIENT ne peut pas lister tous les credits" 403 (Send-ApiRequest -Method Get -Uri "$GatewayUrl/credits" -Token $tokenClient)
Assert-Status "CONSEILLER peut lister tous les credits" 200 (Send-ApiRequest -Method Get -Uri "$GatewayUrl/credits" -Token $tokenAdvisor)

$created = Send-ApiRequest -Method Post -Uri "$GatewayUrl/credits" -Token $tokenClient `
    -Headers @{ "X-Source-Channel" = "ANGULAR" } `
    -Body @{ customerId = 1; amount = 12000; durationMonths = 24; type = "PERSONAL" }
Assert-Status "CLIENT cree une demande de credit pour lui-meme" 201 $created

$createdId = $null
try {
    $createdId = ($created.Content | ConvertFrom-Json).id
} catch {
    $createdId = $null
}

Assert-Status "CLIENT ne peut pas creer un credit pour un autre client" 403 (Send-ApiRequest -Method Post -Uri "$GatewayUrl/credits" -Token $tokenClient -Body @{ customerId = 2; amount = 5000; durationMonths = 12; type = "PERSONAL" })
Assert-Status "CONSEILLER ne peut pas creer de demande de credit" 403 (Send-ApiRequest -Method Post -Uri "$GatewayUrl/credits" -Token $tokenAdvisor -Body @{ customerId = 1; amount = 5000; durationMonths = 12; type = "PERSONAL" })
Assert-Status "CLIENT lit ses propres demandes" 200 (Send-ApiRequest -Method Get -Uri "$GatewayUrl/credits/customer/1" -Token $tokenClient)
Assert-Status "CLIENT ne lit pas les demandes d'un autre client" 403 (Send-ApiRequest -Method Get -Uri "$GatewayUrl/credits/customer/2" -Token $tokenClient)
Assert-Status "CLIENT ne peut pas consulter /credits/customer/1 sans jeton" 401 (Send-ApiRequest -Method Get -Uri "$GatewayUrl/credits/customer/1")

if ($createdId) {
    Assert-Status "CLIENT ne peut pas accepter une demande" 403 (Send-ApiRequest -Method Put -Uri "$GatewayUrl/credits/$createdId/accept" -Token $tokenClient -Body @{ comment = "auto-accept" })
    Assert-Status "CONSEILLER accepte la demande" 200 (Send-ApiRequest -Method Put -Uri "$GatewayUrl/credits/$createdId/accept" -Token $tokenAdvisor -Body @{ comment = "Dossier conforme" })
    Assert-Status "CLIENT relit sa demande traitee" 200 (Send-ApiRequest -Method Get -Uri "$GatewayUrl/credits/$createdId" -Token $tokenClient)
} else {
    $script:failed++
    Write-Host "[FAIL] Identifiant de la demande creee introuvable : verifications d'acceptation ignorees" -ForegroundColor Red
}

Write-Host "`n=== 3. Ebank-service : liste des comptes reservee au conseiller ===" -ForegroundColor Cyan
Assert-Status "Sans jeton, GET /EBANK-SERVICE/accounts est refuse" 401 (Send-ApiRequest -Method Get -Uri "$GatewayUrl/EBANK-SERVICE/accounts")
Assert-Status "CLIENT ne peut pas lister les comptes" 403 (Send-ApiRequest -Method Get -Uri "$GatewayUrl/EBANK-SERVICE/accounts" -Token $tokenClient)
Assert-Status "CLIENT ne peut pas lire un compte par id" 403 (Send-ApiRequest -Method Get -Uri "$GatewayUrl/EBANK-SERVICE/accounts/acc-1" -Token $tokenClient)
Assert-Status "Le jeton BOT ne peut pas lister les comptes" 403 (Send-ApiRequest -Method Get -Uri "$GatewayUrl/EBANK-SERVICE/accounts" -Token $tokenBot)
Assert-Status "CONSEILLER peut lister les comptes" 200 (Send-ApiRequest -Method Get -Uri "$GatewayUrl/EBANK-SERVICE/accounts" -Token $tokenAdvisor)

Write-Host "`n=== 4. Customer-service : perimetre clients ===" -ForegroundColor Cyan
Assert-Status "Sans jeton, GET /CUSTOMER-SERVICE/customers est refuse" 401 (Send-ApiRequest -Method Get -Uri "$GatewayUrl/CUSTOMER-SERVICE/customers")
Assert-Status "CLIENT ne peut pas lister les clients" 403 (Send-ApiRequest -Method Get -Uri "$GatewayUrl/CUSTOMER-SERVICE/customers" -Token $tokenClient)
Assert-Status "CONSEILLER peut lister les clients" 200 (Send-ApiRequest -Method Get -Uri "$GatewayUrl/CUSTOMER-SERVICE/customers" -Token $tokenAdvisor)
Assert-Status "CLIENT lit sa propre fiche client" 200 (Send-ApiRequest -Method Get -Uri "$GatewayUrl/CUSTOMER-SERVICE/customers/1" -Token $tokenClient)
Assert-Status "CLIENT ne lit pas la fiche d'un autre client" 403 (Send-ApiRequest -Method Get -Uri "$GatewayUrl/CUSTOMER-SERVICE/customers/2" -Token $tokenClient)

Write-Host "`n=== 5. Notification-service : decisions client et nouvelles demandes conseiller ===" -ForegroundColor Cyan
Assert-Status "CLIENT lit ses propres notifications (decisions)" 200 (Send-ApiRequest -Method Get -Uri "$GatewayUrl/NOTIFICATION-SERVICE/notifications/customer/1" -Token $tokenClient)
Assert-Status "CLIENT ne lit pas les notifications d'un autre client" 403 (Send-ApiRequest -Method Get -Uri "$GatewayUrl/NOTIFICATION-SERVICE/notifications/customer/2" -Token $tokenClient)
Assert-Status "CLIENT ne peut pas lister toutes les notifications" 403 (Send-ApiRequest -Method Get -Uri "$GatewayUrl/NOTIFICATION-SERVICE/notifications" -Token $tokenClient)
Assert-Status "CLIENT ne peut pas marquer toutes les notifications conseiller comme lues" 403 (Send-ApiRequest -Method Put -Uri "$GatewayUrl/NOTIFICATION-SERVICE/notifications/read-all" -Token $tokenClient -Body @{})
Assert-Status "CONSEILLER peut lister toutes ses notifications (nouvelles demandes)" 200 (Send-ApiRequest -Method Get -Uri "$GatewayUrl/NOTIFICATION-SERVICE/notifications" -Token $tokenAdvisor)
Assert-Status "Le compte technique BOT n'accede pas aux notifications" 403 (Send-ApiRequest -Method Get -Uri "$GatewayUrl/NOTIFICATION-SERVICE/notifications/customer/1" -Token $tokenBot)

Write-Host "`n=== 6. Chatbot : utilisateurs autorises, jeton BOT refuse ===" -ForegroundColor Cyan
Assert-Status "Sans jeton, /chat du bot est refuse" 401 (Send-ApiRequest -Method Get -Uri "$BotServiceUrl/chat?query=bonjour")
Assert-Status "Le jeton BOT ne peut pas appeler /chat directement" 403 (Send-ApiRequest -Method Get -Uri "$BotServiceUrl/chat?query=bonjour" -Token $tokenBot)
Assert-Status "Le jeton BOT ne peut pas passer par la Gateway vers le bot" 403 (Send-ApiRequest -Method Get -Uri "$GatewayUrl/EBANK-BOT/chat?query=bonjour" -Token $tokenBot)
Assert-Status "Le jeton BOT ne peut pas appeler /telegram/bot-info" 403 (Send-ApiRequest -Method Get -Uri "$BotServiceUrl/telegram/bot-info" -Token $tokenBot)

Write-Host "`n=== 7. Endpoints internes Telegram et serveurs MCP ===" -ForegroundColor Cyan
Assert-Status "Sans jeton, customer-service direct est refuse" 401 (Send-ApiRequest -Method Get -Uri "$CustomerServiceUrl/customers")
Assert-Status "Le jeton BOT lit une fiche client (outils MCP)" 200 (Send-ApiRequest -Method Get -Uri "$CustomerServiceUrl/customers/1" -Token $tokenBot)
Assert-Status "Le jeton BOT ne peut pas lister tous les clients" 403 (Send-ApiRequest -Method Get -Uri "$CustomerServiceUrl/customers" -Token $tokenBot)
Assert-Status "Le jeton BOT verifie une liaison Telegram inconnue" 404 (Send-ApiRequest -Method Get -Uri "$CustomerServiceUrl/telegram-links/by-chat/999999" -Token $tokenBot)
Assert-Status "Un CLIENT ne peut pas utiliser /telegram-links/by-chat" 403 (Send-ApiRequest -Method Get -Uri "$CustomerServiceUrl/telegram-links/by-chat/999999" -Token $tokenClient)

$mcpBody = @{
    jsonrpc = "2.0"; id = 1; method = "initialize";
    params = @{
        protocolVersion = "2025-03-26"; capabilities = @{};
        clientInfo = @{ name = "demo-security"; version = "1.0" }
    }
}
Assert-Status "Sans jeton, POST /mcp credit-service est refuse" 401 (Send-ApiRequest -Method Post -Uri "$CreditServiceUrl/mcp" -Body $mcpBody)
Assert-Status "Un CLIENT ne peut pas appeler /mcp customer-service" 403 (Send-ApiRequest -Method Post -Uri "$CustomerServiceUrl/mcp" -Token $tokenClient -Body $mcpBody)
Assert-Status "Un CLIENT ne peut pas appeler /mcp ebank-service" 403 (Send-ApiRequest -Method Post -Uri "$EbankServiceUrl/mcp" -Token $tokenClient -Body $mcpBody)
Assert-Status "Un CLIENT ne peut pas appeler /mcp credit-service" 403 (Send-ApiRequest -Method Post -Uri "$CreditServiceUrl/mcp" -Token $tokenClient -Body $mcpBody)
Assert-Allowed "Le jeton BOT accede au /mcp customer-service" (Send-ApiRequest -Method Post -Uri "$CustomerServiceUrl/mcp" -Token $tokenBot -Body $mcpBody)
Assert-Allowed "Le jeton BOT accede au /mcp ebank-service" (Send-ApiRequest -Method Post -Uri "$EbankServiceUrl/mcp" -Token $tokenBot -Body $mcpBody)
Assert-Allowed "Le jeton BOT accede au /mcp credit-service" (Send-ApiRequest -Method Post -Uri "$CreditServiceUrl/mcp" -Token $tokenBot -Body $mcpBody)

Write-Host "`n=== Resultat ===" -ForegroundColor Cyan
Write-Host ("Verifications reussies : {0}" -f $script:passed) -ForegroundColor Green
Write-Host ("Verifications echouees : {0}" -f $script:failed) -ForegroundColor $(if ($script:failed -gt 0) { "Red" } else { "Green" })

if ($script:failed -gt 0) {
    exit 1
}

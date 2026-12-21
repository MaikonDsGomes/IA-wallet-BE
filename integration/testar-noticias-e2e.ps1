[CmdletBinding()]
param(
    [string]$BackendUrl = 'http://127.0.0.1:18080',
    [string]$NoticiasUrl = 'http://127.0.0.1:18081',
    [switch]$Indisponibilidade,
    [switch]$PersistenciaMySql
)

$ErrorActionPreference = 'Stop'
$script:falhas = 0
$api = "$BackendUrl/api/v1"
$feed = "$api/carteira/noticias"
$busca = "$NoticiasUrl/api/noticias/buscar"

function Invoke-ApiRequest {
    param([string]$Url, [string]$Token, [string]$Method = 'GET', [object]$Payload)
    $params = @{ Uri = $Url; Method = $Method; SkipHttpErrorCheck = $true; TimeoutSec = 20 }
    if ($Token) { $params.Headers = @{ Authorization = "Bearer $Token" } }
    if ($null -ne $Payload) {
        $params.ContentType = 'application/json'
        $params.Body = ConvertTo-Json -InputObject $Payload -Depth 8 -Compress
    }
    $response = Invoke-WebRequest @params
    $json = if ($response.Content -and $response.Headers['Content-Type'] -match 'json') {
        ConvertFrom-Json -InputObject $response.Content -Depth 40
    }
    [pscustomobject]@{ Status = [int]$response.StatusCode; Json = $json }
}

function Test-ApiResult {
    param([string]$Name, [bool]$Passed, [string]$Evidence)
    $label = if ($Passed) { 'OK' } else { $script:falhas++; 'FALHOU' }
    Write-Host "[$label] $Name ($Evidence)"
}

function New-TestAccount {
    param([string]$Name)
    $code = [guid]::NewGuid().ToString('N')
    $credentials = @{ email = "noticias-$code@example.test"; senha = [guid]::NewGuid().ToString('N') }
    $register = Invoke-ApiRequest "$api/auth/register" -Method POST -Payload ($credentials + @{ nome = $Name })
    Test-ApiResult "Cadastro $Name" ($register.Status -eq 201) "HTTP $($register.Status)"
    if ($register.Status -ne 201) { throw 'Cadastro indisponível.' }
    $login = Invoke-ApiRequest "$api/auth/login" -Method POST -Payload $credentials
    Test-ApiResult "Login $Name" ($login.Status -eq 200 -and $login.Json.data.accessToken) "HTTP $($login.Status)"
    if (!$login.Json.data.accessToken) { throw 'Login indisponível.' }
    $login.Json.data
}

function Add-TestPosition {
    param([string]$Token, [string]$Ticker)
    $catalog = Invoke-ApiRequest "$api/ativos" $Token
    $asset = $catalog.Json.data | Where-Object codigo -EQ $Ticker | Select-Object -First 1
    if (!$asset.id) { throw "Catálogo sem $Ticker. HTTP $($catalog.Status)." }
    $purchase = Invoke-ApiRequest "$api/carteira/posicoes/compra" $Token -Method POST -Payload @{
        ativoId = $asset.id; quantidade = 1; precoUnitario = 30
    }
    Test-ApiResult "Registro de $Ticker" ($purchase.Status -eq 200) "HTTP $($purchase.Status)"
}

$health = Invoke-ApiRequest "$api/public/health"
Test-ApiResult 'Saúde do backend' ($health.Status -eq 200) "HTTP $($health.Status)"
$a = New-TestAccount 'Carteira Teste A'

if ($Indisponibilidade) {
    Add-TestPosition $a.accessToken 'PETR4'
    $failed = Invoke-ApiRequest $feed $a.accessToken
    $kpis = Invoke-ApiRequest "$api/carteira/kpis" $a.accessToken
    Test-ApiResult 'Falha de notícias observável' ($failed.Status -in 500, 502, 503, 504) "HTTP $($failed.Status)"
    Test-ApiResult 'KPIs disponíveis' ($kpis.Status -eq 200) "HTTP $($kpis.Status)"
    exit [int]($script:falhas -gt 0)
}

$b = New-TestAccount 'Carteira Teste B'
$preflight = Invoke-WebRequest $feed -Method OPTIONS -SkipHttpErrorCheck -TimeoutSec 15 -Headers @{
    Origin = 'http://localhost:4200'
    'Access-Control-Request-Method' = 'GET'
    'Access-Control-Request-Headers' = 'authorization'
}
$origin = $preflight.Headers['Access-Control-Allow-Origin']
Test-ApiResult 'CORS para Angular local' ($preflight.StatusCode -eq 200 -and $origin -contains 'http://localhost:4200') "HTTP $([int]$preflight.StatusCode), origem=$origin"
$meA = Invoke-ApiRequest "$api/usuarios/me" $a.accessToken
$meB = Invoke-ApiRequest "$api/usuarios/me" $b.accessToken
Test-ApiResult 'Identidades distintas' ($meA.Status -eq 200 -and $meB.Status -eq 200 -and
    $meA.Json.data.nome -eq 'Carteira Teste A' -and $meB.Json.data.nome -eq 'Carteira Teste B' -and
    $meA.Json.data.email -ne $meB.Json.data.email) "HTTP $($meA.Status)/$($meB.Status)"

foreach ($token in @('', $a.refreshToken)) {
    $backendAuth = Invoke-ApiRequest $feed $token
    $microAuth = Invoke-ApiRequest $busca $token -Method POST -Payload @{ tickers = @('PETR4') }
    $credential = if ($token) { 'refresh token' } else { 'sem token' }
    $evidence = "backend HTTP $($backendAuth.Status), microsserviço HTTP $($microAuth.Status)"
    Test-ApiResult "Notícias protegidas $credential" ($backendAuth.Status -eq 401 -and $microAuth.Status -eq 401) $evidence
}

$empty = Invoke-ApiRequest $feed $a.accessToken
Test-ApiResult 'Carteira vazia' ($empty.Status -eq 200 -and $null -ne $empty.Json.data.results -and
    $empty.Json.data.results.Count -eq 0) "HTTP $($empty.Status)"

foreach ($scenario in @(@{ User = $a; Ticker = 'PETR4' }, @{ User = $b; Ticker = 'VALE3' })) {
    $ticker = $scenario.Ticker
    Add-TestPosition $scenario.User.accessToken $ticker
    $response = Invoke-ApiRequest $feed $scenario.User.accessToken
    $rows = @($response.Json.data.results | Where-Object { $_ })
    $news = $rows | ForEach-Object { $_.news } | Select-Object -First 1
    $evidence = "HTTP $($response.Status), tickers=[$($rows.ticker -join ', ')], fonte=$($news.source)"
    Test-ApiResult "Feed exclusivo de $ticker" ($response.Status -eq 200 -and $rows.Count -eq 1 -and
        $rows[0].ticker -eq $ticker -and $news.title -and $news.source -and $news.publishedAt -and $news.url) $evidence
}

$direct = Invoke-ApiRequest $busca $a.accessToken -Method POST -Payload @{ tickers = @(' petr4 ', 'PETR4', 'VALE3') }
Test-ApiResult 'Normalização no microsserviço' ($direct.Status -eq 200 -and
    ($direct.Json.results.ticker -join ',') -eq 'PETR4,VALE3') "HTTP $($direct.Status), tickers=$($direct.Json.results.ticker -join ',')"
$invalid = Invoke-ApiRequest $busca $a.accessToken -Method POST -Payload @{ tickers = @() }
Test-ApiResult 'Microsserviço valida lista vazia' ($invalid.Status -eq 400) "HTTP $($invalid.Status)"
$renewed = Invoke-ApiRequest "$api/auth/refresh" -Method POST -Payload @{ refreshToken = $a.refreshToken }
$renewedFeed = if ($renewed.Json.data.accessToken) {
    Invoke-ApiRequest $feed $renewed.Json.data.accessToken
}
$samePortfolio = $renewed.Status -eq 200 -and $renewedFeed.Status -eq 200 -and
    ($renewedFeed.Json.data.results.ticker -join ',') -eq 'PETR4'
Test-ApiResult 'Renovação de acesso preserva carteira' $samePortfolio "refresh HTTP $($renewed.Status), notícias HTTP $($renewedFeed.Status)"

if ($PersistenciaMySql) {
    if (!$env:NEWS_E2E_ADMIN_EMAIL -or !$env:NEWS_E2E_ADMIN_PASSWORD) {
        throw 'Configure as credenciais do administrador descartável para o cenário MySQL.'
    }
    $noticias = "$NoticiasUrl/api/noticias"
    $admin = Invoke-ApiRequest "$api/auth/login" -Method POST -Payload @{
        email = $env:NEWS_E2E_ADMIN_EMAIL
        senha = $env:NEWS_E2E_ADMIN_PASSWORD
    }
    $adminToken = $admin.Json.data.accessToken
    if (!$adminToken) { throw "Login administrativo indisponível. HTTP $($admin.Status)." }

    $tickers = @('PETR4', 'VALE3')
    $denied = Invoke-ApiRequest "$noticias/importar" $a.accessToken -Method POST -Payload $tickers
    Test-ApiResult 'Usuário comum não pode importar notícias' ($denied.Status -eq 403) "HTTP $($denied.Status)"

    $import = Invoke-ApiRequest "$noticias/importar" $adminToken -Method POST -Payload $tickers
    Test-ApiResult 'Importação persiste duas notícias' ($import.Status -eq 200 -and $import.Json -eq 2) "HTTP $($import.Status), inseridas=$($import.Json)"
    $repeat = Invoke-ApiRequest "$noticias/importar" $adminToken -Method POST -Payload $tickers
    Test-ApiResult 'Reimportação não duplica as notícias' ($repeat.Status -eq 200 -and $repeat.Json -eq 0) "HTTP $($repeat.Status), inseridas=$($repeat.Json)"

    $feedA = Invoke-ApiRequest $noticias $a.accessToken
    $feedB = Invoke-ApiRequest $noticias $b.accessToken
    Test-ApiResult 'Feeds JDBC filtrados pelas carteiras' ($feedA.Status -eq 200 -and $feedB.Status -eq 200 -and
        @($feedA.Json).Count -eq 1 -and @($feedB.Json).Count -eq 1 -and
        $feedA.Json.titulo -like '*PETR4' -and $feedB.Json.titulo -like '*VALE3') "HTTP $($feedA.Status)/$($feedB.Status)"
    if (!$feedA.Json.id) { throw 'Feed JDBC de teste sem notícia para marcar como lida.' }

    $read = Invoke-ApiRequest "$noticias/$($feedA.Json.id)/lida" $a.accessToken -Method POST
    $afterA = Invoke-ApiRequest $noticias $a.accessToken
    $afterB = Invoke-ApiRequest $noticias $b.accessToken
    Test-ApiResult 'Leitura gravada somente para a conta A' ($read.Status -eq 204 -and
        $afterA.Status -eq 200 -and @($afterA.Json | Where-Object { $_ }).Count -eq 0 -and
        $afterB.Status -eq 200 -and $afterB.Json.id -eq $feedB.Json.id) "marcação HTTP $($read.Status), feeds HTTP $($afterA.Status)/$($afterB.Status)"

    $generated = Invoke-ApiRequest "$noticias/resumo-diario" $b.accessToken -Method POST
    $stored = Invoke-ApiRequest "$noticias/resumo-diario" $b.accessToken
    Test-ApiResult 'Resumo diário gravado e recuperado' ($generated.Status -eq 200 -and $stored.Status -eq 200 -and
        $generated.Json.texto -and $generated.Json.texto -eq $stored.Json.texto) "HTTP $($generated.Status)/$($stored.Status)"
}
exit [int]($script:falhas -gt 0)

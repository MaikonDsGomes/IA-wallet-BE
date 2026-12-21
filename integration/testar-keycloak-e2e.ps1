[CmdletBinding()]
param([string]$KeycloakUrl='http://localhost:18090', [string]$BackendUrl='http://localhost:8080',
      [string]$NoticiasUrl='http://localhost:8081', [string]$FrontendUrl='http://localhost:4200',
      [string]$AdminUsername='admin')

$ErrorActionPreference = 'Stop'
$issuer = "$KeycloakUrl/realms/investwallet"
$oidc = "$issuer/protocol/openid-connect"
$api = "$BackendUrl/api/v1"
$formType = 'application/x-www-form-urlencoded'
$callbackUrl = "$FrontendUrl/dashboard"

function Assert-Result([bool]$Passed, [string]$Message) {
    if (!$Passed) { throw $Message }
    Write-Host "[OK] $Message"
}

function ConvertTo-Base64Url([byte[]]$Bytes) {
    [Convert]::ToBase64String($Bytes).TrimEnd('=').Replace('+','-').Replace('/','_')
}

function New-TestIdentity([string]$Name, [string]$KnownEmail = '') {
    $admin = Invoke-RestMethod "$KeycloakUrl/realms/master/protocol/openid-connect/token" -Method POST -ContentType $formType -Body @{
        client_id = 'admin-cli'; grant_type = 'password'; username = $AdminUsername; password = $env:KEYCLOAK_E2E_ADMIN_PASSWORD
    }
    $username = 'oidc-' + [guid]::NewGuid().ToString('N')
    $password = [guid]::NewGuid().ToString('N')
    $email = if ($KnownEmail) { $KnownEmail } else { "$username@example.test" }
    $body = @{
        username = $username; firstName = $Name; lastName = 'E2E'; email = $email; enabled = $true; emailVerified = $true
        credentials = @(@{ type = 'password'; value = $password; temporary = $false })
    } | ConvertTo-Json -Depth 5 -Compress
    $headers = @{ Authorization = "Bearer $($admin.access_token)" }
    $null = Invoke-RestMethod "$KeycloakUrl/admin/realms/investwallet/users" -Headers $headers -Method POST -ContentType 'application/json' -Body $body
    @{ Username = $username; Password = $password; Email = $email }
}

function Get-TestTokens([hashtable]$Account) {
    $handler = [Net.Http.HttpClientHandler]::new()
    $handler.AllowAutoRedirect = $false
    $client = [Net.Http.HttpClient]::new($handler)
    try {
        $client.Timeout = [TimeSpan]::FromSeconds(20)
        $verifier = ConvertTo-Base64Url ([Security.Cryptography.RandomNumberGenerator]::GetBytes(32))
        $challenge = ConvertTo-Base64Url ([Security.Cryptography.SHA256]::HashData([Text.Encoding]::ASCII.GetBytes($verifier)))
        $state = [guid]::NewGuid().ToString('N')
        $redirect = [Uri]::EscapeDataString($callbackUrl)
        $url = "$oidc/auth?client_id=investwallet-web&response_type=code&scope=openid%20profile%20email&redirect_uri=$redirect&state=$state&code_challenge=$challenge&code_challenge_method=S256"
        $page = $client.GetAsync($url).GetAwaiter().GetResult()
        $page.EnsureSuccessStatusCode() | Out-Null
        $html = $page.Content.ReadAsStringAsync().GetAwaiter().GetResult()
        $match = [regex]::Match($html, '<form\b[^>]*\bid="kc-form-login"[^>]*\baction="([^"]+)"', 'IgnoreCase')
        if (!$match.Success) { throw 'Formulário do Keycloak não encontrado.' }
        $action = [Uri][Net.WebUtility]::HtmlDecode($match.Groups[1].Value)
        if ($action.GetLeftPart([UriPartial]::Authority) -ne ([Uri]$issuer).GetLeftPart([UriPartial]::Authority) -or
            !$action.AbsolutePath.StartsWith('/realms/investwallet/login-actions/')) { throw 'Destino inesperado do formulário.' }
        $fields = [Collections.Generic.Dictionary[string,string]]::new()
        $fields.Add('username', $Account.Username)
        $fields.Add('password', $Account.Password)
        $submit = [Net.Http.HttpRequestMessage]::new([Net.Http.HttpMethod]::Post, $action)
        $submit.Content = [Net.Http.FormUrlEncodedContent]::new($fields)
        if ($action.IsLoopback -and $action.Scheme -eq 'http' -and $page.Headers.Contains('Set-Cookie')) {
            # A pilha HTTP do teste não aplica a exceção de localhost para cookies Secure dos navegadores.
            $cookies = $page.Headers.GetValues('Set-Cookie') | ForEach-Object { ($_ -split ';', 2)[0] }
            $null = $submit.Headers.TryAddWithoutValidation('Cookie', ($cookies -join '; '))
        }
        $signedIn = $client.SendAsync($submit).GetAwaiter().GetResult()
        $callback = $signedIn.Headers.Location
        if ([int]$signedIn.StatusCode -ne 302 -or !$callback -or $callback.GetLeftPart([UriPartial]::Path) -ne $callbackUrl) {
            throw "Callback OIDC ausente. HTTP $([int]$signedIn.StatusCode)."
        }
        $query = @{}
        foreach ($part in $callback.Query.TrimStart('?').Split('&')) {
            $pair = $part -split '=', 2
            if ($pair.Count -eq 2) { $query[$pair[0]] = [Uri]::UnescapeDataString($pair[1]) }
        }
        if ($query.state -ne $state -or !$query.code) { throw 'Callback sem código ou com estado incorreto.' }
        Invoke-RestMethod "$oidc/token" -Method POST -ContentType $formType -Body @{
            grant_type = 'authorization_code'; client_id = 'investwallet-web'; redirect_uri = $callbackUrl
            code = $query.code; code_verifier = $verifier
        }
    } finally {
        $client.Dispose()
    }
}

function Invoke-TestApi([string]$Url, [string]$Token, [string]$Method='GET', [object]$Body) {
    $parameters = @{ SkipHttpErrorCheck = $true; StatusCodeVariable = 'status'; ResponseHeadersVariable = 'headers'; TimeoutSec = 20; Method = $Method }
    if ($Token) { $parameters.Headers = @{ Authorization = "Bearer $Token" } }
    if ($null -ne $Body) {
        $parameters.ContentType = 'application/json'
        $parameters.Body = ConvertTo-Json -InputObject $Body -Depth 6 -Compress
    }
    $data = Invoke-RestMethod $Url @parameters
    @{ Status = [int]$status; Body = $data; Challenge = $headers['WWW-Authenticate'] -join '' }
}

if (!$env:KEYCLOAK_E2E_ADMIN_PASSWORD) { throw 'Defina KEYCLOAK_E2E_ADMIN_PASSWORD para o Keycloak descartável.' }
$catalog = $null
foreach ($scenario in @(@{Name = 'Alice'; Ticker = 'PETR4'}, @{Name = 'Bruno'; Ticker = 'VALE3'})) {
    $account = New-TestIdentity $scenario.Name
    $tokens = Get-TestTokens $account
    Assert-Result ($tokens.access_token -and $tokens.refresh_token) "Authorization Code com PKCE para $($scenario.Name)"
    $me = Invoke-TestApi "$api/usuarios/me" $tokens.access_token
    if ($me.Status -ne 200) {
        $segment = $tokens.access_token.Split('.')[1].Replace('-', '+').Replace('_', '/')
        $segment = $segment.PadRight([int]([Math]::Ceiling($segment.Length / 4.0) * 4), '=')
        $claims = [Text.Encoding]::UTF8.GetString([Convert]::FromBase64String($segment)) | ConvertFrom-Json
        [pscustomobject]@{ issuer = $claims.iss; audience = ($claims.aud -join ','); type = $claims.typ
            hasSubject = [bool]$claims.sub; emailVerified = $claims.email_verified; exp = $claims.exp } | Write-Host
    }
    Assert-Result ($me.Status -eq 200 -and $me.Body.data.email -eq $account.Email) "Provisionamento de $($scenario.Name), HTTP $($me.Status) $($me.Challenge)"
    $empty = Invoke-TestApi "$api/carteira/noticias" $tokens.access_token
    Assert-Result ($empty.Status -eq 200 -and $empty.Body.data.results.Count -eq 0) "Carteira vazia de $($scenario.Name)"
    if (!$catalog) { $catalog = (Invoke-TestApi "$api/ativos" $tokens.access_token).Body.data }
    $asset = $catalog | Where-Object codigo -EQ $scenario.Ticker | Select-Object -First 1
    $purchase = Invoke-TestApi "$api/carteira/posicoes/compra" $tokens.access_token POST @{
        ativoId = $asset.id; quantidade = 1; precoUnitario = 30
    }
    Assert-Result ($purchase.Status -eq 200) "Registro de $($scenario.Ticker), HTTP $($purchase.Status)"
    $feed = Invoke-TestApi "$api/carteira/noticias" $tokens.access_token
    Assert-Result ($feed.Status -eq 200 -and $feed.Body.data.results.Count -eq 1 -and
        $feed.Body.data.results[0].ticker -eq $scenario.Ticker) "Feed isolado de $($scenario.Name), HTTP $($feed.Status)"
    $summary = Invoke-TestApi "$NoticiasUrl/api/noticias/resumo-diario" $tokens.access_token POST
    Assert-Result ($summary.Status -eq 200 -and $summary.Body.usuarioId) "Identidade reconhecida no microsserviço, HTTP $($summary.Status)"
    $refreshed = Invoke-RestMethod "$oidc/token" -Method POST -ContentType $formType -Body @{
        grant_type = 'refresh_token'; client_id = 'investwallet-web'; refresh_token = $tokens.refresh_token
    }
    $renewed = Invoke-TestApi "$api/carteira/noticias" $refreshed.access_token
    Assert-Result ($renewed.Status -eq 200 -and $renewed.Body.data.results[0].ticker -eq $scenario.Ticker) "Refresh preserva a carteira de $($scenario.Name)"
}

$idToken = Invoke-TestApi "$api/usuarios/me" $tokens.id_token
Assert-Result ($idToken.Status -eq 401) "ID token recusado como credencial, HTTP $($idToken.Status)"
$missing = Invoke-TestApi "$NoticiasUrl/api/noticias"
Assert-Result ($missing.Status -eq 401) "Microsserviço exige token, HTTP $($missing.Status)"
$legacy = Invoke-TestApi "$api/auth/login" $tokens.access_token POST @{ email = $account.Email; senha = $account.Password }
Assert-Result ($legacy.Status -eq 403) "Login legado desativado, HTTP $($legacy.Status)"

$unlinked = New-TestIdentity 'Vinculo' 'ana@investwallet.com'
$unlinkedTokens = Get-TestTokens $unlinked
$conflict = Invoke-TestApi "$api/usuarios/me" $unlinkedTokens.access_token
Assert-Result ($conflict.Status -eq 401) "E-mail coincidente exige vínculo explícito, HTTP $($conflict.Status)"

$handler = [Net.Http.HttpClientHandler]::new()
$handler.AllowAutoRedirect = $false
$client = [Net.Http.HttpClient]::new($handler)
try {
    $redirect = [Uri]::EscapeDataString("$FrontendUrl/login")
    $hint = [Uri]::EscapeDataString($refreshed.id_token)
    $logout = $client.GetAsync("$oidc/logout?client_id=investwallet-web&id_token_hint=$hint&post_logout_redirect_uri=$redirect").GetAwaiter().GetResult()
    Assert-Result ([int]$logout.StatusCode -eq 302 -and $logout.Headers.Location.AbsoluteUri -eq "$FrontendUrl/login") 'Logout OIDC retorna à aplicação'
    $null = Invoke-RestMethod "$oidc/token" -Method POST -ContentType $formType -SkipHttpErrorCheck -StatusCodeVariable refreshStatus -Body @{
        grant_type = 'refresh_token'; client_id = 'investwallet-web'; refresh_token = $refreshed.refresh_token
    }
    Assert-Result ($refreshStatus -eq 400) 'Refresh token da sessão encerrada foi recusado'
} finally {
    $client.Dispose()
}

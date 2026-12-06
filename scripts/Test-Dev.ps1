# Local backend smoke test. Reads a genuinely generated captcha from local Redis;
# it neither injects captcha values nor disables validation.
. (Join-Path $PSScriptRoot 'DevEnvironment.ps1')
Initialize-DevEnvironment
$baseUrl = 'http://127.0.0.1:8085'
$checks = [System.Collections.Generic.List[string]]::new()

function Invoke-LocalApi([string] $Path, $Body, [string] $Token, [switch] $Form) {
    $parameters = @{
        Uri = "$baseUrl$Path"
        Method = 'Post'
        TimeoutSec = 30
        SkipHttpErrorCheck = $true
        Headers = @{}
    }
    if ($Token) { $parameters.Headers.token = $Token }
    if ($Form) {
        $parameters.ContentType = 'application/x-www-form-urlencoded'
        $parameters.Body = $Body
    } else {
        $parameters.ContentType = 'application/json'
        $parameters.Body = if ($null -eq $Body) { '{}' } else { $Body | ConvertTo-Json -Depth 8 -Compress }
    }
    $response = Invoke-WebRequest @parameters
    return [pscustomobject]@{Status = [int]$response.StatusCode; Json = ($response.Content | ConvertFrom-Json)}
}

function Assert-Check([bool] $Condition, [string] $Name) {
    if (-not $Condition) { throw "Smoke check failed: $Name. Inspect local server logs; response payloads are not printed." }
    $checks.Add($Name)
    Write-Host "PASS $Name"
}

function New-LocalCaptcha {
    $response = Invoke-LocalApi '/sys/login/captchaImage'
    Assert-Check ($response.Status -eq 200 -and $response.Json.code -eq '200' -and
        $response.Json.data.img.Length -gt 100) 'captcha image generated'
    $uuid = $response.Json.data.uuid
    $rawCode = & docker compose -f $script:ComposeFile exec -T redis sh -c `
        'REDISCLI_AUTH="$REDIS_PASSWORD" redis-cli --raw GET "$1"' sh "captcha_codes:$uuid"
    if ($LASTEXITCODE -ne 0 -or -not $rawCode) { throw 'Cannot read the generated captcha from local Redis.' }
    return @{Uuid = $uuid; Code = ($rawCode | ConvertFrom-Json)}
}

$token = $null
$customerId = $null
try {
    foreach ($origin in @('http://127.0.0.1:3000', 'http://localhost:3000')) {
        $preflight = Invoke-WebRequest -Uri "$baseUrl/erp/customer/page" -Method Options `
            -SkipHttpErrorCheck -Headers @{
                Origin = $origin
                'Access-Control-Request-Method' = 'POST'
                'Access-Control-Request-Headers' = 'content-type,token'
            }
        Assert-Check ($preflight.StatusCode -eq 200 -and
            "$($preflight.Headers['Access-Control-Allow-Origin'])" -eq $origin) "local CORS preflight allowed: $origin"
    }
    $untrustedOrigin = Invoke-WebRequest -Uri "$baseUrl/sys/login/captchaImage" -Method Post `
        -SkipHttpErrorCheck -Headers @{Origin = 'https://untrusted.invalid'} `
        -ContentType 'application/json' -Body '{}'
    Assert-Check ($untrustedOrigin.StatusCode -eq 403) 'untrusted CORS origin denied'

    $anonymous = Invoke-LocalApi '/erp/customer/page'
    Assert-Check ($anonymous.Status -eq 401) 'anonymous customer access denied'
    $invalid = Invoke-LocalApi '/sys/login/getInfo' $null 'invalid-local-test-token'
    Assert-Check ($invalid.Status -eq 401) 'invalid token denied'

    $captcha = New-LocalCaptcha
    $loginBody = @{
        userName = $script:DevCredentials.AdminUser
        passWord = $script:DevCredentials.AdminPassword
        code = 'incorrect-local-test-code'
        uuid = $captcha.Uuid
    }
    $wrong = Invoke-LocalApi '/sys/login/login' $loginBody
    Assert-Check ($wrong.Json.code -ne '200') 'wrong captcha rejected'
    $loginBody.code = $captcha.Code
    $replay = Invoke-LocalApi '/sys/login/login' $loginBody
    Assert-Check ($replay.Json.code -ne '200') 'used captcha cannot be replayed'

    $captcha = New-LocalCaptcha
    $loginBody.code = $captcha.Code
    $loginBody.uuid = $captcha.Uuid
    $login = Invoke-LocalApi '/sys/login/login' $loginBody
    Assert-Check ($login.Status -eq 200 -and $login.Json.code -eq '200' -and
        -not [string]::IsNullOrWhiteSpace($login.Json.data.key)) 'real database login'
    $token = $login.Json.data.key
    $info = Invoke-LocalApi '/sys/login/getInfo' $null $token
    Assert-Check ($info.Json.code -eq '200' -and $info.Json.data.user.userId -eq 1 -and
        -not $info.Json.data.user.password -and -not $info.Json.data.user.salt) 'current user without password or salt'
    $menus = Invoke-LocalApi '/sys/login/getRouters' $null $token
    Assert-Check ($menus.Json.code -eq '200' -and @($menus.Json.data).Count -gt 0) 'database menu tree'

    $code = 'QA-' + [Guid]::NewGuid().ToString('N')
    $customer = @{customerCode = $code; customerName = 'Local smoke customer'; customerType = '2'; status = 1}
    $add = Invoke-LocalApi '/erp/customer/add' $customer $token
    Assert-Check ($add.Json.code -eq '200' -and $add.Json.data -eq 1) 'customer inserted'
    $page = Invoke-LocalApi '/erp/customer/page' @{current = 1; size = 10; customerCode = $code} $token -Form
    Assert-Check ($page.Json.code -eq '200' -and $page.Json.data.total -eq 1) 'customer filtered page'
    $customerId = $page.Json.data.records[0].customerId
    $detail = Invoke-LocalApi "/erp/customer/info/$customerId" $null $token
    Assert-Check ($detail.Json.code -eq '200' -and $detail.Json.data.customerCode -eq $code) 'customer detail'
    $update = Invoke-LocalApi '/erp/customer/update' @{
        customerId = $customerId; customerName = 'Updated smoke customer'
    } $token
    $stored = Invoke-DevSql "SELECT customer_name FROM erp_customer WHERE customer_id = $customerId;"
    Assert-Check ($update.Json.code -eq '200' -and "$stored".Trim() -eq 'Updated smoke customer') 'customer update persisted in MySQL'
    $status = Invoke-LocalApi '/erp/customer/changeStatus' @{customerId = $customerId; status = 0} $token
    $detail = Invoke-LocalApi "/erp/customer/info/$customerId" $null $token
    Assert-Check ($status.Json.code -eq '200' -and $detail.Json.data.status -eq 0) 'customer status persisted'
    $remove = Invoke-LocalApi "/erp/customer/remove/$customerId" $null $token
    $remaining = Invoke-DevSql "SELECT COUNT(*) FROM erp_customer WHERE customer_id = $customerId;"
    Assert-Check ($remove.Json.code -eq '200' -and $remove.Json.data -eq 1 -and "$remaining".Trim() -eq '0') 'customer deleted from MySQL'
    $customerId = $null

    $logout = Invoke-LocalApi '/sys/login/logout' $null $token
    Assert-Check ($logout.Json.code -eq '200') 'logout'
    $afterLogout = Invoke-LocalApi '/sys/login/getInfo' $null $token
    Assert-Check ($afterLogout.Status -eq 401) 'logged-out token denied'
    $token = $null

    $report = @{VerifiedAt = (Get-Date).ToString('o'); Checks = $checks; CaptchaMethod = 'Read generated local Redis value'}
    [System.IO.File]::WriteAllText((Join-Path $script:LocalDirectory 'dev-smoke-result.json'),
        ($report | ConvertTo-Json -Depth 5), [System.Text.UTF8Encoding]::new($false))
} finally {
    if ($customerId -and $token) {
        Invoke-LocalApi "/erp/customer/remove/$customerId" $null $token | Out-Null
    }
    if ($token) { Invoke-LocalApi '/sys/login/logout' $null $token | Out-Null }
}

$script:Checks = [Collections.Generic.List[string]]::new()
function Assert-Check([bool]$Condition,[string]$Name) {
    if (!$Condition) { throw "Check failed: $Name" }
    $script:Checks.Add($Name)
    Write-Host "PASS $Name"
}
function Invoke-Api([string]$Path, [string]$Method='POST', [string]$Token, $Body, [switch]$Form) {
    $opts = @{Uri="$script:ApiBaseURL$Path";Method=$Method;TimeoutSec=30;SkipHttpErrorCheck=$true;Headers=@{}}
    if ($Token) { $opts.Headers.token=$Token }
    if ($Method -eq 'GET' -or $Form) {
        if ($Body) { $opts.Body = $Body }
        if ($Form) { $opts.ContentType='application/x-www-form-urlencoded' }
    } else {
        $opts.ContentType='application/json;charset=UTF-8'
        if ($null -ne $Body) { $opts.Body=ConvertTo-Json -InputObject $Body -Compress -Depth 20 }
    }
    if ($Path -match '/generate|/deploy') { $opts.TimeoutSec=120 }
    $http = Invoke-WebRequest @opts
    try { $json = $http.Content | ConvertFrom-Json -Depth 64 -ErrorAction Stop } catch { $json = $null }
    if (!$json) { $json = [pscustomobject]@{code=[int]$http.StatusCode} }
    $json | Add-Member NoteProperty HttpStatus ([int]$http.StatusCode) -Force
    return $json
}
function Get-AcceptanceToken([string]$UserName='admin',[string]$Password=$script:DevCredentials.AdminPassword,[int]$SessionSeconds=0) {
    $code = (Invoke-Api -Path /sys/login/captchaImage -Body @{}).data
    if (!$code.uuid) { throw 'Captcha unavailable' }
    $value = docker compose -f $script:ComposeFile exec -T redis sh -c 'REDISCLI_AUTH="$REDIS_PASSWORD" redis-cli --raw GET "$1"' sh "captcha_codes:$($code.uuid)"
    if (!$value) { throw 'No captcha response from local Redis' }
    $body = @{userName=$UserName;passWord=$Password;uuid=$code.uuid;code=[string]($value|ConvertFrom-Json)}
    if ($SessionSeconds -gt 0) { $body.sessionSeconds = $SessionSeconds }
    $login = Invoke-Api -Path /sys/login/login -Body $body
    if (!$login.data.key) { throw "Login failed for $UserName (HTTP $($login.HttpStatus), code $($login.code))" }
    return $login.data.key
}
function Get-MallIdentity([ValidateSet('A','B')]$Buyer) {
    $mobile = if ($Buyer -eq 'A') {'15500000001'} else {'15500000002'}
    $uuid = (Invoke-Api -Path /mall/login/sendSms -Body @{mobile=$mobile}).data.uuid
    if (!$uuid) { throw 'Local mall SMS delivery failed' }
    $inbox = docker compose -f $script:ComposeFile exec -T redis sh -c 'REDISCLI_AUTH="$REDIS_PASSWORD" redis-cli --raw GET "$1"' sh "acceptance:mall:sms:$uuid"
    $id,$code = $inbox -split ':'
    $login = Invoke-Api -Path /mall/login/loginMobile -Body @{mobile=$mobile;uuid=$uuid;code=$code}
    Assert-Check ($login.data.token -and $login.data.userId -eq $id) "Mall login $Buyer with local delivery"
    return $login.data
}

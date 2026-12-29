function Invoke-SmokeChecks {
    function Invoke-LocalApi([string]$Path, $Body, [string]$Token, [switch]$Form) {
        Invoke-Api -Path $Path -Body $Body -Token $Token -Form:$Form
    }
    function New-LocalCaptcha {
        $response = Invoke-LocalApi '/sys/login/captchaImage'
        Assert-Check ($response.HttpStatus -eq 200 -and $response.code -eq '200' -and
            $response.data.img.Length -gt 100) 'captcha image generated'
        $uuid = $response.data.uuid
        $rawCode = & docker compose -f $script:ComposeFile exec -T redis sh -c `
            'REDISCLI_AUTH="$REDIS_PASSWORD" redis-cli --raw GET "$1"' sh "captcha_codes:$uuid"
        if ($LASTEXITCODE -ne 0 -or -not $rawCode) { throw 'Cannot read the generated captcha from local Redis.' }
        return @{Uuid = $uuid; Code = ($rawCode | ConvertFrom-Json)}
    }

    $token = $null
    $customerId = $null
    try {
        foreach ($origin in @($script:UIBaseURL, "http://localhost:$($script:PortMap.ui)")) {
            $preflight = Invoke-WebRequest -Uri "$env:ADMIN_BASE_URL/erp/customer/page" -Method Options `
                -SkipHttpErrorCheck -Headers @{
                    Origin = $origin
                    'Access-Control-Request-Method' = 'POST'
                    'Access-Control-Request-Headers' = 'content-type,token'
                }
            Assert-Check ($preflight.StatusCode -eq 200 -and
                "$($preflight.Headers['Access-Control-Allow-Origin'])" -eq $origin) "local CORS preflight allowed: $origin"
        }
        $untrustedOrigin = Invoke-WebRequest -Uri "$env:ADMIN_BASE_URL/sys/login/captchaImage" -Method Post `
            -SkipHttpErrorCheck -Headers @{Origin = 'https://untrusted.invalid'} `
            -ContentType 'application/json' -Body '{}'
        Assert-Check ($untrustedOrigin.StatusCode -eq 403) 'untrusted CORS origin denied'

        $anonymous = Invoke-LocalApi '/erp/customer/page'
        Assert-Check ($anonymous.HttpStatus -eq 401) 'anonymous customer access denied'
        $invalid = Invoke-LocalApi '/sys/login/getInfo' $null 'invalid-local-test-token'
        Assert-Check ($invalid.HttpStatus -eq 401) 'invalid token denied'

        $captcha = New-LocalCaptcha
        $loginBody = @{
            userName = $script:DevCredentials.AdminUser
            passWord = $script:DevCredentials.AdminPassword
            code = 'incorrect-local-test-code'
            uuid = $captcha.Uuid
        }
        $wrong = Invoke-LocalApi '/sys/login/login' $loginBody
        Assert-Check ($wrong.code -ne '200') 'wrong captcha rejected'
        $loginBody.code = $captcha.Code
        $replay = Invoke-LocalApi '/sys/login/login' $loginBody
        Assert-Check ($replay.code -ne '200') 'used captcha cannot be replayed'

        $captcha = New-LocalCaptcha
        $loginBody.code = $captcha.Code
        $loginBody.uuid = $captcha.Uuid
        $login = Invoke-LocalApi '/sys/login/login' $loginBody
        Assert-Check ($login.HttpStatus -eq 200 -and $login.code -eq '200' -and
            -not [string]::IsNullOrWhiteSpace($login.data.key)) 'real database login'
        $token = $login.data.key
        $info = Invoke-LocalApi '/sys/login/getInfo' $null $token
        Assert-Check ($info.code -eq '200' -and $info.data.user.userId -eq 1 -and
            -not $info.data.user.password -and -not $info.data.user.salt) 'current user without password or salt'
        $menus = Invoke-LocalApi '/sys/login/getRouters' $null $token
        Assert-Check ($menus.code -eq '200' -and @($menus.data).Count -gt 0) 'database menu tree'

        $code = 'QA-' + [Guid]::NewGuid().ToString('N')
        $customer = @{customerCode = $code; customerName = 'Local smoke customer'; customerType = '2'; status = 1}
        $add = Invoke-LocalApi '/erp/customer/add' $customer $token
        Assert-Check ($add.code -eq '200' -and $add.data -eq 1) 'customer inserted'
        $page = Invoke-LocalApi '/erp/customer/page' @{current = 1; size = 10; customerCode = $code} $token -Form
        Assert-Check ($page.code -eq '200' -and $page.data.total -eq 1) 'customer filtered page'
        $customerId = $page.data.records[0].customerId
        $detail = Invoke-LocalApi "/erp/customer/info/$customerId" $null $token
        Assert-Check ($detail.code -eq '200' -and $detail.data.customerCode -eq $code) 'customer detail'
        $update = Invoke-LocalApi '/erp/customer/update' @{
            customerId = $customerId; customerName = 'Updated smoke customer'
        } $token
        $stored = Invoke-DevSql "SELECT customer_name FROM erp_customer WHERE customer_id = $customerId;"
        Assert-Check ($update.code -eq '200' -and "$stored".Trim() -eq 'Updated smoke customer') 'customer update persisted in MySQL'
        $status = Invoke-LocalApi '/erp/customer/changeStatus' @{customerId = $customerId; status = 0} $token
        $detail = Invoke-LocalApi "/erp/customer/info/$customerId" $null $token
        Assert-Check ($status.code -eq '200' -and $detail.data.status -eq 0) 'customer status persisted'
        $remove = Invoke-LocalApi "/erp/customer/remove/$customerId" $null $token
        $remaining = Invoke-DevSql "SELECT COUNT(*) FROM erp_customer WHERE customer_id = $customerId;"
        Assert-Check ($remove.code -eq '200' -and $remove.data -eq 1 -and "$remaining".Trim() -eq '0') 'customer deleted from MySQL'
        $customerId = $null

        $logout = Invoke-LocalApi '/sys/login/logout' $null $token
        Assert-Check ($logout.code -eq '200') 'logout'
        $afterLogout = Invoke-LocalApi '/sys/login/getInfo' $null $token
        Assert-Check ($afterLogout.HttpStatus -eq 401) 'logged-out token denied'
        $token = $null

    } finally {
        if ($customerId -and $token) {
            Invoke-LocalApi "/erp/customer/remove/$customerId" $null $token | Out-Null
        }
        if ($token) { Invoke-LocalApi '/sys/login/logout' $null $token | Out-Null }
    }
}

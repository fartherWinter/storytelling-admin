function Invoke-AuthenticationChecks($Token) {
    function Post-System($Path, $Body, $Session = $Token, [switch]$Form) {
        Invoke-Api -Path "/system/$Path" -Body $Body -Token $Session -Form:$Form
    }
    $account = 'test' + [guid]::NewGuid().ToString('N').Substring(0,12)
    $secret = [guid]::NewGuid().ToString('N')
    $roleId = $userId = $null
    $operator = Get-AcceptanceToken operator $script:DevCredentials.OperatorPassword
    $info = (Invoke-Api -Path '/sys/login/getInfo' -Token $operator).data
    Assert-Check ($info.roles -contains 'operator' -and $info.permission -contains 'erp:customer:list' -and $info.permission -notcontains '*:*:*') 'Operator has specific grants'
    $tree = (Invoke-Api -Path '/sys/login/getRouters' -Token $operator).data
    Assert-Check ($tree.Count -gt 0 -and $tree.path -notcontains '/system') 'Operator menu excludes system management'
    Assert-Check ((Invoke-Api -Path '/system/user/page').HttpStatus -eq 401) 'Anonymous request rejected by System'
    foreach ($path in '/system/user/page','/sys/sysUser/page','/system/role/page','/sys/role/page') {
        Assert-Check ((Invoke-Api -Path $path -Token $operator).HttpStatus -eq 403) "Operator denied $path"
    }
    $deptId = (Post-System 'user/deptTree').data[0].id
    $postId = (Post-System 'user/postTree').data[0].postId
    Assert-Check ($deptId -and $postId) 'Department and post selectors'
    try {
        $role = @{roleName=$account;roleKey=$account;roleSort=50;status='0';menuIds=@(200,201,2011);dataScope='2';deptIds=@($deptId)}
        $created = Post-System 'role/add' $role
        Assert-Check ($created.code -eq '200') 'Add role with menu and department grants'
        $roleId = (Post-System "role/page?roleKey=$account").data.records[0].roleId
        Assert-Check ($roleId -gt 1) 'Filter new role by key'
        $menus = (Post-System "menu/roleMenuTreeselect/$roleId").data
        $depts = (Post-System "dept/roleDeptTreeselect/$roleId").data
        Assert-Check ($menus.checkedKeys -contains 2011 -and $depts.checkedKeys -contains $deptId) 'Role grants read back from both trees'
        $role.roleId = $roleId
        $role.dataScope = '5'
        $role.deptIds = @()
        $saved = Post-System 'role/update' $role
        $updated = (Invoke-Api -Path "/sys/role/getInfo/$roleId" -Token $Token).data
        Assert-Check ($saved.code -eq '200' -and $updated.dataScope -eq '5' -and !(Post-System "dept/roleDeptTreeselect/$roleId").data.checkedKeys) 'Admin reads role updated by System; department grants cleared'
        $user = @{userName=$account;nickName='Temporary';password=$secret;status=0;deptId=$deptId;roleIds=@($roleId);postIds=@($postId)}
        $created = Post-System 'user/add' $user
        Assert-Check ($created.code -eq '200' -and $created.data -eq 1) 'Add user and assignments'
        $userId = (Post-System "user/page?userName=$account&status=0").data.records[0].userId
        Assert-Check ($userId -gt 1) 'Filter new user by name and status'
        $detail = (Invoke-Api -Path "/sys/sysUser/getInfo/$userId" -Token $Token).data
        Assert-Check ($detail.roleIds -contains $roleId -and $detail.postIds -contains $postId -and !$detail.password -and !$detail.salt) 'Admin reads assignments without password fields'
        $changed = Post-System 'user/update' @{userId=$userId;nickName='Updated';postIds=@()}
        $detail = (Post-System "user/info/$userId").data
        Assert-Check ($changed.code -eq '200' -and $detail.nickName -eq 'Updated' -and !$detail.postIds -and $detail.roleIds -contains $roleId) 'Update user and clear posts without losing roles'
        # Issue a real short-lived token to a new principal. No Redis key or TTL is modified here.
        $temporary = Get-AcceptanceToken $account $secret -SessionSeconds 4
        Assert-Check ((Post-System 'user/page' $null $temporary).code -eq '200') 'Short-lived session accepted before expiry'
        Start-Sleep -Seconds 5
        Assert-Check ((Post-System 'user/page' $null $temporary).HttpStatus -eq 401 -and
            (Invoke-Api -Path '/sys/login/getInfo' -Token $temporary).HttpStatus -eq 401) 'Naturally expired session rejected by Admin and System'
        $session = Get-AcceptanceToken $account $secret
        $list = (Post-System 'user/page' $null $session).data
        Assert-Check ($list.total -eq 1 -and $list.records[0].userId -eq $userId) 'Self scope limits user list'
        Assert-Check ((Post-System 'user/info/1' $null $session).HttpStatus -eq 403 -and (Post-System "user/info/$userId" $null $session).code -eq '200') 'Self scope enforced on detail'
        $disabled = Post-System 'role/changeStatus' @{roleId=$roleId;status='1'}
        Assert-Check ($disabled.code -eq '200' -and (Post-System 'user/page' $null $session).HttpStatus -eq 403) 'Disabled role takes effect on existing session'
        $enabled = Post-System 'role/changeStatus' @{roleId=$roleId;status='0'}
        Assert-Check ($enabled.code -eq '200' -and (Post-System 'user/page' $null $session).code -eq '200') 'Re-enabled role restores access'
        $secret = [guid]::NewGuid().ToString('N')
        $reset = Post-System 'user/resetPwd' @{userName=$account;password=$secret} -Form
        $encoded = Invoke-DevSql "SELECT COUNT(*) FROM sys_user WHERE user_id=$userId AND LEFT(password,2)='`$2' AND LENGTH(password)=60;"
        Assert-Check ($reset.code -eq '200' -and [int]$encoded -eq 1 -and (Post-System 'user/page' $null $session).HttpStatus -eq 401) 'Password reset uses BCrypt and invalidates session'
        $session = Get-AcceptanceToken $account $secret
        $disabled = Post-System 'user/changeStatus' @{userId=$userId;status=1}
        Assert-Check ($disabled.code -eq '200' -and (Invoke-Api -Path '/sys/login/getInfo' -Token $session).HttpStatus -eq 401) 'Account disabled by System loses Admin session'
        $deleted = Post-System "user/remove/$userId"
        Assert-Check ($deleted.data -eq 1 -and (Post-System "user/page?userName=$account").data.total -eq 0) 'Remove user and assignments'
        $deleted = Post-System "role/remove/$roleId"
        Assert-Check ($deleted.data -eq 1 -and (Post-System "role/page?roleKey=$account").data.total -eq 0) 'Remove role and grants'
    } finally {
        # Purge only this run's temporary fixtures, including any soft-deleted rows.
        Invoke-DevSql "DELETE up FROM sys_user_post up JOIN sys_user u ON u.user_id=up.user_id WHERE u.user_name='$account';
            DELETE ur FROM sys_user_role ur JOIN sys_user u ON u.user_id=ur.user_id WHERE u.user_name='$account';
            DELETE rm FROM sys_role_menu rm JOIN sys_role r ON r.role_id=rm.role_id WHERE r.role_key='$account';
            DELETE rd FROM sys_role_dept rd JOIN sys_role r ON r.role_id=rd.role_id WHERE r.role_key='$account';
            DELETE FROM sys_user WHERE user_name='$account'; DELETE FROM sys_role WHERE role_key='$account';" | Out-Null
    }
}

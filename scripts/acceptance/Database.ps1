function Initialize-AcceptanceDatabase {
    Update-DevDatabase -Acceptance
    if (!$script:Business) {
    $seed = @()
    foreach ($user in 'operator','keeper','approver','reader','finance','manager','mallops') {
        $password = $script:DevCredentials."${user}Password"
        $salt = New-LocalSecret
        $hash = [Convert]::ToHexString([Security.Cryptography.MD5]::HashData([Text.Encoding]::UTF8.GetBytes($password+$salt))).ToLowerInvariant()
        $seed += @"
INSERT INTO sys_user(dept_id,user_name,nick_name,password,salt,create_by)
SELECT 100,'$user','$user','$hash','$salt','acceptance' WHERE NOT EXISTS (SELECT 1 FROM sys_user WHERE user_name='$user');
INSERT IGNORE INTO sys_user_role(user_id,role_id)
SELECT u.user_id,r.role_id FROM sys_user u JOIN sys_role r ON r.role_key=u.user_name WHERE u.user_name='$user' AND u.create_by='acceptance';
"@
    }
    $seed += @"
INSERT INTO mall_user(username,password,nickname,mobile,source) VALUES
('buyerA','!','Buyer A','15500000001','acceptance'), ('buyerB','!','Buyer B','15500000002','acceptance')
ON DUPLICATE KEY UPDATE id=id;
"@
    Invoke-DevSql ($seed -join "`n") | Out-Null
    }
    $migrations = foreach ($db in 'storytelling','storytelling_workflow') {
        foreach ($line in (Invoke-DevSql 'SELECT version,checksum,applied_at FROM dev_schema_version ORDER BY version' $db)) {
            $v,$hash,$time = $line -split "`t"
            [ordered]@{database=$db;version=$v;checksum=$hash;applied=$time}
        }
    }
    $migrations | ConvertTo-Json -AsArray | Set-Content -Path "$script:ReportDir/migration-status.json" -Encoding UTF8
}

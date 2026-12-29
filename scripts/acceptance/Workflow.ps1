function Assert-WorkflowDiagram($Token, $Instance, $Stage) {
    $image = Invoke-WebRequest -Uri "$script:ApiBaseURL/workflow/approval/$Instance/diagram" `
        -Headers @{token=$Token} -TimeoutSec 30 -SkipHttpErrorCheck
    Assert-Check ($image.StatusCode -eq 200 -and $image.Headers.'Content-Type' -match 'image/png' `
        -and $image.Content.Length -gt 100 -and [Convert]::ToHexString($image.Content, 0, 8) -eq '89504E470D0A1A0A') "Workflow PNG diagram ($Stage)"
}

function Invoke-WorkflowChecks($Token) {
    $api = '/workflow/approval'
    $deploy = Invoke-Api -Path "$api/deploy" -Method POST -Token $Token -Body @{}
    Assert-Check ($deploy.code -eq '200' -and $deploy.data.deploymentId) 'Workflow deployment'
    $submission = @{ title = "Approval $([guid]::NewGuid())"; reason = 'Initial request' }
    $started = Invoke-Api -Path "$api/start" -Method POST -Token $Token -Body $submission
    Assert-Check ($started.code -eq '200' -and $started.data.status -eq 'REVIEW') 'Workflow started with form'
    $id = $started.data.instanceId
    $task = $started.data.taskId
    $decision = @{approved=$true; comment='Approved'}
    $applicant = $started.data.applicantId
    $approverToken = Get-AcceptanceToken 'approver' $script:DevCredentials.ApproverPassword
    $other = Invoke-Api -Path "$api/list" -Method GET -Token $approverToken
    $approver = $other.data.userId
    Assert-Check ($other.code -eq '200' -and $approver -and $approver -ne $applicant -and !$other.data.admin `
        -and $id -notin $other.data.items.instanceId) 'Workflow list excludes unrelated applications'
    foreach ($path in "$api/$id","$api/$id/diagram","/workflow/instance/$id/history") {
        $denied = Invoke-Api -Path $path -Method GET -Token $approverToken
        Assert-Check ($denied.HttpStatus -eq 403) "Unrelated approver denied GET $path"
    }
    $denied = Invoke-Api -Path "$api/task/$task" -Token $approverToken -Body $decision
    Assert-Check ($denied.HttpStatus -eq 403) 'Unrelated approver cannot decide the task'
    $denied = Invoke-Api -Path "$api/$id/suspend" -Token $approverToken -Body @{}
    Assert-Check ($denied.HttpStatus -eq 403) 'Non-admin approver cannot suspend a process'
    $denied = Invoke-Api -Path "/workflow/task/approve?taskId=$task&userId=$approver" -Token $approverToken -Body @{}
    Assert-Check ($denied.HttpStatus -eq 403) 'Non-admin approver cannot use engine management'
    $denied = Invoke-Api -Path "/workflow/task/approve?taskId=$task&userId=$applicant" -Token $Token -Body @{}
    Assert-Check ($denied.HttpStatus -eq 403) 'Managed approvals require the audited approval endpoint'
    Assert-WorkflowDiagram $Token $id 'in progress'
    $paused = Invoke-Api -Path "$api/$id/suspend" -Method POST -Token $Token -Body @{}
    Assert-Check ($paused.data.suspended -eq $true) 'Workflow suspended'
    $resumed = Invoke-Api -Path "$api/$id/resume" -Method POST -Token $Token -Body @{}
    Assert-Check ($resumed.data.suspended -eq $false) 'Workflow resumed'
    $returned = Invoke-Api -Path "$api/task/$task" -Method POST -Token $Token -Body @{approved=$false; comment='More detail needed'}
    Assert-Check ($returned.data.status -eq 'REJECTED' -and $returned.data.assignee -eq $started.data.applicantId) 'Workflow returned to applicant'
    $submission.reason = 'Revised request'
    $revised = Invoke-Api -Path "$api/task/$($returned.data.taskId)/resubmit" -Method POST -Token $Token -Body $submission
    Assert-Check ($revised.data.status -eq 'REVIEW' -and $revised.data.revisions.Count -eq 2) 'Workflow revised and resubmitted'
    $reviewed = Invoke-Api -Path "$api/task/$($revised.data.taskId)" -Method POST -Token $Token -Body $decision
    Assert-Check ($reviewed.data.status -eq 'CONFIRM') 'Workflow first approval'
    Restart-AcceptanceApp 'workflow'
    $continued = Invoke-Api -Path "$api/$id" -Method GET -Token $Token
    Assert-Check ($continued.data.taskId -eq $reviewed.data.taskId -and $continued.data.formId -eq $started.data.formId `
        -and $continued.data.revisions[0].reason -eq 'Initial request' -and $continued.data.form.reason -eq 'Revised request') 'Workflow restart retained task, form and revisions'
    $done = Invoke-Api -Path "$api/task/$($continued.data.taskId)" -Method POST -Token $Token -Body $decision
    Assert-Check ($done.data.status -eq 'APPROVED' -and !$done.data.taskId -and $done.data.history.Count -eq 7) 'Workflow final approval and audit history'
    $historic = Invoke-Api -Path "/workflow/instance/$id/history" -Method GET -Token $Token
    Assert-Check ($historic.code -eq '200' -and $historic.data.Count -eq 4) 'Flowable completed task history'
    Assert-WorkflowDiagram $Token $id 'completed'

    $started = Invoke-Api -Path "$api/start" -Token $Token -Body @{ title = "Assignment $([guid]::NewGuid())"; reason = 'Review by two users' }
    $task = $started.data.taskId
    $target = @{targetId=$approver; comment='Request review'}
    $assigned = Invoke-Api -Path "$api/task/$task/delegate" -Token $Token -Body $target
    Assert-Check ($assigned.data.delegated -and $assigned.data.assignee -eq $approver) 'Workflow delegated to another approver'
    $returned = Invoke-Api -Path "$api/task/$task" -Token $approverToken -Body $decision
    Assert-Check ($returned.data.assignee -eq $applicant -and !$returned.data.delegated -and $returned.data.status -eq 'REVIEW') 'Delegated recommendation returned to original approver'
    $assigned = Invoke-Api -Path "$api/task/$task/transfer" -Token $Token -Body $target
    Assert-Check (!$assigned.data.delegated -and $assigned.data.assignee -eq $approver) 'Workflow transferred to another approver'
    $denied = Invoke-Api -Path "$api/task/$task" -Token $Token -Body $decision
    Assert-Check ($denied.HttpStatus -eq 403) 'Administrator cannot decide a transferred task'
    $reviewed = Invoke-Api -Path "$api/task/$task" -Token $approverToken -Body $decision
    Assert-Check ($reviewed.data.status -eq 'CONFIRM' -and $reviewed.data.assignee -eq $applicant) 'New approver completed first review'
    $denied = Invoke-Api -Path "$api/task/$($reviewed.data.taskId)" -Token $approverToken -Body $decision
    Assert-Check ($denied.HttpStatus -eq 403) 'Previous approver cannot decide the next review'
    $done = Invoke-Api -Path "$api/task/$($reviewed.data.taskId)" -Token $Token -Body $decision
    $visible = Invoke-Api -Path "$api/$($started.data.instanceId)" -Method GET -Token $approverToken
    Assert-Check ($done.data.status -eq 'APPROVED' -and $visible.data.status -eq 'APPROVED' `
        -and ($visible.data.history.action -join ',') -eq 'START,DELEGATE,RECOMMEND_APPROVE,TRANSFER,APPROVE,APPROVE') 'Both participants can see the complete approval history'
}

<#{
Current-user Task Scheduler lifecycle for the isolated synthetic demo only.
No account password, key, elevation, Docker startup or unrelated task operation.
}#>
[CmdletBinding()]
param(
    [ValidateSet('Plan','Install','Inspect','Disable','Uninstall')][string]$Mode = 'Plan',
    [string]$Config,
    [string]$Verification,
    [string]$Python = (Get-Command python -ErrorAction Stop).Source
)
$ErrorActionPreference = 'Stop'
$taskPath = '\StockFlowTask13\'
$names = @('Demo Backup','Demo Monitor','Demo Watchdog')
$operator = (& whoami).Trim()
$operatorSid = [System.Security.Principal.WindowsIdentity]::GetCurrent().User.Value
$root = Split-Path -Parent $PSScriptRoot
$scriptPath = Join-Path $PSScriptRoot 'operations_jobs.py'

function Assert-OwnedTask($Task) {
    $principalSid = ([System.Security.Principal.NTAccount]::new($Task.Principal.UserId)).Translate([System.Security.Principal.SecurityIdentifier]).Value
    if ($Task.TaskPath -ne $taskPath -or $names -notcontains $Task.TaskName -or
        $Task.Description -ne 'StockFlow Task13 synthetic demo operations v1' -or
        $Task.Actions.Count -ne 1 -or $Task.Actions[0].WorkingDirectory -ne $root -or
        $principalSid -ne $operatorSid -or $Task.Actions[0].Execute -ne $Python -or
        $Task.Actions[0].Arguments -notlike ('*' + $scriptPath + '*')) {
        throw 'Task identity mismatch; no change made'
    }
}

if ($Mode -in @('Inspect','Disable','Uninstall')) {
    foreach ($name in $names) {
        $task = Get-ScheduledTask -TaskPath $taskPath -TaskName $name -ErrorAction SilentlyContinue
        if ($null -eq $task) { continue }
        Assert-OwnedTask $task
        if ($Mode -eq 'Inspect') {
            $info = $task | Get-ScheduledTaskInfo
            [pscustomobject]@{Name=$name;State=$task.State;LastRun=$info.LastRunTime;Result=$info.LastTaskResult;NextRun=$info.NextRunTime}
        } elseif ($Mode -eq 'Disable') {
            $task | Disable-ScheduledTask | Out-Null
        } else {
            $task | Unregister-ScheduledTask -Confirm:$false
        }
    }
    return
}

if ((Get-TimeZone).Id -ne 'SE Asia Standard Time') {
    throw 'Host timezone must be UTC+7 SE Asia Standard Time; no timezone change performed'
}
if (-not $Config -or $Config.Contains('"') -or $Python.Contains('"')) {
    throw 'Explicit private configuration path required'
}
$configPath = (Resolve-Path -LiteralPath $Config).Path
$pythonPath = (Resolve-Path -LiteralPath $Python).Path
if ($Mode -eq 'Install') {
    if (-not $Verification) { throw 'Actual local integration acceptance evidence required' }
    $proof = Get-Content -LiteralPath $Verification -Raw | ConvertFrom-Json
    $ageHours = ([datetimeoffset]::UtcNow - [datetimeoffset]$proof.verified_utc).TotalHours
    if ($proof.schema -ne 1 -or $proof.config_sha256 -ne (Get-FileHash -LiteralPath $configPath -Algorithm SHA256).Hash.ToLowerInvariant() -or
        $proof.backup -ne 'PASS' -or $proof.monitor -ne 'PASS' -or $proof.crypto_failure_guards -ne 'PASS' -or
        $proof.watchdog -ne 'VERIFIED' -or $ageHours -lt 0 -or $ageHours -ge 24) {
        throw 'Missing, stale or mismatched actual local acceptance; installation refused'
    }
}
$principal = New-ScheduledTaskPrincipal -UserId $operator -LogonType Interactive -RunLevel Limited
$settings = New-ScheduledTaskSettingsSet -StartWhenAvailable -MultipleInstances IgnoreNew `
    -ExecutionTimeLimit (New-TimeSpan -Hours 1) -AllowStartIfOnBatteries -DontStopIfGoingOnBatteries
$definitions = @(
    @{Name=$names[0];Action='backup';Trigger=(New-ScheduledTaskTrigger -Daily -At '03:00')},
    @{Name=$names[1];Action='monitor';Trigger=(New-ScheduledTaskTrigger -Once -At (Get-Date).AddMinutes(1) -RepetitionInterval (New-TimeSpan -Minutes 5))},
    @{Name=$names[2];Action='watchdog';Trigger=(New-ScheduledTaskTrigger -Once -At (Get-Date).AddMinutes(1) -RepetitionInterval (New-TimeSpan -Minutes 15))}
)
# Check every name before registering any task; never overwrite an existing task.
foreach ($definition in $definitions) {
    if (Get-ScheduledTask -TaskPath $taskPath -TaskName $definition.Name -ErrorAction SilentlyContinue) {
        throw 'Task already exists; inspect exact owned tasks before replacement'
    }
}
foreach ($definition in $definitions) {
    $action = New-ScheduledTaskAction -Execute $pythonPath -WorkingDirectory $root `
        -Argument ('"' + $scriptPath + '" ' + $definition.Action + ' --config "' + $configPath + '"')
    $task = New-ScheduledTask -Action $action -Trigger $definition.Trigger -Principal $principal `
        -Settings $settings -Description 'StockFlow Task13 synthetic demo operations v1'
    if ($Mode -eq 'Install') {
        Register-ScheduledTask -TaskPath $taskPath -TaskName $definition.Name -InputObject $task | Out-Null
    } else {
        [pscustomobject]@{Name=$definition.Name;Operator=$operator;RunLevel='Limited';Logon='Interactive';Action=$definition.Action;Installed=$false}
    }
}

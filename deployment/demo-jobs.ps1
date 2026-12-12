<#{
Current-user Task Scheduler lifecycle for the isolated synthetic demo only.
No account password, key, elevation, Docker startup or unrelated task operation.
}#>
[CmdletBinding()]
param(
    [ValidateSet('Plan','Install','Inspect','Silence','Disable','Uninstall')][string]$Mode = 'Plan',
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
$windowlessPath = Join-Path $PSScriptRoot 'windowless_jobs.py'
$pythonPath = (Resolve-Path -LiteralPath $Python).Path
$pythonwPath = Join-Path (Split-Path -Parent $pythonPath) 'pythonw.exe'
$jobActions = @{'Demo Backup'='backup';'Demo Monitor'='monitor';'Demo Watchdog'='watchdog'}

function Assert-WindowlessRuntime {
    if (-not (Test-Path -LiteralPath $pythonwPath) -or -not (Test-Path -LiteralPath $windowlessPath)) {
        throw 'Existing GUI Python runtime and windowless entry point required'
    }
    $pe = [IO.File]::ReadAllBytes($pythonwPath)
    if ($pe.Length -lt 64) { throw 'Invalid GUI Python executable' }
    $offset = [BitConverter]::ToInt32($pe,0x3c)
    if ($offset -lt 0 -or $offset+94 -gt $pe.Length -or
        [BitConverter]::ToUInt32($pe,$offset) -ne 0x00004550 -or
        [BitConverter]::ToUInt16($pe,$offset+24+68) -ne 2) {
        throw 'pythonw must be a Windows GUI-subsystem executable'
    }
}

function Assert-OwnedTask($Task) {
    $principalSid = ([System.Security.Principal.NTAccount]::new($Task.Principal.UserId)).Translate([System.Security.Principal.SecurityIdentifier]).Value
    if ($Task.TaskPath -ne $taskPath -or $names -notcontains $Task.TaskName -or
        $Task.Description -ne 'StockFlow Task13 synthetic demo operations v1' -or
        $Task.Actions.Count -ne 1 -or $Task.Actions[0].WorkingDirectory -ne $root -or
        $principalSid -ne $operatorSid -or $Task.Principal.RunLevel -ne 'Limited' -or
        $Task.Principal.LogonType -ne 'Interactive' -or $Task.Actions.Count -ne 1) {
        throw 'Task identity mismatch; no change made'
    }
    $action = $Task.Actions[0]
    $entry = if ($action.Execute -ieq $pythonPath) { $scriptPath }
             elseif ($action.Execute -ieq $pythonwPath) { $windowlessPath }
             else { throw 'Unexpected task executable' }
    $pattern = '^"' + [regex]::Escape($entry) + '" ' + $jobActions[$Task.TaskName] + ' --config "([^\"]+)"$'
    if (-not [regex]::IsMatch($action.Arguments,$pattern)) { throw 'Exact task arguments mismatch' }
}

if ($Mode -eq 'Silence') {
    Assert-WindowlessRuntime
    # Validate all targets before changing any; update only Actions through COM.
    $owned = @($names | ForEach-Object { $t=Get-ScheduledTask -TaskPath $taskPath -TaskName $_; Assert-OwnedTask $t; $t })
    $service=New-Object -ComObject 'Schedule.Service';$service.Connect();$folder=$service.GetFolder($taskPath.TrimEnd('\'))
    $changes=@()
    function Stable-Definition($text) {
        $xml=[xml]$text
        foreach($query in @("/*[local-name()='Task']/*[local-name()='Actions']",
                           "/*[local-name()='Task']/*[local-name()='RegistrationInfo']/*[local-name()='SecurityDescriptor']")) {
            $node=$xml.SelectSingleNode($query);if($node){[void]$node.ParentNode.RemoveChild($node)}
        }
        return $xml.OuterXml
    }
    try {
        foreach($task in $owned) {
            $registered=$folder.GetTask($task.TaskName);$original=$registered.Xml;$sddl=$registered.GetSecurityDescriptor(7)
            $definition=$registered.Definition;$action=$definition.Actions.Item(1)
            if ($action.Path -ieq $pythonwPath) { continue }
            $argsPattern='^"'+[regex]::Escape($scriptPath)+'" '+$jobActions[$task.TaskName]+' --config "([^\"]+)"$'
            $match=[regex]::Match($action.Arguments,$argsPattern)
            if (-not $match.Success) { throw 'Task changed since review' }
            $privateConfig=$match.Groups[1].Value
            if (-not (Test-Path -LiteralPath $privateConfig)) { throw 'Existing job configuration missing' }
            $action.Path=$pythonwPath
            $action.Arguments='"'+$windowlessPath+'" '+$jobActions[$task.TaskName]+' --config "'+$privateConfig+'"'
            [void]$folder.RegisterTaskDefinition($task.TaskName,$definition,4,$null,$null,3,$sddl)
            $changes+=@{Name=$task.TaskName;Xml=$original;Sddl=$sddl}
            $after=$folder.GetTask($task.TaskName)
            if ((Stable-Definition $original) -cne (Stable-Definition $after.Xml) -or $after.GetSecurityDescriptor(7) -cne $sddl) {
                throw 'Non-action task definition or permissions changed'
            }
            $actual=$after.Definition.Actions.Item(1)
            if ($actual.Path -ine $pythonwPath -or $actual.Arguments -cne $action.Arguments) { throw 'Windowless action mismatch' }
        }
    } catch {
        foreach($prior in $changes) { [void]$folder.RegisterTask($prior.Name,$prior.Xml,4,$null,$null,3,$prior.Sddl) }
        throw
    }
    Write-Output 'PASS: exact owned tasks use pythonw and no-console children; schedules/security retained'
    return
}

if ($Mode -in @('Inspect','Disable','Uninstall')) {
    foreach ($name in $names) {
        $task = Get-ScheduledTask -TaskPath $taskPath -TaskName $name -ErrorAction SilentlyContinue
        if ($null -eq $task) { continue }
        Assert-OwnedTask $task
        if ($Mode -eq 'Inspect') {
            $info = $task | Get-ScheduledTaskInfo
            [pscustomobject]@{Name=$name;State=$task.State;LastRun=$info.LastRunTime;Result=$info.LastTaskResult;NextRun=$info.NextRunTime;Windowless=($task.Actions[0].Execute -ieq $pythonwPath)}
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
Assert-WindowlessRuntime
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
    $action = New-ScheduledTaskAction -Execute $pythonwPath -WorkingDirectory $root `
        -Argument ('"' + $windowlessPath + '" ' + $definition.Action + ' --config "' + $configPath + '"')
    $task = New-ScheduledTask -Action $action -Trigger $definition.Trigger -Principal $principal `
        -Settings $settings -Description 'StockFlow Task13 synthetic demo operations v1'
    if ($Mode -eq 'Install') {
        Register-ScheduledTask -TaskPath $taskPath -TaskName $definition.Name -InputObject $task | Out-Null
    } else {
        [pscustomobject]@{Name=$definition.Name;Operator=$operator;RunLevel='Limited';Logon='Interactive';Action=$definition.Action;Installed=$false}
    }
}

# Run in a local terminal. HTTP is restricted to the StockFlow loopback listener.
$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest

Add-Type -AssemblyName System.Net.Http
$handler = [Net.Http.HttpClientHandler]::new()
$handler.AllowAutoRedirect = $false
$handler.UseProxy = $false
$client = [Net.Http.HttpClient]::new($handler)
$client.BaseAddress = [uri]'http://127.0.0.1:8080'
$client.Timeout = [TimeSpan]::FromSeconds(15)

$run = 'P45-' + [guid]::NewGuid().ToString('N').Substring(0, 12).ToUpperInvariant()
$backendRoot = (Resolve-Path -LiteralPath (Join-Path $PSScriptRoot '../../..')).Path
$logDirectory = Join-Path $backendRoot 'logs'
New-Item -ItemType Directory -Path $logDirectory -Force | Out-Null
$log = Join-Path $logDirectory "task4-phase45-live-$run.log"
$api = '/api/v1'
$adminToken = $null
$failed = $false
$completed = $false
$partners = @{}
$accounts = [Collections.Generic.List[hashtable]]::new()
$roles = @(
    @{code="$run-SUP"; permission='SUPPLIER_MANAGE'; own='suppliers'; other='customers'},
    @{code="$run-CUS"; permission='CUSTOMER_MANAGE'; own='customers'; other='suppliers'}
)
$createdRoles = $false

function Write-Result([string]$Message) {
    Add-Content -LiteralPath $log -Encoding UTF8 -Value $Message
    Write-Host $Message
}

function Assert-Check([bool]$Condition, [string]$Label) {
    if (-not $Condition) { Write-Result "FAIL $Label"; throw "Assertion failed" }
    Write-Result "PASS $Label"
}

function Invoke-Check(
    [string]$Label, [string]$Method, [string]$Path, [int]$Expected,
    [string]$Token = '', [hashtable]$Body = $null
) {
    $request = [Net.Http.HttpRequestMessage]::new([Net.Http.HttpMethod]::new($Method), $Path)
    $response = $null
    try {
        if ($Token) {
            $request.Headers.Authorization = [Net.Http.Headers.AuthenticationHeaderValue]::new('Bearer', $Token)
        }
        if ($null -ne $Body) {
            $request.Content = [Net.Http.StringContent]::new(
                (ConvertTo-Json -InputObject $Body -Depth 8 -Compress),
                [Text.Encoding]::UTF8, 'application/json')
        }
        $response = $client.SendAsync($request).GetAwaiter().GetResult()
        $status = [int]$response.StatusCode
        if ($status -ne $Expected) {
            Write-Result "FAIL $Label returned HTTP $status (expected $Expected)"
            throw 'Unexpected HTTP status'
        }
        Write-Result "PASS $Label HTTP $status"
        if ($status -lt 300) {
            $json = $response.Content.ReadAsStringAsync().GetAwaiter().GetResult()
            return ConvertFrom-Json -InputObject $json
        }
    } finally {
        if ($response) { $response.Dispose() }
        $request.Dispose()
    }
}

function Set-Inactive([string]$Label, [string]$Path, $Current) {
    if ($Current.status -eq 'ACTIVE') {
        $null = Invoke-Check $Label PATCH "$Path/status" 200 $adminToken @{
            status = 'INACTIVE'; version = $Current.version
        }
    }
}

function Invoke-DatabaseCheck([string]$Sql) {
    # Only the fixed local development Docker service is used. Writes affect generated fixture roles.
    $rows = & docker.exe exec stockflow-db psql -X -qAt -v ON_ERROR_STOP=1 -U stockflow -d stockflow -c $Sql 2>$null
    if ($LASTEXITCODE -ne 0) { throw 'PostgreSQL read-only verification failed' }
    return ($rows -join ',')
}

function New-TestAccount([string]$Label, [long]$RoleId) {
    $username = "$run-$Label".ToLowerInvariant()
    $password = [guid]::NewGuid().ToString('N') + '!Aa0'
    try {
        $row = (Invoke-Check "Create $Label account" POST "$api/users" 201 $adminToken @{
            username=$username; password=$password; roleIds=@($RoleId); warehouseIds=@(); status='ACTIVE'
        }).data
        $account = @{id=$row.account.id; label=$Label; token=$null}
        $accounts.Add($account)
        $account.token = (Invoke-Check "$Label login" POST "$api/auth/login" 200 -Body @{
            username=$username; password=$password
        }).data.accessToken
        return $account
    } finally {
        Remove-Variable password
    }
}

try {
    Write-Result "Phase 4.5 live run $run"
    $health = Invoke-Check 'Health' GET '/actuator/health' 200
    Assert-Check ($health.status -eq 'UP') 'StockFlow backend UP'
    $null = Invoke-Check 'Anonymous supplier access' GET "$api/suppliers" 401
    $null = Invoke-Check 'Anonymous customer access' GET "$api/customers" 401
    Assert-Check ((Invoke-DatabaseCheck "SELECT count(*) FROM flyway_schema_history WHERE version='22' AND success") -eq '1') 'Local database has V22'
    $activeAdmin = Invoke-DatabaseCheck @"
SELECT count(*) FROM users u JOIN user_roles ur ON ur.user_id=u.id JOIN roles r ON r.id=ur.role_id
WHERE u.id=20 AND u.username='admin' AND u.status='ACTIVE' AND u.deleted_at IS NULL AND r.code='ADMIN';
"@
    Assert-Check ($activeAdmin -eq '1') 'Local admin 20 exists and is active'
    $secret = Read-Host 'Password for local StockFlow administrator admin' -AsSecureString
    if ($null -eq $secret) { throw 'Prompt cancelled' }
    try {
        $adminToken = (Invoke-Check 'Administrator login' POST "$api/auth/login" 200 -Body @{
            username='admin'; password=[pscredential]::new('admin',$secret).GetNetworkCredential().Password
        }).data.accessToken
    } finally {
        $secret.Dispose()
        Remove-Variable secret
    }
    $me = (Invoke-Check 'Administrator identity' GET "$api/auth/me" 200 $adminToken).data
    Assert-Check ($me.id -eq 20 -and $me.username -ceq 'admin' -and $me.roles -contains 'ADMIN') 'Authenticated expected administrator'

    foreach ($resource in @('suppliers','customers')) {
        $path = "$api/$resource"
        $phone = if ($resource -eq 'suppliers') { '090 000 1234' } else { '+84 90 000 1234' }
        $body = @{code=" $($run.ToLowerInvariant()) "; name="$run original"; phone=" $phone "
            email=' contact@example.test '; address=' Fixture address '}
        $row = (Invoke-Check "Create $resource fixture" POST $path 201 $adminToken $body).data
        $partners[$resource] = @{id=[long]$row.id; phone=$phone}
        Write-Result "Fixture $resource id=$($row.id)"
        Assert-Check ($row.code -ceq $run -and $row.version -eq 0 -and $row.status -eq 'ACTIVE' -and
            $row.phone -ceq $phone -and $row.email -ceq 'contact@example.test' -and
            $row.address -ceq 'Fixture address') "$resource canonical code and contacts"
        $detail = "$path/$($row.id)"
        $read = (Invoke-Check "$resource detail" GET $detail 200 $adminToken).data
        Assert-Check ($read.id -eq $row.id) "$resource detail matches fixture"
        $search = "${path}?search=$($run.ToLowerInvariant())&size=1&sort=code%2Casc"
        $first = (Invoke-Check "$resource search page zero" GET "$search&page=0" 200 $adminToken).data
        $second = (Invoke-Check "$resource search page one" GET "$search&page=1" 200 $adminToken).data
        Assert-Check ($first.totalElements -eq 1 -and $first.content[0].id -eq $row.id -and
            $second.page -eq 1 -and $second.content.Count -eq 0) "$resource pagination matches search"
        $null = Invoke-Check "$resource canonical duplicate" POST $path 409 $adminToken $body
        $null = Invoke-Check "$resource malformed email" POST $path 400 $adminToken @{
            code="$run-INVALID"; name='Invalid'; email='invalid'
        }
        $edit = @{name="$run edited"; phone=$phone; version=0}
        $updated = (Invoke-Check "$resource update" PUT $detail 200 $adminToken $edit).data
        Assert-Check ($updated.version -eq 1 -and $updated.code -ceq $run -and $updated.name -ceq "$run edited" -and
            $null -eq $updated.email -and $null -eq $updated.address) "$resource update clears omitted contacts"
        $null = Invoke-Check "$resource stale update" PUT $detail 409 $adminToken $edit
        $null = Invoke-Check "$resource deactivate" PATCH "$detail/status" 200 $adminToken @{status='INACTIVE'; version=1}
        $inactive = (Invoke-Check "$resource inactive detail" GET $detail 200 $adminToken).data
        $activePage = (Invoke-Check "$resource active filter" GET $search 200 $adminToken).data
        Assert-Check ($inactive.status -eq 'INACTIVE' -and $inactive.version -eq 2 -and
            $activePage.totalElements -eq 0) "$resource inactive record remains available by ID"
        $null = Invoke-Check "$resource stale status" PATCH "$detail/status" 409 $adminToken @{status='ACTIVE'; version=1}
        $active = (Invoke-Check "$resource reactivate" PATCH "$detail/status" 200 $adminToken @{status='ACTIVE'; version=2}).data
        Assert-Check ($active.id -eq $row.id -and $active.version -eq 3 -and $active.status -eq 'ACTIVE') "$resource reactivation preserves identity"
    }
    Assert-Check ($partners.Count -eq 2) 'Identical canonical code accepted in independent namespaces'

    $existingRoles = (Invoke-Check 'Read system roles' GET "$api/roles" 200 $adminToken).data
    $readerRole = @($existingRoles | Where-Object code -EQ 'ACCOUNTANT')
    Assert-Check ($readerRole.Count -eq 1) 'Found Accountant read-only partner role'
    $reader = New-TestAccount 'reader' $readerRole[0].id
    foreach ($resource in $partners.Keys) {
        $detail = "$api/$resource/$($partners[$resource].id)"
        $null = Invoke-Check "Reader can see $resource" GET $detail 200 $reader.token
        $null = Invoke-Check "Reader cannot create $resource" POST "$api/$resource" 403 $reader.token @{code="$run-DENIED"; name='Denied'}
        $null = Invoke-Check "Reader cannot update $resource" PUT $detail 403 $reader.token @{name='Denied'; version=3}
        $null = Invoke-Check "Reader cannot change $resource status" PATCH "$detail/status" 403 $reader.token @{status='INACTIVE'; version=3}
    }
    foreach ($role in $roles) {
        # No role creation API exists. Only the generated fixture role receives a grant.
        $createdRoles = $true
        $roleId = Invoke-DatabaseCheck @"
WITH r AS (INSERT INTO roles(code,name) VALUES ('$($role.code)','$($role.code)') RETURNING id)
INSERT INTO role_permissions(role_id,permission_id)
SELECT r.id,p.id FROM r CROSS JOIN permissions p WHERE p.code='$($role.permission)' RETURNING role_id;
"@
        Assert-Check ($roleId -match '^\d+$') "Created fixture $($role.permission) role"
        $editor = New-TestAccount $role.own ([long]$roleId)
        $fixture = $partners[$role.own]
        $own = (Invoke-Check "$($role.permission) can update its own resource" PUT "$api/$($role.own)/$($fixture.id)" 200 $editor.token @{
            name="$run edited"; phone=$fixture.phone; version=3
        }).data
        Assert-Check ($own.version -eq 3) 'Authorized no-op leaves version unchanged'
        $null = Invoke-Check "$($role.permission) cannot update the other resource" PUT "$api/$($role.other)/$($partners[$role.other].id)" 403 $editor.token @{name='Denied'; version=3}
    }
    $completed = $true
} catch {
    $failed = $true
    Write-Result 'FAIL Scenarios stopped. See the most recent check. Cleanup follows.'
} finally {
    if ($adminToken) {
        foreach ($account in $accounts) {
            if ($account.token) {
                try {
                    $null = Invoke-Check "Revoke $($account.label) session" POST "$api/auth/logout" 200 $account.token
                    $null = Invoke-Check "Revoked $($account.label) bearer rejected" GET "$api/auth/me" 401 $account.token
                } catch { $failed = $true; Write-Result "FAIL Session cleanup for $($account.label)" }
                $account.token = $null
            }
            try {
                $null = Invoke-Check "Deactivate $($account.label)" PATCH "$api/users/$($account.id)/status" 200 $adminToken @{status='INACTIVE'}
                if ($account.label -ne 'reader') {
                    $null = Invoke-Check "Detach $($account.label) test role" PUT "$api/users/$($account.id)/roles" 200 $adminToken @{roleIds=@()}
                }
            } catch { $failed = $true; Write-Result "FAIL Account cleanup for $($account.label)" }
        }
        foreach ($resource in $partners.Keys) {
            try {
                $path = "$api/$resource/$($partners[$resource].id)"
                $current = (Invoke-Check "Read $resource fixture for cleanup" GET $path 200 $adminToken).data
                if ($current.code -cne $run) { throw 'Fixture identity mismatch' }
                Set-Inactive "Deactivate $resource fixture" $path $current
            } catch { $failed = $true; Write-Result "FAIL Cleanup for $resource" }
        }
        try {
            $null = Invoke-Check 'Revoke administrator session' POST "$api/auth/logout" 200 $adminToken
            $null = Invoke-Check 'Revoked administrator bearer rejected' GET "$api/auth/me" 401 $adminToken
        } catch { $failed = $true; Write-Result 'FAIL Administrator session cleanup' }
        $adminToken = $null
    }
    if ($createdRoles) {
        try {
            $null = Invoke-DatabaseCheck @"
BEGIN;
DELETE FROM role_permissions rp USING roles r WHERE rp.role_id=r.id AND r.code IN ('$run-SUP','$run-CUS');
DELETE FROM roles WHERE code IN ('$run-SUP','$run-CUS');
COMMIT;
"@
            Assert-Check ((Invoke-DatabaseCheck "SELECT count(*) FROM roles WHERE code IN ('$run-SUP','$run-CUS')") -eq '0') 'Fixture roles removed'
        } catch { $failed = $true; Write-Result 'FAIL Fixture role cleanup' }
    }
    if ($completed) {
        try {
            foreach ($resource in $partners.Keys) {
                $id = $partners[$resource].id
                $type = $resource.Substring(0,$resource.Length-1).ToUpperInvariant()
                $actions = Invoke-DatabaseCheck "SELECT string_agg(action,',' ORDER BY id) FROM audit_logs WHERE entity_type='$type' AND entity_id='$id'"
                Assert-Check ($actions -ceq "${type}_CREATED,${type}_UPDATED,${type}_DEACTIVATED,${type}_ACTIVATED,${type}_DEACTIVATED") "$resource exact audit sequence"
                $auditCount = Invoke-DatabaseCheck @"
SELECT count(*) FROM audit_logs WHERE entity_type='$type' AND entity_id='$id' AND actor_id=20
  AND after_values->>'code'='$run'
  AND NOT (before_values ?| array['email','phone','address','password','accessToken','refreshToken'])
  AND NOT (after_values ?| array['email','phone','address','password','accessToken','refreshToken'])
  AND CASE WHEN action='${type}_CREATED' THEN before_values='{}'::jsonb
           ELSE (after_values->>'version')::int=(before_values->>'version')::int+1 END;
"@
                Assert-Check ($auditCount -eq '5') "$resource audits include actor and versions and omit contact values"
                Assert-Check ((Invoke-DatabaseCheck "SELECT count(*) FROM $resource WHERE id=$id AND code='$run' AND status='INACTIVE'") -eq '1') "$resource fixture inactive in PostgreSQL"
            }
            $ids = @($accounts | ForEach-Object { [long]$_.id }) -join ','
            Assert-Check ((Invoke-DatabaseCheck "SELECT count(*) FROM users WHERE id IN ($ids) AND status='INACTIVE'") -eq '3') 'All fixture accounts inactive in PostgreSQL'
            Assert-Check ((Invoke-DatabaseCheck "SELECT count(*) FROM refresh_tokens WHERE user_id IN ($ids) AND revoked_at IS NULL") -eq '0') 'All fixture account refresh sessions revoked in PostgreSQL'
            $health = Invoke-Check 'Health after cleanup' GET '/actuator/health' 200
            Assert-Check ($health.status -eq 'UP') 'Development backend remains UP'
        } catch { $failed = $true; Write-Result 'FAIL PostgreSQL audit, fixture cleanup or health checks' }
    }
    $client.Dispose()
}
if ($failed -or -not $completed) {
    Write-Result 'RESULT FAIL'
    exit 1
}
Write-Result 'RESULT PASS'

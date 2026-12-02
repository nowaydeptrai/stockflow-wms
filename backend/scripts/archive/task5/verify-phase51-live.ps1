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

$run = 'W51-' + [guid]::NewGuid().ToString('N').Substring(0,12).ToUpperInvariant()
$backendRoot = (Resolve-Path -LiteralPath (Join-Path $PSScriptRoot '../../..')).Path
$logDir = Join-Path $backendRoot 'logs'
New-Item -ItemType Directory -Path $logDir -Force | Out-Null
$log = Join-Path $logDir "task5-phase51-live-$run.log"
$api = '/api/v1'
$path = "$api/warehouses"
$adminToken = $null
$managerToken = $null
$managerId = $null
$warehouses = [Collections.Generic.List[long]]::new()
$passed = $false
$failed = $false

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
    [string]$Token = '', [object]$Body = $null
) {
    $destination = [uri]::new($client.BaseAddress, $Path)
    if ($destination.GetLeftPart([UriPartial]::Authority) -cne $client.BaseAddress.GetLeftPart([UriPartial]::Authority)) {
        throw 'Request template leaves the verified loopback origin'
    }
    $request = [Net.Http.HttpRequestMessage]::new([Net.Http.HttpMethod]::new($Method), $destination)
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

function Invoke-DatabaseCheck([string]$Sql) {
    # Read-only assertions use the fixed local development Docker service.
    $rows = & docker.exe exec stockflow-db psql -X -qAt -v ON_ERROR_STOP=1 -U stockflow -d stockflow -c $Sql 2>$null
    if ($LASTEXITCODE -ne 0) { throw 'PostgreSQL read-only verification failed' }
    return ($rows -join ',')
}

try {
    Write-Result "Phase 5.1 run $run"
    Write-Result "Sanitized log $log"
    $health = Invoke-Check 'Health preflight' GET '/actuator/health' 200
    Assert-Check ($health.status -ceq 'UP') 'Loopback backend UP'
    $null = Invoke-Check 'Anonymous warehouse request' GET $path 401
    $db = Invoke-DatabaseCheck "SELECT current_database() || ':' || current_setting('port') || ':' || max(version::int) FROM flyway_schema_history WHERE success"
    Assert-Check ($db -ceq 'stockflow:5432:23') 'Persistent PostgreSQL stockflow on 5432 at V23'
    $admin = Invoke-DatabaseCheck @"
SELECT count(*) FROM users u JOIN user_roles ur ON ur.user_id=u.id JOIN roles r ON r.id=ur.role_id
WHERE u.id=20 AND u.username='admin' AND u.status='ACTIVE' AND u.deleted_at IS NULL AND r.code='ADMIN';
"@
    Assert-Check ($admin -eq '1') 'Expected administrator exists and is active'
    $secret = Read-Host 'Password for existing StockFlow administrator admin' -AsSecureString
    if ($null -eq $secret) { throw 'Password prompt cancelled' }
    try {
        $adminToken = (Invoke-Check 'Administrator login' POST "$api/auth/login" 200 -Body @{
            username='admin'; password=[pscredential]::new('admin',$secret).GetNetworkCredential().Password
        }).data.accessToken
    } finally {
        $secret.Dispose()
        Remove-Variable secret
    }
    $me = (Invoke-Check 'Administrator identity' GET "$api/auth/me" 200 $adminToken).data
    Assert-Check ($me.id -eq 20 -and $me.username -ceq 'admin' -and $me.roles -ccontains 'ADMIN' -and
        $me.permissions -ccontains 'WAREHOUSE_MANAGE' -and $me.permissions -ccontains 'WAREHOUSE_ACCESS_GLOBAL') 'Authenticated administrator 20 with global warehouse management'

    $primary = (Invoke-Check 'Create dedicated warehouse A' POST $path 201 $adminToken @{
        code=" $($run.ToLowerInvariant())-a "; name=' Warehouse Alpha '; address='  Live verification address  '
    }).data
    $warehouses.Add([long]$primary.id)
    Write-Result "Fixture warehouse A id=$($primary.id)"
    Assert-Check ($primary.code -ceq "$run-A" -and $primary.name -ceq 'Warehouse Alpha' -and
        $primary.address -ceq 'Live verification address' -and $primary.version -eq 0 -and
        $primary.status -ceq 'ACTIVE') 'Canonical code, normalized fields and initial version'
    $other = (Invoke-Check 'Create dedicated warehouse B' POST $path 201 $adminToken @{
        code="$run-B"; name='Warehouse Beta'
    }).data
    $warehouses.Add([long]$other.id)
    Write-Result "Fixture warehouse B id=$($other.id)"
    Assert-Check ($other.code -ceq "$run-B" -and $null -eq $other.address) 'Second fixture code and optional address'
    $a = "$path/$($primary.id)"
    $b = "$path/$($other.id)"
    $read = (Invoke-Check 'Warehouse detail' GET $a 200 $adminToken).data
    Assert-Check ($read.id -eq $primary.id -and $read.code -ceq $primary.code) 'Detail matches fixture'
    $query = "${path}?search=$($run.ToLowerInvariant())&size=1&sort=code%2Casc"
    $page0 = (Invoke-Check 'Warehouse search first page' GET "$query&page=0" 200 $adminToken).data
    $page1 = (Invoke-Check 'Warehouse search second page' GET "$query&page=1" 200 $adminToken).data
    Assert-Check ($page0.totalElements -eq 2 -and $page1.totalElements -eq 2 -and
        $page0.content[0].id -eq $primary.id -and $page1.content[0].id -eq $other.id) 'Stable, case-insensitive search and pagination'
    $null = Invoke-Check 'Duplicate normalized code' POST $path 409 $adminToken @{
        code=" $($run.ToLowerInvariant())-a "; name='Duplicate'
    }
    $null = Invoke-Check 'Invalid warehouse input' POST $path 400 $adminToken @{code='bad code'; name=' '}
    $changed = (Invoke-Check 'Update warehouse metadata' PUT $a 200 $adminToken @{
        name='Warehouse Alpha updated'; address=' '; version=0
    }).data
    Assert-Check ($changed.version -eq 1 -and $changed.code -ceq "$run-A" -and
        $changed.name -ceq 'Warehouse Alpha updated' -and $null -eq $changed.address) 'Metadata update advances version and clears address'
    $null = Invoke-Check 'Stale update' PUT $a 409 $adminToken @{name='Stale'; version=0}
    $null = Invoke-Check 'Immutable code' PUT $a 400 $adminToken @{name='Change'; code="$run-CHANGE"; version=1}

    $roles = (Invoke-Check 'Read system roles' GET "$api/roles" 200 $adminToken).data
    $managerRole = @($roles | Where-Object code -CEQ 'WAREHOUSE_MANAGER')
    Assert-Check ($managerRole.Count -eq 1) 'Found seeded warehouse manager role'
    $username = "$run-manager".ToLowerInvariant()
    $password = [guid]::NewGuid().ToString('N') + '!Aa0'
    try {
        $account = (Invoke-Check 'Create dedicated manager account' POST "$api/users" 201 $adminToken @{
            username=$username; password=$password; roleIds=@([long]$managerRole[0].id)
            warehouseIds=@(); status='ACTIVE'
        }).data
        $managerId = [long]$account.account.id
        Write-Result "Fixture manager id=$managerId"
        $managerToken = (Invoke-Check 'Dedicated manager login' POST "$api/auth/login" 200 -Body @{
            username=$username; password=$password
        }).data.accessToken
    } finally {
        Remove-Variable password
    }
    $assignment = "$api/users/$managerId/warehouses"
    $empty = (Invoke-Check 'Unassigned manager list' GET $query 200 $managerToken).data
    Assert-Check ($empty.totalElements -eq 0) 'No metadata for unassigned warehouses'
    $null = Invoke-Check 'Unauthorized warehouse creation' POST $path 403 $managerToken @{
        code="$run-DENIED"; name='Denied'
    }
    $null = Invoke-Check 'Assign warehouse A' PUT $assignment 200 $adminToken @{warehouseIds=@($primary.id)}
    $scope = (Invoke-Check 'Scoped warehouse list' GET "$query&status=ALL" 200 $managerToken).data
    Assert-Check ($scope.totalElements -eq 1 -and $scope.content[0].id -eq $primary.id) 'Page content and total respect scope'
    $null = Invoke-Check 'Assigned detail' GET $a 200 $managerToken
    $null = Invoke-Check 'Cross-warehouse detail' GET $b 404 $managerToken
    $null = Invoke-Check 'Cross-warehouse metadata update' PUT $b 404 $managerToken @{name='Denied'; version=0}
    $null = Invoke-Check 'Scoped manager cannot change warehouse status' PATCH "$a/status" 403 $managerToken @{
        status='INACTIVE'; version=1
    }

    $inactive = (Invoke-Check 'Deactivate warehouse A' PATCH "$a/status" 200 $adminToken @{
        status='INACTIVE'; version=1
    }).data
    Assert-Check ($inactive.status -ceq 'INACTIVE' -and $inactive.version -eq 2) 'Deactivation advances version'
    $null = Invoke-Check 'Stale lifecycle edit' PATCH "$a/status" 409 $adminToken @{status='ACTIVE'; version=1}
    $history = (Invoke-Check 'Administrator reads inactive warehouse' GET $a 200 $adminToken).data
    Assert-Check ($history.status -ceq 'INACTIVE') 'Inactive administrative detail'
    $historicalList = (Invoke-Check 'Administrator inactive warehouse search' GET "$query&status=INACTIVE" 200 $adminToken).data
    Assert-Check ($historicalList.totalElements -eq 1 -and $historicalList.content[0].id -eq $primary.id) 'Inactive administrative list'
    $null = Invoke-Check 'Manager cannot access inactive warehouse' GET $a 404 $managerToken
    foreach ($token in @($adminToken,$managerToken)) {
        $operational = (Invoke-Check 'Operational scope while warehouse inactive' GET "$api/auth/me" 200 $token).data
        Assert-Check ($operational.warehouseScope.warehouseIds -notcontains $primary.id) 'Inactive warehouse excluded from operational scope'
    }
    $retained = (Invoke-Check 'Retain dormant assignment' PUT $assignment 200 $adminToken @{warehouseIds=@($primary.id)}).data
    Assert-Check (@($retained).Count -eq 1 -and @($retained)[0].warehouseId -eq $primary.id) 'Assignment row retained while inactive'
    $active = (Invoke-Check 'Reactivate warehouse A' PATCH "$a/status" 200 $adminToken @{status='ACTIVE'; version=2}).data
    Assert-Check ($active.id -eq $primary.id -and $active.version -eq 3 -and $active.status -ceq 'ACTIVE') 'Same identity restored'
    $null = Invoke-Check 'Dormant assignment restores scoped detail' GET $a 200 $managerToken
    $null = Invoke-Check 'Revoke dedicated warehouse assignment' PUT $assignment 200 $adminToken @{warehouseIds=@()}
    $null = Invoke-Check 'Same bearer loses warehouse access' GET $a 404 $managerToken
    $passed = $true
} catch {
    $failed = $true
    Write-Result "FAIL Scenario stopped at script line $($_.InvocationInfo.ScriptLineNumber) ($($_.Exception.GetType().Name)). Cleanup follows."
} finally {
    if ($adminToken) {
        if ($managerId) {
            try {
                $null = Invoke-Check 'Clear fixture manager assignments' PUT "$api/users/$managerId/warehouses" 200 $adminToken @{
                    warehouseIds=@()
                }
            } catch { $failed=$true; Write-Result 'FAIL Fixture assignment cleanup' }
        }
        if ($managerToken) {
            try {
                $null = Invoke-Check 'Revoke manager session' POST "$api/auth/logout" 200 $managerToken
                $null = Invoke-Check 'Revoked manager bearer rejected' GET "$api/auth/me" 401 $managerToken
            } catch { $failed=$true; Write-Result 'FAIL Manager session revocation' }
        }
        if ($managerId) {
            try {
                $null = Invoke-Check 'Deactivate dedicated manager' PATCH "$api/users/$managerId/status" 200 $adminToken @{
                    status='INACTIVE'
                }
            } catch { $failed=$true; Write-Result 'FAIL Fixture account cleanup' }
        }
        foreach ($id in $warehouses) {
            try {
                $current = (Invoke-Check 'Read warehouse for cleanup' GET "$path/$id" 200 $adminToken).data
                if (-not $current.code.StartsWith("$run-")) { throw 'Fixture identity mismatch' }
                if ($current.status -ceq 'ACTIVE') {
                    $null = Invoke-Check 'Deactivate verification warehouse' PATCH "$path/$id/status" 200 $adminToken @{
                        status='INACTIVE'; version=$current.version
                    }
                }
            } catch { $failed=$true; Write-Result "FAIL Fixture warehouse cleanup id=$id" }
        }
        try {
            $null = Invoke-Check 'Revoke administrator verification session' POST "$api/auth/logout" 200 $adminToken
            $null = Invoke-Check 'Revoked administrator bearer rejected' GET "$api/auth/me" 401 $adminToken
        } catch { $failed=$true; Write-Result 'FAIL Administrator session revocation' }
    }
    if ($passed) {
        try {
            $sequenceA = 'WAREHOUSE_CREATED,WAREHOUSE_UPDATED,WAREHOUSE_DEACTIVATED,WAREHOUSE_ACTIVATED,WAREHOUSE_DEACTIVATED'
            $sequenceB = 'WAREHOUSE_CREATED,WAREHOUSE_DEACTIVATED'
            foreach ($fixture in @(@{row=$primary; sequence=$sequenceA; count=5},@{row=$other; sequence=$sequenceB; count=2})) {
                $id = [long]$fixture.row.id
                $actions = Invoke-DatabaseCheck "SELECT string_agg(action,',' ORDER BY id) FROM audit_logs WHERE entity_type='WAREHOUSE' AND entity_id='$id'"
                Assert-Check ($actions -ceq $fixture.sequence) "Warehouse $id exact committed audit sequence"
                $redacted = Invoke-DatabaseCheck @"
SELECT count(*) FROM audit_logs WHERE entity_type='WAREHOUSE' AND entity_id='$id' AND actor_id=20
  AND after_values->>'code'='$($fixture.row.code)'
  AND NOT (before_values ?| array['address','password','accessToken','refreshToken'])
  AND NOT (after_values ?| array['address','password','accessToken','refreshToken'])
  AND CASE WHEN action='WAREHOUSE_CREATED' THEN before_values='{}'::jsonb
           ELSE (after_values->>'version')::int=(before_values->>'version')::int+1 END;
"@
                Assert-Check ($redacted -eq [string]$fixture.count) "Warehouse $id actor, version transition and redacted audit payload"
                Assert-Check ((Invoke-DatabaseCheck "SELECT status FROM warehouses WHERE id=$id") -eq 'INACTIVE') "Warehouse $id inactive in PostgreSQL"
            }
            Assert-Check ((Invoke-DatabaseCheck "SELECT status FROM users WHERE id=$managerId") -eq 'INACTIVE') 'Fixture manager inactive in PostgreSQL'
            Assert-Check ((Invoke-DatabaseCheck "SELECT count(*) FROM user_warehouse_access WHERE user_id=$managerId") -eq '0') 'No fixture assignments remain'
            Assert-Check ((Invoke-DatabaseCheck "SELECT count(*) FROM refresh_tokens WHERE user_id=$managerId AND revoked_at IS NULL") -eq '0') 'No active fixture manager sessions'
        } catch { $failed=$true; Write-Result 'FAIL PostgreSQL audit or fixture cleanup assertion' }
    }
    try {
        $health = Invoke-Check 'Final backend health' GET '/actuator/health' 200
        Assert-Check ($health.status -ceq 'UP') 'Backend remains UP'
    } catch { $failed=$true; Write-Result 'FAIL Final backend health' }
    $adminToken = $null
    $managerToken = $null
    $client.Dispose()
}
if ($failed -or -not $passed) { Write-Result 'RESULT FAIL'; exit 1 }
Write-Result 'RESULT PASS'

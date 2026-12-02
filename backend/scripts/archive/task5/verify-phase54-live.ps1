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

$run = 'W54-' + [guid]::NewGuid().ToString('N').Substring(0,12).ToUpperInvariant()
$backendRoot = (Resolve-Path -LiteralPath (Join-Path $PSScriptRoot '../../..')).Path
$logDir = Join-Path $backendRoot 'logs'
New-Item -ItemType Directory -Path $logDir -Force | Out-Null
$log = Join-Path $logDir "task5-phase54-live-$run.log"
$api = '/api/v1'
$base = "$api/warehouses"
$adminToken = $null
$viewerToken = $null
$viewerId = $null
$parents = [Collections.Generic.List[hashtable]]::new()
$children = [Collections.Generic.List[hashtable]]::new()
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

function Set-Status([string]$Label, [string]$Path, [string]$Status, [long]$Version) {
    return (Invoke-Check $Label PATCH "$Path/status" 200 $adminToken @{status=$Status; version=$Version}).data
}

function New-FixtureLocation([string]$Label,[long]$WarehouseId,[string]$Code,[string]$Name) {
    $row = (Invoke-Check $Label POST "$base/$WarehouseId/locations" 201 $adminToken @{code=$Code;name=$Name}).data
    $fixture = @{
        id=[long]$row.id; warehouseId=$WarehouseId; code=$Code.Trim().ToUpperInvariant()
        path="$base/$WarehouseId/locations/$($row.id)"
    }
    $children.Add($fixture)
    Write-Result "Fixture location id=$($fixture.id) warehouse=$WarehouseId"
    Assert-Check ($row.warehouseId -eq $WarehouseId -and $row.code -ceq $fixture.code -and
        $row.status -ceq 'ACTIVE' -and $row.version -eq 0) "$Label ownership, canonical code and initial version"
    return $fixture
}

try {
    Write-Result "Phase 5.4 run $run"
    Write-Result "Sanitized log $log"
    $health = Invoke-Check 'Health preflight' GET '/actuator/health' 200
    Assert-Check ($health.status -ceq 'UP') 'Loopback backend UP'
    $null = Invoke-Check 'Anonymous location request' GET "$base/1/locations" 401
    $db = Invoke-DatabaseCheck "SELECT current_database() || ':' || current_setting('port') || ':' || max(version::int) FROM flyway_schema_history WHERE success"
    Assert-Check ($db -ceq 'stockflow:5432:24') 'Persistent PostgreSQL stockflow on 5432 at V24'
    $admin = Invoke-DatabaseCheck @"
SELECT count(*) FROM users u JOIN user_roles ur ON ur.user_id=u.id JOIN roles r ON r.id=ur.role_id
WHERE u.id=20 AND u.username='admin' AND u.status='ACTIVE' AND u.deleted_at IS NULL AND r.code='ADMIN';
"@
    Assert-Check ($admin -eq '1') 'Expected administrator is active'
    $warehouseFingerprint = Invoke-DatabaseCheck "SELECT md5(concat((SELECT string_agg(to_jsonb(w)::text,'|' ORDER BY id) FROM warehouses w WHERE code NOT LIKE '$run-%'),(SELECT string_agg(to_jsonb(l)::text,'|' ORDER BY id) FROM locations l WHERE code NOT LIKE '$run-%')))"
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
        $me.permissions -ccontains 'LOCATION_MANAGE' -and $me.permissions -ccontains 'WAREHOUSE_ACCESS_GLOBAL') 'Authenticated administrator 20 with global location management'
    foreach ($suffix in @('A','B')) {
        $warehouse = (Invoke-Check "Create warehouse $suffix" POST $base 201 $adminToken @{
            code="$run-$suffix"; name="Phase 5.4 verification $suffix"
        }).data
        $parents.Add(@{id=[long]$warehouse.id;code="$run-$suffix";path="$base/$($warehouse.id)"})
        Write-Result "Fixture warehouse $suffix id=$($warehouse.id)"
    }
    $a = $parents[0]
    $b = $parents[1]
    $aLocations = "$($a.path)/locations"
    $bLocations = "$($b.path)/locations"
    $first = New-FixtureLocation 'Create location in warehouse A' $a.id " $($run.ToLowerInvariant())-01 " ' Main location '
    $other = New-FixtureLocation 'Reuse location code in warehouse B' $b.id "$run-01" 'Other warehouse location'
    $second = New-FixtureLocation 'Create second location for pagination' $a.id "$run-02" 'Second location'
    $null = Invoke-Check 'Duplicate canonical location in warehouse A' POST $aLocations 409 $adminToken @{
        code=" $($run.ToLowerInvariant())-01 "; name='Duplicate'
    }
    $null = Invoke-Check 'Invalid location input' POST $aLocations 400 $adminToken @{code='bad code';name=' '}
    $detail = (Invoke-Check 'Read location detail' GET $first.path 200 $adminToken).data
    Assert-Check ($detail.id -eq $first.id -and $detail.warehouseId -eq $a.id -and $detail.name -ceq 'Main location') 'Location detail matches owner and normalized name'
    $pageUrl = "${aLocations}?search=$($run.ToLowerInvariant())&size=1&sort=code%2Casc"
    $page0 = (Invoke-Check 'Location search page zero' GET "$pageUrl&page=0" 200 $adminToken).data
    $page1 = (Invoke-Check 'Location search page one' GET "$pageUrl&page=1" 200 $adminToken).data
    Assert-Check ($page0.totalElements -eq 2 -and $page1.totalElements -eq 2 -and $page0.content[0].id -eq $first.id -and
        $page1.content[0].id -eq $second.id) 'Search and pagination include only warehouse A'
    $null = Invoke-Check 'Wrong nested owner on read' GET "$bLocations/$($first.id)" 404 $adminToken
    $null = Invoke-Check 'Wrong nested owner on update' PUT "$bLocations/$($first.id)" 404 $adminToken @{name='Denied';version=0}
    $null = Invoke-Check 'Wrong nested owner on status change' PATCH "$bLocations/$($first.id)/status" 404 $adminToken @{status='INACTIVE';version=0}
    $updated = (Invoke-Check 'Update location metadata' PUT $first.path 200 $adminToken @{
        name=' Main edited ';version=0
    }).data
    Assert-Check ($updated.name -ceq 'Main edited' -and $updated.version -eq 1 -and $updated.code -ceq "$run-01") 'Version advances and code persists'
    $null = Invoke-Check 'Stale location update' PUT $first.path 409 $adminToken @{name='Stale';version=0}
    $null = Invoke-Check 'Ownership overposting rejected' PUT $first.path 400 $adminToken @{
        name='Denied';warehouseId=$b.id;version=1
    }
    $retired = Set-Status 'Deactivate location' $first.path 'INACTIVE' 1
    Assert-Check ($retired.status -ceq 'INACTIVE' -and $retired.version -eq 2) 'Location retires independently'
    $inactive = (Invoke-Check 'List inactive locations' GET "$pageUrl&status=INACTIVE" 200 $adminToken).data
    Assert-Check ($inactive.totalElements -eq 1 -and $inactive.content[0].id -eq $first.id) 'Location lifecycle filter'
    $null = Invoke-Check 'Stale location status change' PATCH "$($first.path)/status" 409 $adminToken @{
        status='ACTIVE';version=1
    }
    $parentInactive = Set-Status 'Deactivate parent warehouse' $a.path 'INACTIVE' 0
    Assert-Check ($parentInactive.status -ceq 'INACTIVE' -and $parentInactive.version -eq 1) 'Parent lifecycle updates its own version'
    $null = Invoke-Check 'Stale parent lifecycle request' PATCH "$($a.path)/status" 409 $adminToken @{
        status='ACTIVE';version=0
    }
    $historical = (Invoke-Check 'Administrator reads child of inactive warehouse' GET $second.path 200 $adminToken).data
    Assert-Check ($historical.status -ceq 'ACTIVE' -and $historical.version -eq 0) 'Warehouse deactivation leaves child state intact'
    $null = Invoke-Check 'Create location under inactive parent' POST $aLocations 409 $adminToken @{
        code="$run-BLOCKED";name='Blocked'
    }
    $null = Invoke-Check 'Reactivate location under inactive parent' PATCH "$($first.path)/status" 409 $adminToken @{
        status='ACTIVE';version=2
    }
    $operational = (Invoke-Check 'Read operational warehouse scope' GET "$api/auth/me" 200 $adminToken).data
    Assert-Check ($operational.warehouseScope.warehouseIds -notcontains $a.id) 'Inactive parent excluded from operational scope'
    $null = Invoke-Check 'Location update under inactive parent' PUT $second.path 409 $adminToken @{
        name='Denied metadata';version=0
    }
    $null = Set-Status 'Reactivate parent warehouse' $a.path 'ACTIVE' 1
    $historical = (Invoke-Check 'Read independently inactive child' GET $first.path 200 $adminToken).data
    Assert-Check ($historical.status -ceq 'INACTIVE' -and $historical.version -eq 2) 'Parent reactivation preserves independently inactive child'
    $reactivated = Set-Status 'Reactivate location' $first.path 'ACTIVE' 2
    Assert-Check ($reactivated.id -eq $first.id -and $reactivated.version -eq 3 -and $reactivated.status -ceq 'ACTIVE') 'Location reactivates with same identity'

    $roles = (Invoke-Check 'Read seeded roles' GET "$api/roles" 200 $adminToken).data
    $viewer = @($roles | Where-Object code -CEQ 'VIEWER')
    Assert-Check ($viewer.Count -eq 1) 'Found VIEWER role'
    $username = "$run-viewer".ToLowerInvariant()
    $password = [guid]::NewGuid().ToString('N') + '!Aa0'
    try {
        $user = (Invoke-Check 'Create dedicated viewer' POST "$api/users" 201 $adminToken @{
            username=$username;password=$password;roleIds=@([long]$viewer[0].id);warehouseIds=@();status='ACTIVE'
        }).data
        $viewerId = [long]$user.account.id
        Write-Result "Fixture viewer id=$viewerId"
        $viewerToken = (Invoke-Check 'Viewer login' POST "$api/auth/login" 200 -Body @{
            username=$username;password=$password
        }).data.accessToken
    } finally {
        Remove-Variable password
    }
    $assignment = "$api/users/$viewerId/warehouses"
    $null = Invoke-Check 'Unassigned warehouse location list denied' GET $aLocations 404 $viewerToken
    $null = Invoke-Check 'Assign warehouse A to viewer' PUT $assignment 200 $adminToken @{warehouseIds=@($a.id)}
    $scoped = (Invoke-Check 'Scoped location page' GET $pageUrl 200 $viewerToken).data
    Assert-Check ($scoped.totalElements -eq 2 -and $scoped.content[0].warehouseId -eq $a.id) 'Scoped totals and results exclude other warehouse'
    $null = Invoke-Check 'Viewer reads assigned location' GET $first.path 200 $viewerToken
    $null = Invoke-Check 'Cross-warehouse location listing denied' GET $bLocations 404 $viewerToken
    $null = Invoke-Check 'Cross-warehouse location detail denied' GET $other.path 404 $viewerToken
    $null = Invoke-Check 'Viewer cannot update assigned location' PUT $first.path 403 $viewerToken @{name='Denied';version=3}
    $null = Invoke-Check 'Revoke assignment' PUT $assignment 200 $adminToken @{warehouseIds=@()}
    $null = Invoke-Check 'Same bearer cannot access revoked warehouse locations' GET $first.path 404 $viewerToken
    $passed = $true
} catch {
    $failed = $true
    Write-Result "FAIL Scenario stopped at script line $($_.InvocationInfo.ScriptLineNumber) ($($_.Exception.GetType().Name)). Cleanup follows."
} finally {
    if ($adminToken) {
        if ($viewerId) {
            try {
                $null = Invoke-Check 'Clear fixture assignments' PUT "$api/users/$viewerId/warehouses" 200 $adminToken @{warehouseIds=@()}
            } catch { $failed=$true; Write-Result 'FAIL Assignment cleanup' }
        }
        if ($viewerToken) {
            try {
                $null = Invoke-Check 'Revoke viewer session' POST "$api/auth/logout" 200 $viewerToken
                $null = Invoke-Check 'Revoked viewer bearer rejected' GET "$api/auth/me" 401 $viewerToken
            } catch { $failed=$true; Write-Result 'FAIL Viewer session cleanup' }
        }
        if ($viewerId) {
            try {
                $null = Invoke-Check 'Deactivate fixture viewer' PATCH "$api/users/$viewerId/status" 200 $adminToken @{status='INACTIVE'}
            } catch { $failed=$true; Write-Result 'FAIL Viewer fixture cleanup' }
        }
        foreach ($parent in $parents) {
            try {
                $warehouse = (Invoke-Check 'Read fixture parent for cleanup' GET $parent.path 200 $adminToken).data
                if ($warehouse.code -cne $parent.code) { throw 'Fixture parent identity mismatch' }
                foreach ($child in $children) {
                    if ($child.warehouseId -ne $parent.id) { continue }
                    $location = (Invoke-Check 'Read fixture location for cleanup' GET $child.path 200 $adminToken).data
                    if ($location.code -cne $child.code -or $location.warehouseId -ne $parent.id) {
                        throw 'Fixture location identity mismatch'
                    }
                    if ($location.status -ceq 'ACTIVE') {
                        if ($warehouse.status -ceq 'INACTIVE') {
                            $warehouse = Set-Status 'Restore fixture parent for location cleanup' $parent.path 'ACTIVE' $warehouse.version
                        }
                        $null = Set-Status 'Deactivate fixture location' $child.path 'INACTIVE' $location.version
                    }
                }
                if ($warehouse.status -ceq 'ACTIVE') {
                    $null = Set-Status 'Deactivate fixture warehouse' $parent.path 'INACTIVE' $warehouse.version
                }
            } catch { $failed=$true; Write-Result "FAIL Cleanup for fixture warehouse $($parent.id)" }
        }
        try {
            $null = Invoke-Check 'Revoke administrator session' POST "$api/auth/logout" 200 $adminToken
            $null = Invoke-Check 'Revoked administrator bearer rejected' GET "$api/auth/me" 401 $adminToken
        } catch { $failed=$true; Write-Result 'FAIL Administrator session cleanup' }
    }
    if ($passed) {
        try {
            foreach ($child in $children) {
                $id = $child.id
                $actions = Invoke-DatabaseCheck "SELECT string_agg(action,',' ORDER BY id) FROM audit_logs WHERE entity_type='LOCATION' AND entity_id='$id'"
                $expected = if ($id -eq $first.id) {
                    'LOCATION_CREATED,LOCATION_UPDATED,LOCATION_DEACTIVATED,LOCATION_ACTIVATED,LOCATION_DEACTIVATED'
                } else { 'LOCATION_CREATED,LOCATION_DEACTIVATED' }
                Assert-Check ($actions -ceq $expected) "Location $id committed audit sequence"
                $expectedCount = if ($id -eq $first.id) { '5' } else { '2' }
                $count = Invoke-DatabaseCheck @"
SELECT count(*) FROM audit_logs WHERE entity_type='LOCATION' AND entity_id='$id' AND actor_id=20
  AND after_values->>'warehouseId'='$($child.warehouseId)' AND after_values->>'code'='$($child.code)'
  AND NOT (after_values ?| array['password','accessToken','refreshToken','salePrice','costPrice'])
  AND CASE WHEN action='LOCATION_CREATED' THEN before_values='{}'::jsonb
           ELSE (after_values->>'version')::int=(before_values->>'version')::int+1 END;
"@
                Assert-Check ($count -eq $expectedCount) "Location $id audit actor, owner, version and redaction"
                Assert-Check ((Invoke-DatabaseCheck "SELECT status FROM locations WHERE id=$id AND warehouse_id=$($child.warehouseId)") -eq 'INACTIVE') "Location $id inactive in PostgreSQL"
            }
            foreach ($parent in $parents) {
                Assert-Check ((Invoke-DatabaseCheck "SELECT status FROM warehouses WHERE id=$($parent.id) AND code='$($parent.code)'") -eq 'INACTIVE') "Warehouse $($parent.id) inactive in PostgreSQL"
            }
            Assert-Check ((Invoke-DatabaseCheck "SELECT status FROM users WHERE id=$viewerId") -eq 'INACTIVE') 'Viewer inactive in PostgreSQL'
            Assert-Check ((Invoke-DatabaseCheck "SELECT count(*) FROM user_warehouse_access WHERE user_id=$viewerId") -eq '0') 'No fixture assignments remain'
            Assert-Check ((Invoke-DatabaseCheck "SELECT count(*) FROM refresh_tokens WHERE user_id=$viewerId AND revoked_at IS NULL") -eq '0') 'No fixture viewer sessions remain'
            $afterFingerprint = Invoke-DatabaseCheck "SELECT md5(concat((SELECT string_agg(to_jsonb(w)::text,'|' ORDER BY id) FROM warehouses w WHERE code NOT LIKE '$run-%'),(SELECT string_agg(to_jsonb(l)::text,'|' ORDER BY id) FROM locations l WHERE code NOT LIKE '$run-%')))"
            Assert-Check ($afterFingerprint -ceq $warehouseFingerprint) 'All unrelated warehouse and location records preserved'
        } catch { $failed=$true; Write-Result 'FAIL PostgreSQL audit or cleanup verification' }
    }
    try {
        $health = Invoke-Check 'Final backend health' GET '/actuator/health' 200
        Assert-Check ($health.status -ceq 'UP') 'Backend remains UP'
    } catch { $failed=$true; Write-Result 'FAIL Final backend health' }
    $adminToken = $null
    $viewerToken = $null
    $client.Dispose()
}
if ($failed -or -not $passed) { Write-Result 'RESULT FAIL'; exit 1 }
Write-Result 'RESULT PASS'

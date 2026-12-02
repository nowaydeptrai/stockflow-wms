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

$run = 'W55-' + [guid]::NewGuid().ToString('N').Substring(0,12).ToUpperInvariant()
$backendRoot = (Resolve-Path -LiteralPath (Join-Path $PSScriptRoot '../..')).Path
$logDir = Join-Path $backendRoot 'logs'
New-Item -ItemType Directory -Path $logDir -Force | Out-Null
$log = Join-Path $logDir "task5-live-$run.log"
$api = '/api/v1'
$base = "$api/warehouses"
$adminToken = $null
$parents = [Collections.Generic.List[hashtable]]::new()
$locations = [Collections.Generic.List[hashtable]]::new()
$users = [Collections.Generic.List[hashtable]]::new()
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

function New-FixtureUser([string]$Label,[long]$RoleId) {
    $username = "$run-$Label".ToLowerInvariant()
    $password = [guid]::NewGuid().ToString('N') + '!Aa0'
    try {
        $row = (Invoke-Check "Create $Label fixture" POST "$api/users" 201 $adminToken @{
            username=$username;password=$password;status='ACTIVE';roleIds=@($RoleId);warehouseIds=@()
        }).data
        $fixture = @{id=[long]$row.account.id;label=$Label;token=$null}
        $users.Add($fixture)
        Write-Result "Fixture $Label id=$($fixture.id)"
        $fixture.token = (Invoke-Check "$Label login" POST "$api/auth/login" 200 -Body @{
            username=$username;password=$password
        }).data.accessToken
        return $fixture
    } finally {
        Remove-Variable password
    }
}

function Get-FixtureState([string]$WarehouseIds,[string]$LocationIds,[string]$UserIds) {
    return Invoke-DatabaseCheck @"
SELECT md5(concat(
  (SELECT string_agg(to_jsonb(w)::text,'|' ORDER BY id) FROM warehouses w WHERE id IN ($WarehouseIds)),
  (SELECT string_agg(to_jsonb(l)::text,'|' ORDER BY id) FROM locations l WHERE id IN ($LocationIds)),
  (SELECT string_agg(to_jsonb(a)::text,'|' ORDER BY user_id,warehouse_id) FROM user_warehouse_access a WHERE user_id IN ($UserIds)),
  (SELECT string_agg(to_jsonb(ur)::text,'|' ORDER BY user_id,role_id) FROM user_roles ur WHERE user_id IN ($UserIds)),
  (SELECT count(*) FROM warehouses WHERE code LIKE '$run-%'),
  (SELECT count(*) FROM locations WHERE warehouse_id IN ($WarehouseIds)),
  (SELECT count(*) FROM audit_logs WHERE (entity_type='WAREHOUSE' AND entity_id::text IN ($($WarehouseIds -replace '\d+','''$0''')))
    OR (entity_type='LOCATION' AND entity_id::text IN ($($LocationIds -replace '\d+','''$0''')))
    OR (entity_type='USER_WAREHOUSE_ACCESS' AND split_part(entity_id,':',1) IN ($($UserIds -replace '\d+','''$0'''))))
));
"@
}

function Get-UnrelatedState {
    return Invoke-DatabaseCheck @"
SELECT md5(concat(
   (SELECT string_agg(to_jsonb(w)::text,'|' ORDER BY id) FROM warehouses w WHERE code NOT LIKE '$run-%'),
   (SELECT string_agg(to_jsonb(l)::text,'|' ORDER BY id) FROM locations l WHERE code NOT LIKE '$run-%')
));
"@
}

try {
    Write-Result "Task 5 integrated run $run"
    Write-Result "Sanitized log $log"
    Write-Result ('Backend ' + $client.BaseAddress.AbsoluteUri)
    $health = Invoke-Check 'Health preflight' GET '/actuator/health' 200
    Assert-Check ($health.status -ceq 'UP') 'Loopback backend UP'
    $null = Invoke-Check 'Anonymous warehouse listing denied' GET $base 401
    $null = Invoke-Check 'Invalid bearer rejected' GET "$base/1/locations" 401 'invalid.jwt.token'
    $db = Invoke-DatabaseCheck "SELECT current_database() || ':' || current_setting('port') || ':' || max(version::int) FROM flyway_schema_history WHERE success"
    Assert-Check ($db -ceq 'stockflow:5432:24') 'Persistent PostgreSQL stockflow on 5432 at V24'
    $admin = Invoke-DatabaseCheck @"
SELECT count(*) FROM users u JOIN user_roles ur ON ur.user_id=u.id JOIN roles r ON r.id=ur.role_id
WHERE u.id=20 AND u.username='admin' AND u.status='ACTIVE' AND u.deleted_at IS NULL AND r.code='ADMIN';
"@
    Assert-Check ($admin -eq '1') 'Expected administrator is active'
    $original = Get-UnrelatedState
    $secret = Read-Host 'Password for existing StockFlow administrator admin' -AsSecureString
    if ($null -eq $secret) { throw 'Password prompt cancelled' }
    try {
        $adminToken = (Invoke-Check 'Administrator login' POST "$api/auth/login" 200 -Body @{
            username='admin';password=[pscredential]::new('admin',$secret).GetNetworkCredential().Password
        }).data.accessToken
    } finally {
        $secret.Dispose()
        Remove-Variable secret
    }
    $identity = (Invoke-Check 'Administrator identity' GET "$api/auth/me" 200 $adminToken).data
    Assert-Check ($identity.id -eq 20 -and $identity.username -ceq 'admin' -and $identity.roles -contains 'ADMIN' -and
        $identity.permissions -contains 'LOCATION_MANAGE' -and $identity.permissions -contains 'WAREHOUSE_ACCESS_GLOBAL') 'Expected admin with effective management and global grants'
    foreach ($catalog in @('categories','units','unit-conversions','products','suppliers','customers')) {
        $null=Invoke-Check "Catalog compatibility $catalog" GET "$api/$catalog" 200 $adminToken
    }
    foreach ($suffix in @('A','B')) {
        $warehouse = (Invoke-Check "Create warehouse $suffix" POST $base 201 $adminToken @{
            code=" $($run.ToLowerInvariant())-$suffix ";name="Integration fixture $suffix"
        }).data
        Assert-Check ($warehouse.code -ceq "$run-$suffix" -and $warehouse.version -eq 0) 'Warehouse canonical code and initial version'
        $parent = @{id=[long]$warehouse.id;code="$run-$suffix";path="$base/$($warehouse.id)"}
        $parents.Add($parent)
        Write-Result "Fixture warehouse $suffix id=$($parent.id)"
        $row = (Invoke-Check "Create location in $suffix" POST "$($parent.path)/locations" 201 $adminToken @{
            code=" $($run.ToLowerInvariant())-loc ";name="Integration location $suffix"
        }).data
        Assert-Check ($row.code -ceq "$run-LOC" -and $row.warehouseId -eq $parent.id -and $row.version -eq 0) 'Canonical location with correct owner and initial version'
        $locations.Add(@{id=[long]$row.id;parent=$parent;path="$($parent.path)/locations/$($row.id)"})
        Write-Result "Fixture location $suffix id=$($row.id) owner=$($parent.id)"
    }
    $a=$parents[0]; $b=$parents[1]; $x=$locations[0]; $y=$locations[1]
    $aList="$($a.path)/locations"; $bList="$($b.path)/locations"
    $null=Invoke-Check 'Canonical duplicate warehouse denied' POST $base 409 $adminToken @{code=" $($a.code.ToLowerInvariant()) ";name='Duplicate'}
    $null=Invoke-Check 'Canonical duplicate location denied' POST $aList 409 $adminToken @{code=" $($run.ToLowerInvariant())-loc ";name='Duplicate'}
    $global=(Invoke-Check 'Global active warehouse search and pagination' GET "${base}?search=$run&status=ACTIVE&size=1&sort=code%2Casc" 200 $adminToken).data
    Assert-Check ($global.totalElements -eq 2 -and $global.size -eq 1 -and $global.content[0].id -eq $a.id) 'Global warehouse search, filter, sort and totals'
    $locationPage=(Invoke-Check 'Location search and pagination' GET "${aList}?search=$run&status=ACTIVE&size=1" 200 $adminToken).data
    Assert-Check ($locationPage.totalElements -eq 1 -and $locationPage.content[0].id -eq $x.id) 'Location search and totals confined to owner'
    $roles = (Invoke-Check 'Read system roles' GET "$api/roles" 200 $adminToken).data
    $managerRoles=@($roles | Where-Object code -CEQ 'WAREHOUSE_MANAGER')
    $viewerRoles=@($roles | Where-Object code -CEQ 'VIEWER')
    Assert-Check ($managerRoles.Count -eq 1 -and $viewerRoles.Count -eq 1) 'Warehouse manager and viewer roles exist'
    $manager=New-FixtureUser 'manager' $managerRoles[0].id
    $viewer=New-FixtureUser 'viewer' $viewerRoles[0].id
    $m=$manager.token; $v=$viewer.token
    $mAssignment="$api/users/$($manager.id)/warehouses"
    $vAssignment="$api/users/$($viewer.id)/warehouses"
    $query="${base}?search=$run&size=1&sort=code%2Cdesc&status=ALL"
    Assert-Check ((Invoke-Check 'Unassigned manager list' GET $query 200 $m).data.totalElements -eq 0) 'Unassigned manager sees no metadata'
    $null=Invoke-Check 'Unassigned manager location list denied' GET $aList 404 $m
    $null=Invoke-Check 'Assign only warehouse A to manager' PUT $mAssignment 200 $adminToken @{warehouseIds=@($a.id)}
    $null=Invoke-Check 'Assign only warehouse A to viewer' PUT $vAssignment 200 $adminToken @{warehouseIds=@($a.id)}
    $wareIds="$($a.id),$($b.id)"; $locIds="$($x.id),$($y.id)"; $userIds="$($manager.id),$($viewer.id)"
    $before=Get-FixtureState $wareIds $locIds $userIds
    $edit=@{name='Denied edit';version=0}
    $status=@{status='INACTIVE';version=0}
    $createLocation=@{code="$run-DENIED";name='Denied'}
    $createWarehouse=@{code="$run-DENIED";name='Denied'}
    foreach ($token in @($m,$v)) {
        $page=(Invoke-Check 'Scoped warehouse page' GET $query 200 $token).data
        $empty=(Invoke-Check 'Scoped empty second page' GET "$query&page=1" 200 $token).data
        Assert-Check ($page.totalElements -eq 1 -and $page.content[0].id -eq $a.id -and
            $empty.totalElements -eq 1 -and $empty.content.Count -eq 0) 'Scoped totals and stable empty page'
        Assert-Check ((Invoke-Check 'Search for inaccessible warehouse' GET "${base}?search=$run-B" 200 $token).data.totalElements -eq 0) 'Inaccessible warehouse contributes no records'
        $null=Invoke-Check 'Read assigned warehouse' GET $a.path 200 $token
        $null=Invoke-Check 'Unassigned warehouse detail denied' GET $b.path 404 $token
        $page=(Invoke-Check 'Scoped location list' GET "${aList}?status=ALL&size=1" 200 $token).data
        Assert-Check ($page.totalElements -eq 1 -and $page.content[0].id -eq $x.id) 'Location page is isolated'
        $null=Invoke-Check 'Read assigned location' GET $x.path 200 $token
        $null=Invoke-Check 'Unassigned location list denied' GET $bList 404 $token
        $null=Invoke-Check 'Unassigned location detail denied' GET $y.path 404 $token
        $null=Invoke-Check 'Warehouse creation denied' POST $base 403 $token $createWarehouse
        $null=Invoke-Check 'Warehouse status denied' PATCH "$($a.path)/status" 403 $token $status
        $null=Invoke-Check 'Assignment administration denied' PUT $mAssignment 403 $token @{warehouseIds=@($b.id)}
        $null=Invoke-Check 'Permission administration denied' GET "$api/permissions" 403 $token
        $null=Invoke-Check 'Role administration denied' PUT "$api/roles/$($managerRoles[0].id)/permissions" 403 $token @{permissionIds=@()}
    }
    $null=Invoke-Check 'Read-only warehouse edit denied' PUT $a.path 403 $v $edit
    $null=Invoke-Check 'Read-only location creation denied' POST $aList 403 $v $createLocation
    $null=Invoke-Check 'Read-only location edit denied' PUT $x.path 403 $v $edit
    $null=Invoke-Check 'Read-only location status denied' PATCH "$($x.path)/status" 403 $v $status
    $null=Invoke-Check 'Cross-warehouse metadata update denied' PUT $b.path 404 $m $edit
    $null=Invoke-Check 'Cross-warehouse location creation denied' POST $bList 404 $m $createLocation
    $null=Invoke-Check 'Cross-warehouse location update denied' PUT $y.path 404 $m $edit
    $null=Invoke-Check 'Cross-warehouse location status denied' PATCH "$($y.path)/status" 404 $m $status
    $wrong="$aList/$($y.id)"
    foreach ($token in @($m,$adminToken)) {
        $null=Invoke-Check 'Wrong nested owner on read' GET $wrong 404 $token
        $null=Invoke-Check 'Wrong nested owner on edit' PUT $wrong 404 $token $edit
        $null=Invoke-Check 'Wrong nested owner on status' PATCH "$wrong/status" 404 $token $status
    }
    $null=Invoke-Check 'Reject owner overposting' PUT $x.path 400 $adminToken @{name='Denied';version=0;warehouseId=$b.id}
    $null=Invoke-Check 'Reject audit actor overposting' PUT $a.path 400 $adminToken @{name='Denied';version=0;createdBy=$manager.id}
    Assert-Check ((Get-FixtureState $wareIds $locIds $userIds) -ceq $before) 'Denied operations preserve business rows, roles, assignments and success audit counts'

    $null=Invoke-Check 'Manager can edit assigned warehouse' PUT $a.path 200 $m @{name='Scoped warehouse edit';version=0}
    $null=Invoke-Check 'Manager can edit assigned location' PUT $x.path 200 $m @{name='Scoped location edit';version=0}
    $null=Invoke-Check 'Reject stale warehouse write' PUT $a.path 409 $adminToken @{name='Stale';version=0}
    $null=Invoke-Check 'Reject stale location write' PUT $x.path 409 $adminToken @{name='Stale';version=0}
    $null=Set-Status 'Independently deactivate location' $x.path 'INACTIVE' 1
    $null=Set-Status 'Deactivate warehouse for dormant assignment' $a.path 'INACTIVE' 1
    $null=Invoke-Check 'Global administrator reads inactive warehouse' GET $a.path 200 $adminToken
    $child=(Invoke-Check 'Global administrator reads child under inactive warehouse' GET $x.path 200 $adminToken).data
    Assert-Check ($child.status -ceq 'INACTIVE' -and $child.version -eq 2) 'Parent deactivation preserves independent location state'
    $null=Invoke-Check 'Reject activation below inactive parent' PATCH "$($x.path)/status" 409 $adminToken @{status='ACTIVE';version=2}
    $null=Invoke-Check 'Reject stale warehouse status mutation' PATCH "$($a.path)/status" 409 $adminToken @{status='ACTIVE';version=1}
    $null=Invoke-Check 'Global administrator cannot create location under inactive warehouse' POST $aList 409 $adminToken $createLocation
    $null=Invoke-Check 'Existing scoped bearer cannot read inactive parent location' GET $x.path 404 $m
    $adminScope=(Invoke-Check 'Read operational global scope' GET "$api/auth/me" 200 $adminToken).data
    Assert-Check ($adminScope.warehouseScope.warehouseIds -notcontains $a.id) 'Global operational scope still excludes inactive warehouse'
    $dormant=(Invoke-Check 'Read dormant assignment' GET $mAssignment 200 $adminToken).data
    Assert-Check (@($dormant).Count -eq 1 -and @($dormant)[0].warehouseId -eq $a.id) 'Dormant assignment persisted'
    $null=Set-Status 'Reactivate warehouse with dormant assignment' $a.path 'ACTIVE' 2
    $child=(Invoke-Check 'Existing bearer regains retained scope' GET $x.path 200 $m).data
    Assert-Check ($child.status -ceq 'INACTIVE' -and $child.version -eq 2) 'Parent reactivation preserves independent location state'
    $null=Set-Status 'Reactivate location' $x.path 'ACTIVE' 2
    $null=Set-Status 'Deactivate warehouse before revocation' $a.path 'INACTIVE' 3
    $null=Invoke-Check 'Revoke dormant manager assignment' PUT $mAssignment 200 $adminToken @{warehouseIds=@()}
    $null=Invoke-Check 'Revoke dormant viewer assignment' PUT $vAssignment 200 $adminToken @{warehouseIds=@()}
    $null=Set-Status 'Reactivate warehouse after revocation' $a.path 'ACTIVE' 4
    $before=Get-FixtureState $wareIds $locIds $userIds
    Assert-Check ((Invoke-Check 'Manager scope after revocation' GET $query 200 $m).data.totalElements -eq 0) 'Revoked assignment contributes no totals'
    $null=Invoke-Check 'Same bearer loses warehouse detail' GET $a.path 404 $m
    $null=Invoke-Check 'Same bearer loses location detail' GET $x.path 404 $m
    $null=Invoke-Check 'Same bearer loses warehouse edit' PUT $a.path 404 $m $edit
    $null=Invoke-Check 'Same bearer loses location edit' PUT $x.path 404 $m $edit
    $null=Invoke-Check 'Administrator keeps unrelated warehouse access' GET $b.path 200 $adminToken
    Assert-Check ((Get-FixtureState $wareIds $locIds $userIds) -ceq $before) 'Revoked writes preserve database state and audit counts'
    $null=Invoke-Check 'Restore manager assignment for role revocation' PUT $mAssignment 200 $adminToken @{warehouseIds=@($a.id)}
    $null=Invoke-Check 'Remove manager role' PUT "$api/users/$($manager.id)/roles" 200 $adminToken @{roleIds=@()}
    $null=Invoke-Check 'Same bearer loses warehouse read after role removal' GET $a.path 403 $m
    $null=Invoke-Check 'Same bearer loses location management after role removal' PUT $x.path 403 $m $edit
    $passed=$true
} catch {
    $failed=$true
    Write-Result "FAIL Scenario stopped at script line $($_.InvocationInfo.ScriptLineNumber) ($($_.Exception.GetType().Name)). Cleanup follows."
} finally {
    if ($adminToken) {
        foreach ($user in $users) {
            try {
                $null=Invoke-Check 'Clear fixture assignments' PUT "$api/users/$($user.id)/warehouses" 200 $adminToken @{warehouseIds=@()}
            } catch { $failed=$true; Write-Result "FAIL Assignment cleanup for $($user.label)" }
            if ($user.token) {
                try {
                    $null=Invoke-Check 'Revoke fixture session' POST "$api/auth/logout" 200 $user.token
                    $null=Invoke-Check 'Revoked fixture bearer rejected' GET "$api/auth/me" 401 $user.token
                } catch { $failed=$true; Write-Result "FAIL Session cleanup for $($user.label)" }
                $user.token=$null
            }
            try {
                $null=Invoke-Check 'Deactivate fixture user' PATCH "$api/users/$($user.id)/status" 200 $adminToken @{status='INACTIVE'}
            } catch { $failed=$true; Write-Result "FAIL Account cleanup for $($user.label)" }
        }
        foreach ($parent in $parents) {
            try {
                $warehouse=(Invoke-Check 'Read fixture warehouse for cleanup' GET $parent.path 200 $adminToken).data
                if ($warehouse.code -cne $parent.code) { throw 'Fixture warehouse mismatch' }
                foreach ($child in $locations) {
                    if ($child.parent.id -ne $parent.id) { continue }
                    $location=(Invoke-Check 'Read fixture location for cleanup' GET $child.path 200 $adminToken).data
                    if ($location.warehouseId -ne $parent.id -or $location.code -cne "$run-LOC") { throw 'Fixture location mismatch' }
                    if ($location.status -ceq 'ACTIVE') {
                        if ($warehouse.status -ceq 'INACTIVE') {
                            $warehouse=Set-Status 'Restore fixture warehouse for cleanup' $parent.path 'ACTIVE' $warehouse.version
                        }
                        $null=Set-Status 'Deactivate fixture location' $child.path 'INACTIVE' $location.version
                    }
                }
                if ($warehouse.status -ceq 'ACTIVE') {
                    $null=Set-Status 'Deactivate fixture warehouse' $parent.path 'INACTIVE' $warehouse.version
                }
            } catch { $failed=$true; Write-Result "FAIL Warehouse/location cleanup for $($parent.id)" }
        }
        try {
            $null=Invoke-Check 'Revoke administrator verification session' POST "$api/auth/logout" 200 $adminToken
            $null=Invoke-Check 'Revoked administrator bearer rejected' GET "$api/auth/me" 401 $adminToken
        } catch { $failed=$true; Write-Result 'FAIL Administrator session cleanup' }
    }
    if ($passed) {
        try {
            $warehouseAudit=Invoke-DatabaseCheck "SELECT count(*) FROM audit_logs WHERE entity_type='WAREHOUSE' AND entity_id::text IN ('$($a.id)','$($b.id)') AND actor_id IN (20,$($manager.id))"
            $locationAudit=Invoke-DatabaseCheck "SELECT count(*) FROM audit_logs WHERE entity_type='LOCATION' AND entity_id::text IN ('$($x.id)','$($y.id)') AND actor_id IN (20,$($manager.id))"
            $scopedAudit=Invoke-DatabaseCheck @"
SELECT count(*) FROM audit_logs WHERE actor_id=$($manager.id) AND (
  (entity_type='WAREHOUSE' AND entity_id='$($a.id)' AND action='WAREHOUSE_UPDATED') OR
  (entity_type='LOCATION' AND entity_id='$($x.id)' AND action='LOCATION_UPDATED' AND after_values->>'warehouseId'='$($a.id)')
);
"@
            $assignmentAudit=Invoke-DatabaseCheck @"
SELECT count(*) FROM audit_logs WHERE entity_type='USER_WAREHOUSE_ACCESS' AND actor_id=20
 AND entity_id IN ('$($manager.id):$($a.id)','$($viewer.id):$($a.id)')
 AND action IN ('AUTH_WAREHOUSE_ACCESS_ASSIGNED','AUTH_WAREHOUSE_ACCESS_REMOVED');
"@
            Write-Result "Audit counts warehouse=$warehouseAudit location=$locationAudit assignment=$assignmentAudit scoped=$scopedAudit"
            Assert-Check ($warehouseAudit -eq '9' -and $locationAudit -eq '7' -and $scopedAudit -eq '2' -and $assignmentAudit -eq '6') 'Committed warehouse, location and assignment audits match expected actors and owners'
            $state=Invoke-DatabaseCheck @"
SELECT ((SELECT count(*) FROM warehouses WHERE id IN ($wareIds) AND status='INACTIVE')=2
  AND (SELECT count(*) FROM locations WHERE id IN ($locIds) AND status='INACTIVE')=2
  AND (SELECT count(*) FROM users WHERE id IN ($userIds) AND status='INACTIVE')=2
  AND NOT EXISTS (SELECT 1 FROM user_warehouse_access WHERE user_id IN ($userIds))
  AND NOT EXISTS (SELECT 1 FROM refresh_tokens WHERE user_id IN ($userIds) AND revoked_at IS NULL));
"@
            Assert-Check ($state -eq 't') 'Fixture records inactive, with no assignments or fixture user sessions'
            Assert-Check ((Get-UnrelatedState) -ceq $original) 'All preexisting warehouse and location records preserved'
        } catch { $failed=$true; Write-Result 'FAIL PostgreSQL audit, fixture or preservation assertion' }
    }
    try {
        $health=Invoke-Check 'Final health' GET '/actuator/health' 200
        Assert-Check ($health.status -ceq 'UP') 'Backend remains UP'
    } catch { $failed=$true; Write-Result 'FAIL Final backend health' }
    $adminToken=$null
    $client.Dispose()
}
if ($failed -or -not $passed) { Write-Result 'RESULT FAIL'; exit 1 }
Write-Result 'RESULT PASS'
exit 0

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

$run = 'T4-' + [guid]::NewGuid().ToString('N').Substring(0,12).ToUpperInvariant()
$barcode = "000$run/A+%?#,"
$values = @{
    run=$run; admin_username='admin'; viewer_password=([guid]::NewGuid().ToString('N')+'!Aa0')
    barcode_value=$barcode; barcode_query=[uri]::EscapeDataString($barcode)
    barcode_lower_query=[uri]::EscapeDataString($barcode.ToLowerInvariant())
}
$backendRoot = (Resolve-Path -LiteralPath (Join-Path $PSScriptRoot '../..')).Path
$logDirectory = Join-Path $backendRoot 'logs'
New-Item -ItemType Directory -Path $logDirectory -Force | Out-Null
$log = Join-Path $logDirectory "task4-live-$run.log"
$failed = $false
$completed = $false
$adminRevoked = $false
$viewerRevoked = $false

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

function Set-Inactive([string]$Label, [string]$Path, $Current) {
    if ($Current.status -eq 'ACTIVE') {
        $null = Invoke-Check $Label PATCH "$Path/status" 200 $adminToken @{
            status = 'INACTIVE'; version = $Current.version
        }
    }
}

function Invoke-DatabaseCheck([string]$Sql) {
    # Read-only assertions use the fixed local development Docker service.
    $rows = & docker.exe exec stockflow-db psql -X -qAt -v ON_ERROR_STOP=1 -U stockflow -d stockflow -c $Sql 2>$null
    if ($LASTEXITCODE -ne 0) { throw 'PostgreSQL read-only verification failed' }
    return ($rows -join ',')
}

function Read-Property($Object,[string]$Path) {
    $value = $Object
    foreach ($key in $Path.Split('.')) {
        if ($null -eq $value) { return $null }
        if ($key -match '^\d+$') {
            if ($value.Count -le [int]$key) { return $null }
            $value = $value[[int]$key]
        } else {
            $property = $value.PSObject.Properties[$key]
            if ($null -eq $property) { return $null }
            $value = $property.Value
        }
    }
    return ,$value
}

function Expand-Fixture([string]$Template,[switch]$Json) {
    $mode = $Json.IsPresent
    return [regex]::Replace($Template,'\{\{(\w+)\}\}',[Text.RegularExpressions.MatchEvaluator]{
        param($match)
        $key = $match.Groups[1].Value
        if (-not $values.ContainsKey($key)) { throw 'Unresolved fixture variable' }
        $value = [string]$values[$key]
        if ($mode) {
            $encoded = ConvertTo-Json -InputObject $value -Compress
            return $encoded.Substring(1,$encoded.Length-2)
        }
        return $value
    })
}

function Get-Expected($Value) {
    if ($Value -is [string]) {
        if ($Value -match '^@@(\w+)@@$') { return [long]$values[$Matches[1]] }
        return Expand-Fixture $Value
    }
    return $Value
}

function Set-Captures($Object,$Rules) {
    if ($null -eq $Rules) { return }
    foreach ($entry in $Rules.PSObject.Properties) {
        $value = Read-Property $Object $entry.Value
        if ($null -eq $value) { throw 'Expected response field missing' }
        $values[$entry.Name]=$value
    }
}

function Assert-Fields($Object,$Rules,[string]$Label) {
    if ($null -eq $Rules) { return }
    foreach ($entry in $Rules.PSObject.Properties) {
        $actual = Read-Property $Object $entry.Name
        $expected = Get-Expected $entry.Value
        Assert-Check ($actual -ceq $expected) "$Label $($entry.Name)"
    }
}

function Assert-Absence($Object,[string]$Path,[string]$Label) {
    $segments = $Path.Split('.')
    $parent = Read-Property $Object ($segments[0..($segments.Length-2)] -join '.')
    Assert-Check ($null -ne $parent -and $null -eq $parent.PSObject.Properties[$segments[-1]]) "$Label omits $Path"
}

try {
    Write-Result "Task 4 catalog run $run"
    $health = Invoke-Check 'Local health preflight' GET '/actuator/health' 200
    Assert-Check ($health.status -ceq 'UP') 'Development backend UP'
    Assert-Check ((Invoke-DatabaseCheck "SELECT current_database()") -eq 'stockflow') 'Development database reachable'
    Assert-Check ((Invoke-DatabaseCheck "SELECT count(*) FROM flyway_schema_history WHERE version='22' AND success") -eq '1') 'Development database has V22'
    $admins = Invoke-DatabaseCheck @"
SELECT count(*) FROM users u JOIN user_roles ur ON ur.user_id=u.id JOIN roles r ON r.id=ur.role_id
WHERE u.id=20 AND u.username='admin' AND u.status='ACTIVE' AND u.deleted_at IS NULL AND r.code='ADMIN';
"@
    Assert-Check ($admins -eq '1') 'Local admin 20 active before authentication'
    $null = Invoke-Check 'Local API requires authentication' GET '/api/v1/suppliers' 401
    $collectionPath = Join-Path $backendRoot 'postman/StockFlow-Task4.postman_collection.json'
    $collection = Get-Content -LiteralPath $collectionPath -Raw | ConvertFrom-Json
    $password = Read-Host 'Password for local StockFlow administrator admin' -AsSecureString
    if ($null -eq $password) { throw 'Administrator prompt cancelled' }
    try {
        $login = Invoke-Check 'Login with existing administrator' POST '/api/v1/auth/login' 200 -Body @{
            username='admin'; password=[pscredential]::new('admin',$password).GetNetworkCredential().Password
        }
        $values.admin_token = $login.data.accessToken
        Assert-Check ($login.data.user.id -eq 20) 'Login resolves administrator 20'
        Remove-Variable login
    } finally {
        $password.Dispose()
        Remove-Variable password
    }
    foreach ($group in $collection.item) {
        foreach ($step in $group.item) {
            if ($step.name -ceq 'Administrator login') { continue }
            $specLine = ($step.event | Where-Object listen -eq 'test').script.exec[0]
            if ($specLine -notmatch '^const spec=(\{.*\});$') { throw 'Missing request assertions' }
            $spec = ConvertFrom-Json -InputObject $Matches[1]
            $url = $step.request.url
            if (-not $url.StartsWith('{{base_url}}/')) { throw 'Invalid loopback request template' }
            $path = Expand-Fixture $url.Substring('{{base_url}}'.Length)
            $header = @($step.request.header | Where-Object key -eq 'Authorization')
            $token = if ($header.Count) { (Expand-Fixture $header[0].value).Substring(7) } else { '' }
            $body = if ($step.request.PSObject.Properties['body']) {
                ConvertFrom-Json -InputObject (Expand-Fixture $step.request.body.raw -Json)
            } else { $null }
            $result = Invoke-Check $step.name $step.request.method $path $spec.expect $token $body
            if ($step.name -ceq 'Revoke administrator session') { $adminRevoked=$true }
            if ($step.name -ceq 'Revoke viewer session') { $viewerRevoked=$true }
            if ($spec.expect -ge 300) { continue }
            Set-Captures $result $spec.capture
            if ($step.request.method -ceq 'POST') {
                foreach ($capture in $spec.capture.PSObject.Properties) {
                    if ($capture.Value -in @('data.id','data.account.id')) {
                        Write-Result "Fixture $($capture.Name) id=$($values[$capture.Name])"
                    }
                }
            }
            Assert-Fields $result $spec.checks $step.name
            foreach ($missing in $spec.missing) { Assert-Absence $result $missing $step.name }
            if ($spec.find) {
                $expected = Get-Expected $spec.find.value
                $matches = @( (Read-Property $result $spec.find.path) | Where-Object {
                    (Read-Property $_ $spec.find.field) -ceq $expected
                })
                Assert-Check ($matches.Count -eq 1) "$($step.name) returned expected fixture"
                $rule = $spec.find
                if ($rule.PSObject.Properties['checks']) { Assert-Fields $matches[0] $rule.checks $step.name }
                if ($rule.PSObject.Properties['capture']) { Set-Captures $matches[0] $rule.capture }
            }
            if ($step.name -ceq 'Administrator identity') {
                $dbGrants = Invoke-DatabaseCheck @"
SELECT DISTINCT p.code FROM permissions p JOIN role_permissions rp ON rp.permission_id=p.id
JOIN user_roles ur ON ur.role_id=rp.role_id WHERE ur.user_id=20 ORDER BY code;
"@
                [string[]]$httpGrantList=$values.admin_permissions
                [string[]]$dbGrantList=$dbGrants.Split(',')
                [Array]::Sort($httpGrantList,[StringComparer]::Ordinal)
                [Array]::Sort($dbGrantList,[StringComparer]::Ordinal)
                Assert-Check (($httpGrantList -join ',') -ceq ($dbGrantList -join ',')) 'Administrator effective grants match PostgreSQL'
            }
        }
    }
    $completed = $true
} catch {
    $failed = $true
    Write-Result "FAIL Scenario stopped at script line $($_.InvocationInfo.ScriptLineNumber) ($($_.Exception.GetType().Name)). Cleanup fallback follows."
} finally {
    if ($values.ContainsKey('admin_token') -and -not $adminRevoked) {
        $admin = $values.admin_token
        if ($values.ContainsKey('viewer_token') -and -not $viewerRevoked) {
            try {
                $null = Invoke-Check 'Revoke viewer in fallback' POST '/api/v1/auth/logout' 200 $values.viewer_token
                $null = Invoke-Check 'Confirm fallback viewer revocation' GET '/api/v1/auth/me' 401 $values.viewer_token
            } catch { $failed=$true; Write-Result 'FAIL Fallback viewer logout' }
        }
        if ($values.ContainsKey('viewer')) {
            try {
                $null = Invoke-Check 'Deactivate viewer in fallback' PATCH "/api/v1/users/$($values.viewer)/status" 200 $admin @{status='INACTIVE'}
            } catch { $failed=$true; Write-Result 'FAIL Fallback viewer deactivation' }
        }
        if ($values.ContainsKey('product')) {
            try {
                $path = "/api/v1/products/$($values.product)/barcodes"
                $list = (Invoke-Check 'Read fixture barcode versions' GET $path 200 $admin).data
                foreach ($row in $list.content) {
                    if ($row.barcode -ceq $barcode -or $row.barcode -ceq "000$run-B") {
                        $adminToken = $admin
                        Set-Inactive 'Retire fixture barcode in fallback' "$path/$($row.id)" $row
                    }
                }
            } catch { $failed=$true; Write-Result 'FAIL Fallback barcode cleanup' }
        }
        $adminToken = $admin
        foreach ($item in @(
            @('conversion','unit-conversions'),@('product','products'),@('other','products'),
            @('child','categories'),@('root','categories'),@('pack','units'),@('base','units'),
            @('supplier','suppliers'),@('customer','customers')
        )) {
            if ($values.ContainsKey($item[0])) {
                try {
                    $path = "/api/v1/$($item[1])/$($values[$item[0]])"
                    $current = (Invoke-Check 'Read fixture for fallback cleanup' GET $path 200 $admin).data
                    Set-Inactive "Deactivate $($item[0]) in fallback" $path $current
                } catch { $failed=$true; Write-Result "FAIL Fallback cleanup of $($item[0])" }
            }
        }
        try {
            $null = Invoke-Check 'Revoke administrator in fallback' POST '/api/v1/auth/logout' 200 $admin
            $null = Invoke-Check 'Confirm fallback administrator revocation' GET '/api/v1/auth/me' 401 $admin
        } catch { $failed=$true; Write-Result 'FAIL Fallback administrator logout' }
    }
    if ($completed) {
        try {
            foreach ($entry in @(
                @('categories','CATEGORY','root'),@('categories','CATEGORY','child'),@('units','UNIT','base'),
                @('units','UNIT','pack'),@('products','PRODUCT','product'),@('products','PRODUCT','other'),
                @('unit_conversions','UNIT_CONVERSION','conversion'),@('product_barcodes','PRODUCT_BARCODE','barcode1'),
                @('product_barcodes','PRODUCT_BARCODE','barcode2'),@('suppliers','SUPPLIER','supplier'),
                @('customers','CUSTOMER','customer')
            )) {
                $id=[long]$values[$entry[2]]
                $state=Invoke-DatabaseCheck "SELECT status FROM $($entry[0]) WHERE id=$id"
                Assert-Check ($state -ceq 'INACTIVE') "$($entry[2]) inactive in PostgreSQL"
                $audit=Invoke-DatabaseCheck @"
SELECT count(*) FROM audit_logs WHERE entity_id='$id' AND entity_type='$($entry[1])' AND actor_id=20
 AND (action LIKE '%CREATED' OR action='BARCODE_REGISTERED')
 AND NOT (coalesce(after_values,'{}'::jsonb) ?| array['costPrice','salePrice','email','phone','address','password','accessToken','refreshToken']);
"@
                Assert-Check ($audit -eq '1') "$($entry[2]) has exactly one redacted creation audit for actor 20"
            }
            $viewer=[long]$values.viewer
            Assert-Check ((Invoke-DatabaseCheck "SELECT count(*) FROM users WHERE id=$viewer AND status='INACTIVE'") -eq '1') 'Viewer inactive in PostgreSQL'
            Assert-Check ((Invoke-DatabaseCheck "SELECT count(*) FROM refresh_tokens WHERE user_id=$viewer AND revoked_at IS NULL") -eq '0') 'Viewer has no active sessions in PostgreSQL'
        } catch { $failed=$true; Write-Result 'FAIL PostgreSQL audit or cleanup checks' }
    }
    $values.Clear()
    $client.Dispose()
}
if ($failed -or -not $completed) { Write-Result 'RESULT FAIL'; exit 1 }
Write-Result 'RESULT PASS'

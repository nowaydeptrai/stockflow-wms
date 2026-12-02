param([switch]$PreflightOnly, [ValidateSet('63','64','65','66','67','68')][string]$Phase = '63')

$ErrorActionPreference = 'Stop'
$ProgressPreference = 'SilentlyContinue'
$base = 'http://127.0.0.1:8080'
$api = '/api/v1/inventory'
$backend = (Resolve-Path (Join-Path $PSScriptRoot '../..')).Path
$run = "P$Phase-" + [guid]::NewGuid().ToString('N').Substring(0, 12).ToUpperInvariant()
$log = Join-Path $backend "logs/task6-phase$Phase-$run.log"
$migration = if ($Phase -eq '63') { 26 } else { 27 }
$tableCount = if ($Phase -eq '63') { 38 } else { 39 }
$inventoryTables = @('batches','stock_balances','stock_movements','stock_reservations',
                     'inventory_valuations','stock_posting_evidence','inventory_valuation_currency')
if ($Phase -ne '63') { $inventoryTables += 'stock_reservation_operations' }
$token = $null
$state = $null
$family = $null
$result = 0
$step = 'Preflight'

function Record([string]$message) {
    Add-Content -LiteralPath $log -Encoding UTF8 -Value $message
    Write-Host $message
}

function Require([bool]$passed, [string]$message) {
    if (-not $passed) { throw 'Verification assertion failed' }
    Record "PASS $message"
}

function Db([string]$sql) {
    $value = & docker.exe exec stockflow-db psql -X -qAt -v ON_ERROR_STOP=1 -U stockflow -d stockflow -c $sql 2>$null
    if ($LASTEXITCODE -ne 0) { throw 'PostgreSQL verification failed' }
    $value
}

function Check([string]$label, [string]$path, [int]$expected, [bool]$authenticated = $false,
               [string]$method = 'GET', [string]$body = '') {
    $script:step = $label
    $params = @{ Uri = $base + $path; Method = $method; TimeoutSec = 12; MaximumRedirection = 0; UseBasicParsing = $true }
    if ($authenticated) { $params.Headers = @{ Authorization = "Bearer $token" } }
    if ($body) { $params.ContentType = 'application/json'; $params.Body = $body }
    try {
        $response = Invoke-WebRequest @params
        $status = [int]$response.StatusCode
    } catch {
        if (-not $_.Exception.Response) { throw }
        $status = [int]$_.Exception.Response.StatusCode
    }
    Require ($status -eq $expected) "$label HTTP $expected"
    if ($status -lt 400 -and $response.Content) {
        $content = $response.Content
        if ($content -is [byte[]]) { $content = [Text.Encoding]::UTF8.GetString($content) }
        $content | ConvertFrom-Json
    }
}

function InventoryState {
    foreach ($table in $inventoryTables) {
        Db "SELECT '$table',count(*),md5(coalesce(string_agg(row_hash,'' ORDER BY row_hash),'')) FROM (SELECT md5(to_jsonb(t)::text) AS row_hash FROM $table t) s"
    }
}

function CheckFields($row, [string[]]$fields, [string]$label) {
    $script:step = "$label field allowlist"
    Require ((@($row.PSObject.Properties.Name | Sort-Object) -join '|') -ceq
             (@($fields | Sort-Object) -join '|')) "$label field allowlist"
}

Record "Phase 6.$($Phase.Substring(1)) run $run"
Record "Sanitized log $log"
try {
    Require ((Check 'Initial loopback health' '/actuator/health' 200).status -eq 'UP') 'Initial backend UP'
    $null = Check 'Anonymous inventory access' "$api/balances" 401
    if ($Phase -in @('66','67','68')) {
        $null = Check 'Anonymous valuation access' "$api/valuations" 401
    }
    $step = 'PostgreSQL identity and schema'
    $binding = @(& docker.exe port stockflow-db 5432/tcp 2>$null)
    Require ($LASTEXITCODE -eq 0 -and @($binding -match ':5432$').Count -gt 0) 'Persistent PostgreSQL host port 5432'
    Require ((Db "SELECT current_database(),current_setting('port'),count(*),max(version::int),bool_and(success) FROM flyway_schema_history") -ceq
             "stockflow|5432|$migration|$migration|t") "Persistent stockflow V$migration with $migration successful migrations"
    Require ((Db "SELECT (SELECT count(*) FROM information_schema.tables WHERE table_schema='public' AND table_type='BASE TABLE' AND table_name<>'flyway_schema_history'),(SELECT count(*) FROM roles),(SELECT count(*) FROM permissions)") -ceq
             "$tableCount|6|67") "$tableCount application tables, six roles and 67 permissions"
    Require ((Db "SELECT count(*) FROM users u JOIN user_roles ur ON ur.user_id=u.id JOIN roles r ON r.id=ur.role_id WHERE u.id=20 AND u.username='admin' AND u.status='ACTIVE' AND u.deleted_at IS NULL AND r.code='ADMIN'") -ceq
             '1') 'Expected administrator ID 20'
    $state = @(InventoryState)
    Require ($state.Count -eq $inventoryTables.Count) "Captured $($inventoryTables.Count) inventory table fingerprints"
    foreach ($entry in $state) { $parts = $entry -split '\|'; Record "Rows $($parts[0]) $($parts[1])" }
    if (-not $PreflightOnly) {
        $step = 'Masked administrator sign-in'
        $secret = Read-Host 'Password for existing StockFlow administrator admin' -AsSecureString
        if (-not $secret -or -not $secret.Length) { throw 'Masked prompt cancelled' }
        try {
            $token = (Check 'Administrator login' '/api/v1/auth/login' 200 $false 'POST' (
                @{ username = 'admin'; password = [pscredential]::new('admin', $secret).GetNetworkCredential().Password } |
                    ConvertTo-Json -Compress)).data.accessToken
        } finally { $secret.Dispose(); Remove-Variable secret }
        $step = 'Verification session identity'
        $claims = $token.Split('.')[1].Replace('-', '+').Replace('_', '/')
        $claims = $claims.PadRight(($claims.Length + 3) -band (-bnot 3), '=')
        $family = [guid]([Text.Encoding]::UTF8.GetString([Convert]::FromBase64String($claims)) | ConvertFrom-Json).sid
        $me = (Check 'Administrator identity' '/api/v1/auth/me' 200 $true).data
        Require ($me.id -eq 20 -and $me.username -ceq 'admin' -and $me.roles -contains 'ADMIN') 'Existing administrator admin ID 20'
        Require (@('INVENTORY_READ','BATCH_READ','WAREHOUSE_ACCESS_GLOBAL','INVENTORY_COST_READ' |
            Where-Object { $me.permissions -notcontains $_ }).Count -eq 0) 'Effective inventory, batch, financial and warehouse grants'
        $product = Db 'SELECT min(id) FROM products WHERE deleted_at IS NULL'
        $inactive = Db "SELECT min(id) FROM warehouses WHERE status='INACTIVE' AND deleted_at IS NULL"
        $balanceFields = @('id','productId','baseUnitId','warehouseId','locationId','batchId','physicalQuantity','reservedQuantity','availableQuantity')
        $batchFields = @('id','productId','batchNumber','manufacturedOn','expiresOn')
        $availabilityFields = @('productId','baseUnitId','warehouseId','physicalQuantity','reservedQuantity','availableQuantity')
        $balances = (Check 'Authenticated balances' "$api/balances" 200 $true).data
        $batches = (Check 'Authenticated batches' "$api/batches" 200 $true).data
        $availability = (Check 'Authenticated availability' "$api/availability?productId=$product" 200 $true).data
        foreach ($item in @(
            @{ Label = 'balance'; Route = 'balances'; Page = $balances; Fields = $balanceFields },
            @{ Label = 'batch'; Route = 'batches'; Page = $batches; Fields = $batchFields },
            @{ Label = 'availability'; Page = $availability; Fields = $availabilityFields }
        )) {
            CheckFields $item.Page @('content','page','size','totalElements','totalPages') "$($item.Label) page"
            foreach ($row in $item.Page.content) { CheckFields $row $item.Fields "$($item.Label) row" }
            if ($item.Page.content.Count -eq 0) {
                Require ($item.Page.totalElements -eq 0 -and $item.Page.totalPages -eq 0) "$($item.Label) empty authorized scope"
            }
            if ($item.Route) {
                if ($item.Page.content.Count -gt 0) {
                    $id = [long]$item.Page.content[0].id
                    $detail = (Check "Authenticated $($item.Label) detail" "$api/$($item.Route)/$id" 200 $true).data
                    CheckFields $detail $item.Fields "$($item.Label) detail"
                } else {
                    $null = Check "Authenticated missing $($item.Label) detail" "$api/$($item.Route)/9223372036854775807" 404 $true
                }
            }
        }
        $null = Check 'Inactive warehouse denied' "$api/balances?warehouseId=$inactive" 403 $true
        $null = Check 'Invalid page size denied' "$api/batches?size=101" 400 $true
        $null = Check 'Financial balance sort denied' "$api/balances?sort=unitCost,asc" 400 $true
        $null = Check 'Financial availability filter denied' "$api/availability?productId=$product&inventoryValue=0" 400 $true
        $null = Check 'Financial batch filter denied' "$api/batches?unitCost=0" 400 $true
        if ($Phase -ne '63') {
            $null = Check 'Public reservation mutation unavailable' "$api/reservations" 404 $true 'POST'
        }
        if ($Phase -in @('65','66','67','68')) {
            $movementPage = (Check 'Authenticated movement ledger' "$api/movements" 200 $true).data
            CheckFields $movementPage @('content','page','size','totalElements','totalPages') 'movement page'
            $movementFields = @('id','productId','warehouseId','locationId','batchId','movementType','direction',
                'quantity','postedAt','sourceType','sourceId','sourceLineId','postingKey','conversion','reservationBacked')
            if ($movementPage.content.Count -gt 0) {
                foreach ($row in $movementPage.content) { CheckFields $row $movementFields 'movement row' }
                $movementId = [long]$movementPage.content[0].id
                $detail = (Check 'Authenticated movement detail' "$api/movements/$movementId" 200 $true).data
                CheckFields $detail $movementFields 'movement detail'
                if ($detail.conversion) {
                    CheckFields $detail.conversion @('originalQuantity','originalUnitId','baseUnitId','definitionId',
                        'definitionVersion','factor','direction') 'movement conversion'
                }
            } else {
                Require ($movementPage.totalElements -eq 0 -and $movementPage.totalPages -eq 0) 'Movement empty authorized scope'
                $null = Check 'Authenticated missing movement detail' "$api/movements/9223372036854775807" 404 $true
            }
            $null = Check 'Inactive warehouse movement denied' "$api/movements?warehouseId=$inactive" 403 $true
            $null = Check 'Unpaired movement bound denied' "$api/movements?postedFrom=2025-01-01T00:00:00Z" 400 $true
            $null = Check 'Financial movement sort denied' "$api/movements?sort=unitCost,desc" 400 $true
            $null = Check 'Financial movement filter denied' "$api/movements?valueDelta=0" 400 $true
        }
        if ($Phase -in @('66','67','68')) {
            $valuation = (Check 'Authenticated valuations' "$api/valuations" 200 $true).data
            CheckFields $valuation @('content','page','size','totalElements','totalPages') 'valuation page'
            foreach ($row in $valuation.content) {
                CheckFields $row @('warehouseId','productId','physicalQuantity','inventoryValue','averageCost','currency') 'valuation row'
            }
            if ($valuation.content.Count -eq 0) {
                Require ($valuation.totalElements -eq 0 -and $valuation.totalPages -eq 0) 'Valuation empty authorized scope'
            }
            $active = Db "SELECT min(id) FROM warehouses WHERE status='ACTIVE' AND deleted_at IS NULL"
            if ($active) {
                $scoped = (Check 'Authenticated scoped valuations' "$api/valuations?warehouseId=$active&productId=$product&size=1" 200 $true).data
                CheckFields $scoped @('content','page','size','totalElements','totalPages') 'scoped valuation page'
                foreach ($row in $scoped.content) {
                    Require ($row.warehouseId -eq [long]$active -and $row.productId -eq [long]$product) 'Scoped valuation ownership'
                }
            } else {
                $scoped = (Check 'Authenticated product valuations with no active warehouses' "$api/valuations?productId=$product&size=1" 200 $true).data
                CheckFields $scoped @('content','page','size','totalElements','totalPages') 'product valuation page'
                Require ($scoped.content.Count -eq 0 -and $scoped.totalElements -eq 0 -and $scoped.totalPages -eq 0) 'No active warehouses returns empty valuation scope'
            }
            $null = Check 'Inactive warehouse valuation denied' "$api/valuations?warehouseId=$inactive" 403 $true
            $null = Check 'Unsupported valuation selector denied' "$api/valuations?sort=inventoryValue,desc" 400 $true
            $null = Check 'Invalid valuation page size denied' "$api/valuations?size=101" 400 $true
        }
    }
} catch {
    $result = 1
    Record "FAIL $step"
} finally {
    if ($token) {
        try {
            $null = Check 'Verification session logout' '/api/v1/auth/logout' 200 $true 'POST'
            $null = Check 'Revoked bearer rejected' "$api/batches" 401 $true
            if ($Phase -in @('66','67','68')) {
                $null = Check 'Revoked bearer denied valuation' "$api/valuations" 401 $true
            }
            $step = 'Verification session family'
            Require ($family -and (Db "SELECT count(*) FILTER (WHERE revoked_at IS NOT NULL),count(*) FILTER (WHERE revoked_at IS NULL) FROM refresh_tokens WHERE user_id=20 AND family_id='$family'::uuid") -ceq
                '1|0') 'New verification session family revoked'
        } catch { $result = 1; Record "FAIL $step" }
        Remove-Variable token -ErrorAction SilentlyContinue
    }
    try {
        $step = 'Inventory preservation'
        Require ($state -and ((@(InventoryState) -join ',') -ceq ($state -join ','))) 'Persistent inventory fingerprints unchanged'
        Require ((Check 'Final health' '/actuator/health' 200).status -eq 'UP') 'Final backend UP'
    } catch { $result = 1; Record "FAIL $step" }
}
if ($result -ne 0) { Record 'RESULT FAIL' }
elseif ($PreflightOnly) { Record 'PREFLIGHT PASS (authentication still pending)' }
else { Record 'RESULT PASS' }
exit $result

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

$run = 'P44-' + [guid]::NewGuid().ToString('N').Substring(0, 12).ToUpperInvariant()
$backendRoot = (Resolve-Path -LiteralPath (Join-Path $PSScriptRoot '../../..')).Path
$logDirectory = Join-Path $backendRoot 'logs'
New-Item -ItemType Directory -Path $logDirectory -Force | Out-Null
$log = Join-Path $logDirectory "task4-phase44-live-${run}.log"
$api = '/api/v1'
$code = "000$run/A+%?#,"
$secondCode = "000$run-B"
$adminToken = $null
$viewerToken = $null
$viewerId = $null
$category = $null
$unit = $null
$product = $null
$other = $null
$first = $null
$second = $null
$failed = $false
$scenariosPassed = $false

function Write-Result([string]$Message) {
    Add-Content -LiteralPath $log -Encoding UTF8 -Value $Message
    Write-Host $Message
}

function Assert-Check([bool]$Condition, [string]$Label) {
    if (-not $Condition) { throw $Label }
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
    # Only this fixed local Docker service and read-only SELECT statements are used.
    $rows = & docker.exe exec stockflow-db psql -X -qAt -v ON_ERROR_STOP=1 -U stockflow -d stockflow -c $Sql 2>$null
    if ($LASTEXITCODE -ne 0) { throw 'PostgreSQL read-only verification failed' }
    return ($rows -join ',')
}

try {
    Write-Result "Phase 4.4 live run $run"
    $health = Invoke-Check 'Health' GET '/actuator/health' 200
    Assert-Check ($health.status -eq 'UP') 'Development backend UP'
    Assert-Check ((Invoke-DatabaseCheck "SELECT count(*) FROM flyway_schema_history WHERE version='21' AND success") -eq '1') 'Development PostgreSQL has V21'

    $secret = Read-Host 'Password for local StockFlow administrator admin' -AsSecureString
    if ($null -eq $secret) { throw 'Administrator password prompt was cancelled' }
    try {
        $login = (Invoke-Check 'Administrator login' POST "$api/auth/login" 200 -Body @{
            username = 'admin'
            password = [pscredential]::new('admin', $secret).GetNetworkCredential().Password
        }).data
        $adminToken = $login.accessToken
        Remove-Variable login
    } finally {
        $secret.Dispose()
        Remove-Variable secret
    }
    $identity = (Invoke-Check 'Administrator identity' GET "$api/auth/me" 200 $adminToken).data
    Assert-Check ($identity.id -eq 20 -and $identity.username -ceq 'admin' -and $identity.roles -ccontains 'ADMIN') 'Authenticated existing administrator #20'

    $categories = "$api/categories"
    $units = "$api/units"
    $products = "$api/products"
    $category = (Invoke-Check 'Create dedicated category' POST $categories 201 $adminToken @{code = $run; name = $run}).data
    $unit = (Invoke-Check 'Create dedicated unit' POST $units 201 $adminToken @{code = $run; name = $run}).data
    $product = (Invoke-Check 'Create priced product' POST $products 201 $adminToken @{
        sku = "$run-A"; name = "$run A"; categoryId = $category.id; baseUnitId = $unit.id
        trackBatch = $true; trackExpiry = $true; costPrice = 12.25; salePrice = 20.50
    }).data
    Assert-Check ($product.costPrice -eq 12.25 -and $product.salePrice -eq 20.50) 'Dedicated product has both prices'
    $other = (Invoke-Check 'Create second product for ownership checks' POST $products 201 $adminToken @{
        sku = "$run-B"; name = "$run B"; categoryId = $category.id; baseUnitId = $unit.id
    }).data

    $productPath = "$products/$($product.id)"
    $otherPath = "$products/$($other.id)"
    $barcodes = "$productPath/barcodes"
    $lookup = "$products/barcode?barcode=$([uri]::EscapeDataString($code))"
    $secondLookup = "$products/barcode?barcode=$([uri]::EscapeDataString($secondCode))"
    $first = (Invoke-Check 'Register first barcode' POST $barcodes 201 $adminToken @{barcode = " $code "}).data
    $second = (Invoke-Check 'Register second barcode' POST $barcodes 201 $adminToken @{barcode = $secondCode}).data
    $barcodePath = "$barcodes/$($first.id)"
    Write-Result "Fixture IDs category=$($category.id) unit=$($unit.id) product=$($product.id) other=$($other.id) barcode=$($first.id) secondBarcode=$($second.id)"

    $list = (Invoke-Check 'List both barcodes' GET $barcodes 200 $adminToken).data
    Assert-Check ($list.totalElements -eq 2 -and $list.content[0].id -eq $first.id -and $list.content[1].id -eq $second.id) 'List contains both definitions in order'
    $scan = (Invoke-Check 'Exact lookup with encoded delimiters' GET $lookup 200 $adminToken).data
    Assert-Check ($scan.barcode -ceq $code -and $scan.barcodeId -eq $first.id -and
        $scan.productId -eq $product.id -and $scan.sku -ceq "$run-A" -and $scan.name -ceq "$run A" -and
        $scan.productStatus -eq 'ACTIVE' -and $scan.baseUnitId -eq $unit.id -and $scan.baseUnitCode -eq $run -and
        $scan.trackBatch -and $scan.trackExpiry) 'Lookup preserves leading zeros and returns product, base unit and tracking'
    Assert-Check ($null -eq $scan.PSObject.Properties['costPrice'] -and $null -eq $scan.PSObject.Properties['salePrice']) 'Administrator lookup omits both prices'
    $null = Invoke-Check 'Case-sensitive lookup' GET "$products/barcode?barcode=$([uri]::EscapeDataString($code.ToLowerInvariant()))" 404 $adminToken
    $null = Invoke-Check 'Duplicate barcode across products' POST "$otherPath/barcodes" 409 $adminToken @{barcode = " $code "}
    $null = Invoke-Check 'Wrong nested owner' PUT "$otherPath/barcodes/$($first.id)" 404 $adminToken @{barcode = $code; version = $first.version}
    $null = Invoke-Check 'PUT verifies current immutable identifier' PUT $barcodePath 200 $adminToken @{barcode = $code; version = $first.version}
    $null = Invoke-Check 'PUT refuses identifier replacement' PUT $barcodePath 409 $adminToken @{barcode = "$run-CHANGED"; version = $first.version}

    $originalVersion = $first.version
    $first = (Invoke-Check 'Retire barcode' PATCH "$barcodePath/status" 200 $adminToken @{
        status = 'INACTIVE'; version = $first.version
    }).data
    Assert-Check ($first.version -eq ($originalVersion + 1) -and $first.status -eq 'INACTIVE') 'Retirement advances version'
    $null = Invoke-Check 'Stale PUT' PUT $barcodePath 409 $adminToken @{barcode = $code; version = $originalVersion}
    $null = Invoke-Check 'Stale status request' PATCH "$barcodePath/status" 409 $adminToken @{status = 'ACTIVE'; version = $originalVersion}
    $null = Invoke-Check 'Retired barcode lookup' GET $lookup 404 $adminToken
    $null = Invoke-Check 'Retired identifier remains reserved' POST "$otherPath/barcodes" 409 $adminToken @{barcode = $code}

    $product = (Invoke-Check 'Deactivate product with barcodes' PATCH "$productPath/status" 200 $adminToken @{
        status = 'INACTIVE'; version = $product.version
    }).data
    $null = Invoke-Check 'Inactive product lookup' GET $secondLookup 404 $adminToken
    $history = (Invoke-Check 'Administrative list on inactive product' GET $barcodes 200 $adminToken).data
    Assert-Check ($history.totalElements -eq 2 -and $history.content[0].status -eq 'INACTIVE' -and
        $history.content[1].status -eq 'ACTIVE') 'Product deactivation preserves barcode definitions and status'
    $null = Invoke-Check 'Inactive product registration blocked' POST $barcodes 422 $adminToken @{barcode = "$run-BLOCK"}
    $null = Invoke-Check 'Inactive product barcode reactivation blocked' PATCH "$barcodePath/status" 422 $adminToken @{status = 'ACTIVE'; version = $first.version}
    $product = (Invoke-Check 'Reactivate product' PATCH "$productPath/status" 200 $adminToken @{
        status = 'ACTIVE'; version = $product.version
    }).data
    $null = Invoke-Check 'Active barcode lookup restored' GET $secondLookup 200 $adminToken
    $null = Invoke-Check 'Independently retired barcode stays retired' GET $lookup 404 $adminToken
    $first = (Invoke-Check 'Explicitly reactivate original barcode' PATCH "$barcodePath/status" 200 $adminToken @{
        status = 'ACTIVE'; version = $first.version
    }).data
    $null = Invoke-Check 'Reactivated barcode lookup' GET $lookup 200 $adminToken

    $null = Invoke-Check 'Anonymous barcode write' POST $barcodes 401 -Body @{barcode = "$run-ANON"}
    $roles = (Invoke-Check 'Read available roles' GET "$api/roles" 200 $adminToken).data
    $viewerRole = @($roles | Where-Object code -CEQ 'VIEWER')
    Assert-Check ($viewerRole.Count -eq 1) 'Exactly one VIEWER role'
    $viewerName = "$run-viewer".ToLowerInvariant()
    $viewerPassword = [guid]::NewGuid().ToString('N') + '!Aa0'
    try {
        $viewer = (Invoke-Check 'Create dedicated viewer' POST "$api/users" 201 $adminToken @{
            username = $viewerName; password = $viewerPassword; status = 'ACTIVE'
            roleIds = @([long]$viewerRole[0].id); warehouseIds = @()
        }).data
        $viewerId = [long]$viewer.account.id
        $viewerToken = (Invoke-Check 'Viewer login' POST "$api/auth/login" 200 -Body @{
            username = $viewerName; password = $viewerPassword
        }).data.accessToken
    } finally {
        Remove-Variable viewerPassword
    }
    $null = Invoke-Check 'Viewer barcode write denied' POST $barcodes 403 $viewerToken @{barcode = "$run-DENIED"}
    $viewerLookup = (Invoke-Check 'Viewer lookup' GET $lookup 200 $viewerToken).data
    $viewerProduct = (Invoke-Check 'Viewer product detail' GET $productPath 200 $viewerToken).data
    foreach ($view in @($viewerLookup, $viewerProduct)) {
        if ($view.PSObject.Properties['costPrice'] -or $view.PSObject.Properties['salePrice']) {
            throw 'A viewer response exposed pricing fields'
        }
    }
    Assert-Check $true 'Viewer lookup and product detail omit both prices'
    $scenariosPassed = $true
} catch {
    $failed = $true
    Write-Result 'FAIL Live scenario execution stopped. See the last attempted check. Cleanup follows.'
} finally {
    if ($adminToken) {
        if ($viewerToken) {
            try {
                $null = Invoke-Check 'Revoke viewer verification session' POST "$api/auth/logout" 200 $viewerToken
                $null = Invoke-Check 'Revoked viewer bearer rejected' GET "$api/auth/me" 401 $viewerToken
            } catch { $failed = $true; Write-Result 'FAIL Viewer session verification' }
        }
        if ($viewerId) {
            try {
                $null = Invoke-Check 'Deactivate dedicated viewer' PATCH "$api/users/$viewerId/status" 200 $adminToken @{status = 'INACTIVE'}
            } catch { $failed = $true; Write-Result 'FAIL Viewer cleanup' }
        }

        if ($product) {
            try {
                $productPath = "$api/products/$($product.id)"
                $current = (Invoke-Check 'Read barcode fixture versions for cleanup' GET "$productPath/barcodes" 200 $adminToken).data
                foreach ($definition in $current.content) {
                    if ($definition.barcode -ceq $code -or $definition.barcode -ceq $secondCode) {
                        Set-Inactive 'Retire verification barcode' "$productPath/barcodes/$($definition.id)" $definition
                    }
                }
            } catch { $failed = $true; Write-Result 'FAIL Barcode cleanup' }
        }
        foreach ($item in @(
            @{label = 'product A'; resource = 'products'; row = $product},
            @{label = 'product B'; resource = 'products'; row = $other},
            @{label = 'category'; resource = 'categories'; row = $category},
            @{label = 'unit'; resource = 'units'; row = $unit}
        )) {
            if ($item.row) {
                try {
                    $path = "$api/$($item.resource)/$($item.row.id)"
                    $live = (Invoke-Check "Read $($item.label) version for cleanup" GET $path 200 $adminToken).data
                    Set-Inactive "Deactivate verification $($item.label)" $path $live
                } catch { $failed = $true; Write-Result "FAIL Cleanup of $($item.label)" }
            }
        }
        try {
            $null = Invoke-Check 'Revoke administrator verification session' POST "$api/auth/logout" 200 $adminToken
            $null = Invoke-Check 'Revoked administrator bearer rejected' GET "$api/auth/me" 401 $adminToken
        } catch { $failed = $true; Write-Result 'FAIL Administrator session verification' }
    }
    $adminToken = $null
    $viewerToken = $null

    if ($scenariosPassed) {
        try {
            $firstId = [long]$first.id
            $secondId = [long]$second.id
            $productId = [long]$product.id
            $otherId = [long]$other.id
            $categoryId = [long]$category.id
            $unitId = [long]$unit.id
            $audits = Invoke-DatabaseCheck @"
SELECT string_agg(action, ',' ORDER BY id) FROM audit_logs
WHERE entity_type = 'PRODUCT_BARCODE' AND entity_id IN ('$firstId','$secondId')
GROUP BY entity_id ORDER BY entity_id::bigint;
"@
            Assert-Check ($audits -ceq 'BARCODE_REGISTERED,BARCODE_RETIRED,BARCODE_REACTIVATED,BARCODE_RETIRED,BARCODE_REGISTERED,BARCODE_RETIRED') 'Exactly six committed audit events in per-barcode order'
            $audited = Invoke-DatabaseCheck @"
SELECT count(*) FROM audit_logs
WHERE entity_type = 'PRODUCT_BARCODE' AND entity_id IN ('$firstId','$secondId')
  AND actor_id = 20 AND after_values->>'productId' = '$productId'
  AND (after_values->>'barcode', entity_id) IN (('000$run/A+%?#,','$firstId'), ('000$run-B','$secondId'))
  AND after_values->>'status' = CASE WHEN action = 'BARCODE_RETIRED' THEN 'INACTIVE' ELSE 'ACTIVE' END
  AND CASE WHEN action = 'BARCODE_REGISTERED'
           THEN before_values = '{}'::jsonb AND after_values->>'version' = '0'
           ELSE before_values->>'status' <> after_values->>'status'
                AND (after_values->>'version')::int = (before_values->>'version')::int + 1 END
  AND NOT (before_values ?| array['costPrice','salePrice','password','accessToken','refreshToken'])
  AND NOT (after_values ?| array['costPrice','salePrice','password','accessToken','refreshToken']);
"@
            Assert-Check ($audited -eq '6') 'Audit rows contain actor, owner, code and before/after state without financial or session fields'
            $cleanup = Invoke-DatabaseCheck @"
SELECT ((SELECT count(*) FROM product_barcodes WHERE id IN ($firstId,$secondId) AND status='INACTIVE') = 2
    AND (SELECT count(*) FROM products WHERE id IN ($productId,$otherId) AND status='INACTIVE') = 2
    AND EXISTS (SELECT 1 FROM categories WHERE id=$categoryId AND status='INACTIVE')
    AND EXISTS (SELECT 1 FROM units WHERE id=$unitId AND status='INACTIVE')
    AND EXISTS (SELECT 1 FROM users WHERE id=$viewerId AND status='INACTIVE')
    AND NOT EXISTS (SELECT 1 FROM refresh_tokens WHERE user_id=$viewerId AND revoked_at IS NULL));
"@
            Assert-Check ($cleanup -eq 't') 'PostgreSQL confirms inactive fixtures and no live viewer session'
            $health = Invoke-Check 'Health after cleanup' GET '/actuator/health' 200
            Assert-Check ($health.status -eq 'UP') 'Development backend remains UP'
        } catch { $failed = $true; Write-Result 'FAIL PostgreSQL audit, cleanup or final health verification' }
    }
    $client.Dispose()
}

if ($failed -or -not $scenariosPassed) {
    Write-Result 'RESULT FAIL'
    exit 1
}
Write-Result 'RESULT PASS'

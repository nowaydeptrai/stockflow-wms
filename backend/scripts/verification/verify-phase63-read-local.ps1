param([switch]$PreflightOnly, [ValidateSet('63','64','65','66','67','68','71','72','73','74','75','76','77','78','81','82','83','84','85','86','87','88','89')][string]$Phase = '63')

$ErrorActionPreference = 'Stop'
$ProgressPreference = 'SilentlyContinue'
$base = 'http://127.0.0.1:8080'
$api = '/api/v1/inventory'
$backend = (Resolve-Path (Join-Path $PSScriptRoot '../..')).Path
$run = "P$Phase-" + [guid]::NewGuid().ToString('N').Substring(0, 12).ToUpperInvariant()
$sales = $Phase -in @('81','82','83','84','85','86','87','88','89')
$purchasing = $Phase -in @('71','72','73','74','75','76','77','78','81','82','83','84','85','86','87','88','89')
$task = if ($sales) { 'task8' } elseif ($purchasing) { 'task7' } else { 'task6' }
$log = Join-Path $backend "logs/$task-phase$Phase-$run.log"
$migration = if ($Phase -in @('85','86','87','88','89')) { 35 } elseif ($Phase -eq '84') { 34 } elseif ($Phase -in @('82','83')) { 33 } elseif ($sales) { 32 } elseif ($Phase -eq '63') { 26 } elseif ($Phase -eq '71') { 28 } elseif ($Phase -eq '72') { 29 } elseif ($Phase -eq '73') { 30 } elseif ($Phase -in @('74','75','76','77','78','81','82','83','84','85','86','87','88','89')) { 31 } else { 27 }
$tableCount = if ($Phase -in @('85','86','87','88','89')) { 41 } elseif ($Phase -eq '63') { 38 } elseif ($Phase -in @('74','75','76','77','78','81','82','83','84','85','86','87','88','89')) { 40 } else { 39 }
$permissionCount = if ($sales) { 71 } elseif ($purchasing) { 69 } else { 67 }
$inventoryTables = @('batches','stock_balances','stock_movements','stock_reservations',
                     'inventory_valuations','stock_posting_evidence','inventory_valuation_currency')
if ($Phase -ne '63') { $inventoryTables += 'stock_reservation_operations' }
$fingerprintTables = $inventoryTables
if ($purchasing) {
    $fingerprintTables += @('purchase_orders','purchase_order_items','goods_receipts','goods_receipt_items','document_sequences')
}
if ($Phase -in @('74','75','76','77','78','81','82','83','84','85','86','87','88','89')) {
    $fingerprintTables += 'goods_receipt_posting_operations'
}
if ($sales) {
    $fingerprintTables += @('sales_orders','sales_order_items','goods_issues','goods_issue_items')
}
if ($Phase -in @('85','86','87','88','89')) { $fingerprintTables += 'goods_issue_posting_operations' }
$token = $null
$state = $null
$family = $null
$result = 0
$step = 'Preflight'
$verificationClient = $null
if ($Phase -in @('87','88','89')) {
    Add-Type -AssemblyName System.Net.Http
    $handler = [System.Net.Http.HttpClientHandler]::new()
    $handler.AllowAutoRedirect = $false
    $handler.UseProxy = $false
    $verificationClient = [System.Net.Http.HttpClient]::new($handler)
    $verificationClient.Timeout = [TimeSpan]::FromSeconds(12)
}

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
               [string]$method = 'GET', [string]$body = '', [hashtable]$extraHeaders = @{}) {
    $script:step = $label
    if ($Phase -in @('87','88','89')) {
        $request = [System.Net.Http.HttpRequestMessage]::new([System.Net.Http.HttpMethod]::new($method), $base + $path)
        try {
            foreach ($name in $extraHeaders.Keys) { $request.Headers.Add($name, $extraHeaders[$name]) }
            if ($authenticated) {
                $request.Headers.Authorization = [System.Net.Http.Headers.AuthenticationHeaderValue]::new('Bearer', $token)
            }
            if ($body) {
                $request.Content = [System.Net.Http.StringContent]::new($body, [Text.Encoding]::UTF8, 'application/json')
            }
            $httpResponse = $verificationClient.SendAsync($request).GetAwaiter().GetResult()
            try {
                $status = [int]$httpResponse.StatusCode
                Require ($status -eq $expected) "$label HTTP $expected"
                $content = $httpResponse.Content.ReadAsStringAsync().GetAwaiter().GetResult()
                if ($status -ge 400) {
                    $denial = ConvertFrom-Json -InputObject $content
                    $fields = @($denial.PSObject.Properties.Name | Sort-Object) -join '|'
                    $script:step = "$label safe error envelope"
                    Require ($fields -ceq 'data|message|success|timestamp' -and $denial.success -eq $false -and
                        $null -eq $denial.data -and -not [string]::IsNullOrWhiteSpace($denial.message) -and
                        $denial.message -notmatch '(?i)eyJ[A-Za-z0-9_-]+\.|\b(exception|stack trace|sqlstate|password_hash)\b') $script:step
                } elseif ($content) {
                    ConvertFrom-Json -InputObject $content
                }
            } finally { $httpResponse.Dispose() }
        } finally { $request.Dispose() }
        return
    }
    $params = @{ Uri = $base + $path; Method = $method; TimeoutSec = 12; MaximumRedirection = 0; UseBasicParsing = $true }
    $params.Headers = $extraHeaders.Clone()
    if ($authenticated) { $params.Headers.Authorization = "Bearer $token" }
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

function BusinessState {
    foreach ($table in $fingerprintTables) {
        $projection = 'to_jsonb(t)'
        if ($Phase -in @('84','85','86','87','88','89')) {
            if ($table -eq 'goods_issues') { $projection += " - ARRAY['trusted_claims','supported_order_id']" }
            if ($table -eq 'goods_issue_items') {
                $projection += " - ARRAY['reservation_id','live_claim','entered_unit_id','base_unit_id','entered_quantity','conversion_id','conversion_version','conversion_factor','conversion_direction']"
            }
        }
        Db "SELECT '$table',count(*),md5(coalesce(string_agg(row_hash,'' ORDER BY row_hash),'')) FROM (SELECT md5(($projection)::text) AS row_hash FROM $table t) s"
    }
}

function ClaimState {
    Db "SELECT (SELECT md5(coalesce(string_agg(to_jsonb(g)::text,'' ORDER BY id),'')) FROM goods_issues g WHERE trusted_claims),(SELECT md5(coalesce(string_agg(to_jsonb(i)::text,'' ORDER BY id),'')) FROM goods_issue_items i WHERE reservation_id IS NOT NULL),(SELECT count(*) FROM audit_logs WHERE entity_type='GOODS_ISSUE_PRESELECTION')"
}

function CheckFields($row, [string[]]$fields, [string]$label) {
    $script:step = "$label field allowlist"
    Require ((@($row.PSObject.Properties.Name | Sort-Object) -join '|') -ceq
             (@($fields | Sort-Object) -join '|')) "$label field allowlist"
}

if ($sales) { Record "Phase 8.$($Phase.Substring(1)) run $run" } elseif ($purchasing) { Record "Phase 7.$($Phase.Substring(1)) run $run" } else { Record "Phase 6.$($Phase.Substring(1)) run $run" }
Record "Sanitized log $log"
try {
    Require ((Check 'Initial loopback health' '/actuator/health' 200).status -eq 'UP') 'Initial backend UP'
    $null = Check 'Anonymous inventory access' "$api/balances" 401
    if ($Phase -in @('66','67','68','71','72','73','74','75','76','77','78','81','82','83','84','85','86','87','88','89')) {
        $null = Check 'Anonymous valuation access' "$api/valuations" 401
    }
    if ($purchasing) {
        $null = Check 'Anonymous purchase order access' '/api/v1/purchase-orders' 401
    }
    if ($Phase -in @('72','73','74','75','76','77','78','81','82','83','84','85','86','87','88','89')) {
        $null = Check 'Anonymous purchase order submission denied' '/api/v1/purchase-orders/9223372036854775807/submit' 401 $false 'POST' '{"version":0}'
    }
    if ($Phase -in @('73','74','75','76','77','78','81','82','83','84','85','86','87','88','89')) {
        $null = Check 'Anonymous goods receipt access' '/api/v1/goods-receipts' 401
        $null = Check 'Anonymous batch registration denied' "$api/batches" 401 $false 'POST' '{"warehouseId":1,"productId":1,"batchNumber":"probe"}'
    }
    if ($Phase -in @('74','75','76','77','78','81','82','83','84','85','86','87','88','89')) {
        $postProbe = '/api/v1/goods-receipts/9223372036854775807/post'
        $postingHeaders = @{'Idempotency-Key' = [guid]::NewGuid().ToString()}
        $null = Check 'Anonymous posting denied' $postProbe 401 $false 'POST' '{"version":0}' $postingHeaders
    }
    if ($Phase -in @('75','76','77','78','81','82','83','84','85','86','87','88','89')) {
        $fulfillmentProbe = '/api/v1/purchase-orders/9223372036854775807/fulfillment'
        $null = Check 'Anonymous fulfillment denied' $fulfillmentProbe 401
    }
    if ($sales) {
        $null = Check 'Anonymous sales order denied' '/api/v1/sales-orders' 401
        if ($Phase -in @('82','83','84','85','86','87','88','89')) {
            $null = Check 'Anonymous sales submission denied' '/api/v1/sales-orders/9223372036854775807/submit' 401 $false 'POST' '{"version":0}'
        }
    }
    if ($Phase -in @('83','84','85','86','87','88','89')) {
        $null = Check 'Anonymous sales allocations denied' '/api/v1/sales-orders/9223372036854775807/reservations' 401
    }
    if ($Phase -in @('84','85','86','87','88','89')) {
        $issueApi = '/api/v1/goods-issues'
        $issueProbe = "$issueApi/9223372036854775807"
        $selectionProbe = '/api/v1/sales-orders/9223372036854775807/reservations/9223372036854775807/preselection'
        $null = Check 'Anonymous goods issues denied' $issueApi 401
        $null = Check 'Anonymous preselection denied' $selectionProbe 401 $false 'POST' '{"recipientUserId":20}'
    }
    if ($Phase -in @('86','87','88','89')) {
        $salesFulfillment = '/api/v1/sales-orders/9223372036854775807/fulfillment'
        $null = Check 'Anonymous sales fulfillment denied' $salesFulfillment 401
    }
    if ($Phase -in @('85','86','87','88','89')) {
        $step = "Phase $Phase tested loopback artifact"
        $portOwner = (Get-NetTCPConnection -LocalAddress 127.0.0.1 -LocalPort 8080 -State Listen).OwningProcess
        $serverProcess = Get-CimInstance Win32_Process -Filter "ProcessId=$portOwner"
        $testedJar = (Resolve-Path (Join-Path $backend 'target/stockflow-0.0.1-SNAPSHOT.jar')).Path
        $runtimePhase = $Phase
        if ($Phase -in @('87','88','89')) {
            $compatiblePhases = if ($Phase -eq '89') { @('88','87','86') } elseif ($Phase -eq '88') { @('87','86') } else { @('86') }
            foreach ($candidatePhase in $compatiblePhases) {
                $previousJar = Join-Path $backend "logs/task8-phase$candidatePhase-loopback.jar"
                if ($serverProcess.CommandLine.Contains($previousJar)) {
                    $runtimePhase = $candidatePhase
                    break
                }
            }
        }
        $loopbackJar = (Resolve-Path (Join-Path $backend "logs/task8-phase$runtimePhase-loopback.jar")).Path
        Require ($serverProcess.CommandLine.Contains($loopbackJar) -and
                 (Get-FileHash -LiteralPath $testedJar).Hash -ceq (Get-FileHash -LiteralPath $loopbackJar).Hash) 'Tested JAR owns loopback and SHA-256 matches'
        $bootLog = Join-Path $backend "logs/task8-phase$runtimePhase-backend.out.log"
        Require ((Select-String -LiteralPath $bootLog 'Successfully validated 35 migrations' -Quiet) -and
                 (Select-String -LiteralPath $bootLog 'Initialized JPA EntityManagerFactory' -Quiet)) 'Flyway V35 and Hibernate startup validation'
        if ($Phase -in @('87','88','89')) {
            $routeReport = Join-Path $backend 'target/surefire-reports/TEST-com.nguyentandung.stockflow.wms.SecurityIntegrationTests.xml'
            [xml]$routeResults = Get-Content -LiteralPath $routeReport -Raw
            $routeCase = @($routeResults.SelectNodes('/testsuite/testcase[@name="productionApiHandlersDependOnApplicationServicesAndExposeTheExpectedRoutes"]'))
            Require ($routeCase.Count -eq 1 -and -not $routeCase[0].SelectSingleNode('failure|error|skipped')) 'Tested runtime mapping inventory has 93 business endpoints'
        }
        $issuePostProbe = "$issueProbe/post"
        $issuePostKey = @{'Idempotency-Key' = [guid]::NewGuid().ToString()}
        $null = Check 'Anonymous Goods Issue posting denied' $issuePostProbe 401 $false 'POST' '{"version":0}' $issuePostKey
    }
    $step = 'PostgreSQL identity and schema'
    $binding = @(& docker.exe port stockflow-db 5432/tcp 2>$null)
    Require ($LASTEXITCODE -eq 0 -and @($binding -match ':5432$').Count -gt 0) 'Persistent PostgreSQL host port 5432'
    Require ((Db "SELECT current_database(),current_setting('port'),count(*),max(version::int),bool_and(success) FROM flyway_schema_history") -ceq
             "stockflow|5432|$migration|$migration|t") "Persistent stockflow V$migration with $migration successful migrations"
    Require ((Db "SELECT (SELECT count(*) FROM information_schema.tables WHERE table_schema='public' AND table_type='BASE TABLE' AND table_name<>'flyway_schema_history'),(SELECT count(*) FROM roles),(SELECT count(*) FROM permissions)") -ceq
             "$tableCount|6|$permissionCount") "$tableCount application tables, six roles and $permissionCount permissions"
    Require ((Db "SELECT count(*) FROM users u JOIN user_roles ur ON ur.user_id=u.id JOIN roles r ON r.id=ur.role_id WHERE u.id=20 AND u.username='admin' AND u.status='ACTIVE' AND u.deleted_at IS NULL AND r.code='ADMIN'") -ceq
             '1') 'Expected administrator ID 20'
    if ($Phase -in @('84','85','86','87','88','89')) {
        Require ((Db "SELECT count(*) FROM pg_indexes WHERE schemaname='public' AND indexname IN ('uq_issue_live_reservation','uq_issue_preselection_redemption')") -ceq '2') 'V34 claim and redemption uniqueness indexes'
        $grantMatrix = @(Db "SELECT p.code,string_agg(r.code,',' ORDER BY r.code) FROM role_permissions rp JOIN roles r ON r.id=rp.role_id JOIN permissions p ON p.id=rp.permission_id WHERE p.code IN ('GOODS_ISSUE_READ','GOODS_ISSUE_CREATE','GOODS_ISSUE_UPDATE','GOODS_ISSUE_APPROVE','INVENTORY_RESERVE','SALES_ORDER_READ') GROUP BY p.code ORDER BY p.code")
        $expectedMatrix = @(
            'GOODS_ISSUE_APPROVE|ADMIN,WAREHOUSE_MANAGER',
            'GOODS_ISSUE_CREATE|ADMIN,STOREKEEPER,WAREHOUSE_MANAGER,WAREHOUSE_STAFF',
            'GOODS_ISSUE_READ|ACCOUNTANT,ADMIN,STOREKEEPER,WAREHOUSE_MANAGER,WAREHOUSE_STAFF',
            'GOODS_ISSUE_UPDATE|ADMIN,STOREKEEPER,WAREHOUSE_MANAGER,WAREHOUSE_STAFF',
            'INVENTORY_RESERVE|ADMIN,STOREKEEPER,WAREHOUSE_MANAGER',
            'SALES_ORDER_READ|ACCOUNTANT,ADMIN,STOREKEEPER,WAREHOUSE_MANAGER'
        )
        Require (($grantMatrix -join ';') -ceq ($expectedMatrix -join ';')) 'Persistent goods issue and allocator grant matrix'
        $claimState = ClaimState
    }
    if ($Phase -in @('85','86','87','88','89')) {
        Require ((Db "SELECT string_agg(r.code,',' ORDER BY r.code) FROM role_permissions rp JOIN roles r ON r.id=rp.role_id JOIN permissions p ON p.id=rp.permission_id WHERE p.code='GOODS_ISSUE_COMPLETE'") -ceq
            'ADMIN,STOREKEEPER,WAREHOUSE_MANAGER') 'Persistent Goods Issue completion grant matrix'
    }
    $state = @(BusinessState)
    Require ($state.Count -eq $fingerprintTables.Count) "Captured $($fingerprintTables.Count) business table fingerprints"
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
        if ($sales) {
            $salesApi = '/api/v1/sales-orders'
            Require (@('SALES_ORDER_READ','SALES_ORDER_CREATE','SALES_ORDER_UPDATE','SALES_PRICE_READ','SALES_PRICE_WRITE' |
                Where-Object { $me.permissions -notcontains $_ }).Count -eq 0) 'Approved effective sales order grants'
            $page = (Check 'Scoped sales order list' $salesApi 200 $true).data
            CheckFields $page @('content','page','size','totalElements') 'Sales page'
            $activeSalesWarehouses = Db "SELECT count(*) FROM warehouses WHERE status='ACTIVE' AND deleted_at IS NULL"
            if ($activeSalesWarehouses -ceq '0') {
                Require ($page.content.Count -eq 0 -and $page.totalElements -eq 0) 'Empty sales order scope'
            }
            $missingSale = "$salesApi/9223372036854775807"
            $null = Check 'Missing sales order detail' $missingSale 404 $true
            $null = Check 'Sales financial selector rejected' "${salesApi}?unitPrice=1" 400 $true
            $null = Check 'Fractional sales version rejected' $missingSale 400 $true 'PATCH' '{"version":0.9}'
            $null = Check 'Missing sales draft rejected' $missingSale 404 $true 'PATCH' '{"version":0}'
            if ($Phase -in @('86','87','88','89')) {
                $salesFulfillment = "$missingSale/fulfillment"
                $null = Check 'Missing sales fulfillment' $salesFulfillment 404 $true
                $null = Check 'Invalid sales fulfillment cursor' "$salesFulfillment`?issueTrace=true&afterIssueLineId=0" 400 $true
                $null = Check 'Invalid sales fulfillment limit' "$salesFulfillment`?reservationTrace=true&reservationLimit=101" 400 $true
                $null = Check 'Unsupported sales fulfillment financial selector' "$salesFulfillment`?cost=true" 400 $true
                $null = Check 'Unrequested sales fulfillment trace limit' "$salesFulfillment`?issueLimit=20" 400 $true
                $null = Check 'Duplicate sales fulfillment selector' "$salesFulfillment`?issueTrace=true&issueTrace=false" 400 $true
            }
            if ($Phase -in @('87','88','89')) {
                $null = Check 'Unexpected sales field rejected' $missingSale 400 $true 'PATCH' '{"version":0,"currency":"VND"}'
                $null = Check 'Unexpected Goods Issue field rejected' $issueProbe 400 $true 'PATCH' '{"version":0,"unitCost":1}'
                $null = Check 'Fractional Goods Issue approval version rejected' "$issueProbe/approve" 400 $true 'POST' '{"version":0.5}'
                $null = Check 'Fractional preselection recipient rejected' $selectionProbe 400 $true 'POST' '{"recipientUserId":20.5}'
                $null = Check 'Zero Goods Issue operation key rejected' $issuePostProbe 400 $true 'POST' '{"version":0}' @{'Idempotency-Key' = '00000000-0000-0000-0000-000000000000'}
            }
            if ($Phase -in @('82','83','84','85','86','87','88','89')) {
                Require (@('SALES_ORDER_APPROVE','SALES_ORDER_CANCEL','UNIT_READ','PRODUCT_READ','INVENTORY_RESERVE' |
                    Where-Object { $me.permissions -notcontains $_ }).Count -eq 0) 'Approved sales lifecycle and release grants'
                $null = Check 'Missing sales submission rejected' "$missingSale/submit" 404 $true 'POST' '{"version":0}'
                $null = Check 'Missing sales approval rejected' "$missingSale/approve" 404 $true 'POST' '{"version":0}'
                $null = Check 'Missing sales cancellation rejected' "$missingSale/cancel" 404 $true 'POST' '{"version":0,"reason":"Verification"}'
                $null = Check 'Blank sales cancellation reason rejected' "$missingSale/cancel" 400 $true 'POST' '{"version":0,"reason":" "}'
                $null = Check 'Fractional sales transition rejected' "$missingSale/submit" 400 $true 'POST' '{"version":0.9}'
            }
            if ($Phase -in @('83','84','85','86','87','88','89')) {
                $allocationProbe = "$missingSale/reservations"
                $releaseProbe = "$allocationProbe/9223372036854775807/release"
                $payload = '{"salesOrderLineId":9223372036854775807,"balanceId":9223372036854775807,"baseQuantity":1}'
                $allocationKey = @{'Idempotency-Key' = [guid]::NewGuid().ToString()}
                $null = Check 'Missing sales allocations rejected' $allocationProbe 404 $true
                $null = Check 'Invalid allocation page rejected' "${allocationProbe}?size=101" 400 $true
                $null = Check 'Missing allocation UUID rejected' $allocationProbe 400 $true 'POST' $payload
                $null = Check 'Malformed allocation UUID rejected' $allocationProbe 400 $true 'POST' $payload @{'Idempotency-Key'='invalid'}
                $null = Check 'Missing release UUID rejected' $releaseProbe 400 $true 'POST'
                $null = Check 'Missing allocation source rejected' $allocationProbe 404 $true 'POST' $payload $allocationKey
                $null = Check 'Missing release source rejected' $releaseProbe 404 $true 'POST' '' $allocationKey
            }
            if ($Phase -in @('84','85','86','87','88','89')) {
                Require (@('GOODS_ISSUE_READ','GOODS_ISSUE_CREATE','GOODS_ISSUE_UPDATE','GOODS_ISSUE_APPROVE','UNIT_READ',
                    'PRODUCT_READ','SALES_ORDER_READ','INVENTORY_RESERVE' | Where-Object { $me.permissions -notcontains $_ }).Count -eq 0) 'Approved effective goods issue and allocator grants'
                $issuePage = (Check 'Scoped goods issue list' $issueApi 200 $true).data
                CheckFields $issuePage @('content','page','size','totalElements') 'Goods issue page'
                if ($activeSalesWarehouses -ceq '0') {
                    Require ($issuePage.content.Count -eq 0 -and $issuePage.totalElements -eq 0) 'Empty goods issue scope'
                }
                $null = Check 'Missing goods issue' $issueProbe 404 $true
                $null = Check 'Financial selector rejected' "${issueApi}?unitCost=1" 400 $true
                $null = Check 'Invalid issue page rejected' "${issueApi}?size=101" 400 $true
                $null = Check 'Missing source rejected' $issueApi 404 $true 'POST' '{"salesOrderId":9223372036854775807}'
                $null = Check 'Fractional issue version rejected' $issueProbe 400 $true 'PATCH' '{"version":0.5}'
                $null = Check 'Missing issue draft rejected' $issueProbe 404 $true 'PATCH' '{"version":0}'
                $null = Check 'Missing issue submission rejected' "$issueProbe/submit" 404 $true 'POST' '{"version":0}'
                $null = Check 'Missing issue approval rejected' "$issueProbe/approve" 404 $true 'POST' '{"version":0}'
                $null = Check 'Missing issue cancellation rejected' "$issueProbe/cancel" 404 $true 'POST' '{"version":0,"reason":"Verification"}'
                $null = Check 'Missing preselection rejected' $selectionProbe 404 $true 'POST' '{"recipientUserId":20}'
                $null = Check 'Invalid preselection recipient rejected' $selectionProbe 400 $true 'POST' '{"recipientUserId":0}'
            }
            if ($Phase -in @('85','86','87','88','89')) {
                Require (@('GOODS_ISSUE_COMPLETE','SALES_ORDER_READ','INVENTORY_RESERVE','UNIT_READ','PRODUCT_READ' |
                    Where-Object { $me.permissions -notcontains $_ }).Count -eq 0) 'Effective Goods Issue posting and first-write conversion grants'
                $null = Check 'Missing Goods Issue posting UUID denied' $issuePostProbe 400 $true 'POST' '{"version":0}'
                $null = Check 'Malformed Goods Issue posting UUID denied' $issuePostProbe 400 $true 'POST' '{"version":0}' @{'Idempotency-Key'='invalid'}
                $null = Check 'Fractional posting version denied' $issuePostProbe 400 $true 'POST' '{"version":0.5}' $issuePostKey
                $null = Check 'Missing Goods Issue posting target' $issuePostProbe 404 $true 'POST' '{"version":0}' $issuePostKey
            }
            $inactiveSalesWarehouse = Db "SELECT min(id) FROM warehouses WHERE status='INACTIVE' AND deleted_at IS NULL"
            if ($inactiveSalesWarehouse) {
                if ($Phase -in @('84','85','86','87','88','89')) {
                    $null = Check 'Inactive goods issue warehouse denied' "${issueApi}?warehouseId=$inactiveSalesWarehouse" 403 $true
                }
                $null = Check 'Inactive sales warehouse denied' "${salesApi}?warehouseId=$inactiveSalesWarehouse" 403 $true
            }
        }
        if ($purchasing) {
            $orderApi = '/api/v1/purchase-orders'
            Require (@('PURCHASE_ORDER_READ','PURCHASE_ORDER_CREATE','PURCHASE_ORDER_UPDATE','PURCHASE_COST_READ','PURCHASE_PRICE_WRITE' |
                Where-Object { $me.permissions -notcontains $_ }).Count -eq 0) 'Approved effective purchasing grants'
            $purchasePage = (Check 'Authorized purchase order list' $orderApi 200 $true).data
            CheckFields $purchasePage @('content','page','size','totalElements') 'purchase order page'
            if ($purchasePage.content.Count -gt 0) {
                $orderId = [long]$purchasePage.content[0].id
                $detail = (Check 'Authorized purchase order detail' "$orderApi/$orderId" 200 $true).data
                CheckFields $detail @('order','lines') 'purchase order detail'
            } else {
                Require ($purchasePage.totalElements -eq 0) 'Empty purchase order scope'
                $null = Check 'Missing purchase order' "$orderApi/9223372036854775807" 404 $true
            }
            $null = Check 'Financial purchase order selector denied' "${orderApi}?sort=unitPrice,asc" 400 $true
            $null = Check 'Invalid purchase order page size denied' "${orderApi}?size=101" 400 $true
            if ($Phase -in @('75','76','77','78','81','82','83','84','85','86','87','88','89')) {
                $null = Check 'Missing fulfillment order' $fulfillmentProbe 404 $true
                $null = Check 'Invalid fulfillment page size' "${fulfillmentProbe}?size=101" 400 $true
                $null = Check 'Unsupported financial fulfillment selector' "${fulfillmentProbe}?sort=verifiedAcquisitionValue" 400 $true
                if ($Phase -in @('76','77','78','81','82','83','84','85','86','87','88','89')) {
                    $null = Check 'Fractional draft version denied' "$orderApi/9223372036854775807" 400 $true 'PATCH' '{"version":0.9}'
                }
                if ($purchasePage.content.Count -gt 0) {
                    $null = Check 'Existing scoped fulfillment' "$orderApi/$orderId/fulfillment" 200 $true
                }
            }
            if ($Phase -in @('72','73','74','75','76','77','78','81','82','83','84','85','86','87','88','89')) {
                Require (@('PURCHASE_ORDER_APPROVE','PURCHASE_ORDER_CANCEL' |
                    Where-Object { $me.permissions -notcontains $_ }).Count -eq 0) 'Effective lifecycle grants'
                $missing = "$orderApi/9223372036854775807"
                $null = Check 'Missing order submission' "$missing/submit" 404 $true 'POST' '{"version":0}'
                $null = Check 'Missing order approval' "$missing/approve" 404 $true 'POST' '{"version":0}'
                $null = Check 'Blank cancellation reason denied' "$missing/cancel" 400 $true 'POST' '{"version":0,"reason":" "}'
                $null = Check 'Missing order cancellation' "$missing/cancel" 404 $true 'POST' '{"version":0,"reason":"Missing order verification"}'
            }
        }
        $product = Db 'SELECT min(id) FROM products WHERE deleted_at IS NULL'
        $inactive = Db "SELECT min(id) FROM warehouses WHERE status='INACTIVE' AND deleted_at IS NULL"
        if ($Phase -in @('72','73','74','75','76','77','78','81','82','83','84','85','86','87','88','89') -and $inactive) {
            $null = Check 'Inactive purchase order warehouse denied' "${orderApi}?warehouseId=$inactive" 403 $true
        }
        if ($Phase -in @('73','74','75','76','77','78','81','82','83','84','85','86','87','88','89')) {
            $receiptApi = '/api/v1/goods-receipts'
            Require (@('GOODS_RECEIPT_CREATE','GOODS_RECEIPT_READ','GOODS_RECEIPT_UPDATE','GOODS_RECEIPT_APPROVE','BATCH_MANAGE' |
                Where-Object { $me.permissions -notcontains $_ }).Count -eq 0) 'Effective receipt and batch registration grants'
            $receiptPage = (Check 'Authorized goods receipt list' $receiptApi 200 $true).data
            CheckFields $receiptPage @('content','page','size','totalElements') 'goods receipt page'
            if ($receiptPage.content.Count -gt 0) {
                $receiptId = [long]$receiptPage.content[0].id
                $detail = (Check 'Authorized goods receipt detail' "$receiptApi/$receiptId" 200 $true).data
                CheckFields $detail @('receipt','lines','packagingReviewRequired') 'goods receipt detail'
            } else {
                Require ($receiptPage.totalElements -eq 0) 'Empty authorized goods receipt scope'
                $null = Check 'Missing goods receipt' "$receiptApi/9223372036854775807" 404 $true
            }
            if ($inactive) {
                $null = Check 'Inactive goods receipt warehouse denied' "${receiptApi}?warehouseId=$inactive" 403 $true
            }
            $null = Check 'Financial goods receipt selector denied' "${receiptApi}?sort=baseUnitCost,desc" 400 $true
            $null = Check 'Invalid batch warehouse input denied' "$api/batches" 400 $true 'POST' '{"warehouseId":0,"productId":1,"batchNumber":"probe"}'
            $null = Check 'Missing receipt source denied' $receiptApi 404 $true 'POST' '{"purchaseOrderId":9223372036854775807}'
            if ($Phase -in @('74','75','76','77','78','81','82','83','84','85','86','87','88','89')) {
                Require ($me.permissions -contains 'GOODS_RECEIPT_COMPLETE') 'Effective receipt completion grant'
                $postProbe = "$receiptApi/9223372036854775807/post"
                $null = Check 'Missing posting UUID denied' $postProbe 400 $true 'POST' '{"version":0}'
                $null = Check 'Missing posting receipt' $postProbe 404 $true 'POST' '{"version":0}' $postingHeaders
            }
        }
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
        if ($inactive) { $null = Check 'Inactive warehouse denied' "$api/balances?warehouseId=$inactive" 403 $true }
        $null = Check 'Invalid page size denied' "$api/batches?size=101" 400 $true
        $null = Check 'Financial balance sort denied' "$api/balances?sort=unitCost,asc" 400 $true
        $null = Check 'Financial availability filter denied' "$api/availability?productId=$product&inventoryValue=0" 400 $true
        $null = Check 'Financial batch filter denied' "$api/batches?unitCost=0" 400 $true
        if ($Phase -ne '63') {
            $null = Check 'Public reservation mutation unavailable' "$api/reservations" 404 $true 'POST'
        }
        if ($Phase -in @('65','66','67','68','71','72','73','74','75','76','77','78','81','82','83','84','85','86','87','88','89')) {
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
            if ($inactive) { $null = Check 'Inactive warehouse movement denied' "$api/movements?warehouseId=$inactive" 403 $true }
            $null = Check 'Unpaired movement bound denied' "$api/movements?postedFrom=2025-01-01T00:00:00Z" 400 $true
            $null = Check 'Financial movement sort denied' "$api/movements?sort=unitCost,desc" 400 $true
            $null = Check 'Financial movement filter denied' "$api/movements?valueDelta=0" 400 $true
        }
        if ($Phase -in @('66','67','68','71','72','73','74','75','76','77','78','81','82','83','84','85','86','87','88','89')) {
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
            if ($inactive) { $null = Check 'Inactive warehouse valuation denied' "$api/valuations?warehouseId=$inactive" 403 $true }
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
            if ($Phase -in @('66','67','68','71','72','73','74','75','76','77','78','81','82','83','84','85','86','87','88','89')) {
                $null = Check 'Revoked bearer denied valuation' "$api/valuations" 401 $true
            }
            if ($purchasing) {
                $null = Check 'Revoked bearer denied purchase orders' '/api/v1/purchase-orders' 401 $true
            }
            if ($Phase -in @('73','74','75','76','77','78','81','82','83','84','85','86','87','88','89')) {
                $null = Check 'Revoked bearer denied goods receipts' '/api/v1/goods-receipts' 401 $true
            }
            if ($Phase -in @('74','75','76','77','78','81','82','83','84','85','86','87','88','89')) {
                $null = Check 'Revoked bearer denied posting' $postProbe 401 $true 'POST' '{"version":0}' $postingHeaders
            }
            if ($Phase -in @('75','76','77','78','81','82','83','84','85','86','87','88','89')) {
                $null = Check 'Revoked bearer denied fulfillment' $fulfillmentProbe 401 $true
            }
            if ($sales) {
                $null = Check 'Revoked bearer denied sales orders' '/api/v1/sales-orders' 401 $true
            }
            if ($Phase -in @('83','84','85','86','87','88','89')) {
                $null = Check 'Revoked bearer denied sales allocations' '/api/v1/sales-orders/9223372036854775807/reservations' 401 $true
            }
            if ($Phase -in @('84','85','86','87','88','89')) { $null = Check 'Revoked bearer denied goods issues' $issueApi 401 $true }
            if ($Phase -in @('86','87','88','89')) { $null = Check 'Revoked bearer denied sales fulfillment' $salesFulfillment 401 $true }
            if ($Phase -in @('85','86','87','88','89')) { $null = Check 'Revoked bearer denied Goods Issue posting' $issuePostProbe 401 $true 'POST' '{"version":0}' $issuePostKey }
            $step = 'Verification session family'
            Require ($family -and (Db "SELECT count(*) FILTER (WHERE revoked_at IS NOT NULL),count(*) FILTER (WHERE revoked_at IS NULL) FROM refresh_tokens WHERE user_id=20 AND family_id='$family'::uuid") -ceq
                '1|0') 'New verification session family revoked'
        } catch { $result = 1; Record "FAIL $step" }
        Remove-Variable token -ErrorAction SilentlyContinue
    }
    try {
        $step = 'Business data preservation'
        Require ($state -and ((@(BusinessState) -join ',') -ceq ($state -join ','))) 'Persistent business fingerprints unchanged'
        if ($Phase -in @('84','85','86','87','88','89')) {
            Require ((ClaimState) -ceq $claimState) 'V34 trusted claims and redemption state unchanged'
        }
        Require ((Check 'Final health' '/actuator/health' 200).status -eq 'UP') 'Final backend UP'
    } catch { $result = 1; Record "FAIL $step" }
}
if ($verificationClient) { $verificationClient.Dispose() }
if ($result -ne 0) { Record 'RESULT FAIL' }
elseif ($PreflightOnly) { Record 'PREFLIGHT PASS (authentication still pending)' }
else { Record 'RESULT PASS' }
exit $result

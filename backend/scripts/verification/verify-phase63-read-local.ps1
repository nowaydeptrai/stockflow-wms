param([switch]$PreflightOnly, [switch]$CaptureMigrationBaseline, [ValidateSet('63','64','65','66','67','68','71','72','73','74','75','76','77','78','81','82','83','84','85','86','87','88','89','91','92','93','94','95','96','97','98','99','101','102','103','104','111','112','113','114','115','116','117','118')][string]$Phase = '63', [string]$StocktakingNewmanModule)

$ErrorActionPreference = 'Stop'
$ProgressPreference = 'SilentlyContinue'
$base = 'http://127.0.0.1:8080'
$api = '/api/v1/inventory'
$backend = (Resolve-Path (Join-Path $PSScriptRoot '../..')).Path
$run = "P$Phase-" + [guid]::NewGuid().ToString('N').Substring(0, 12).ToUpperInvariant()
$sales = $Phase -in @('81','82','83','84','85','86','87','88','89','91','92','93','94','95','96','97','98','99','101','102','103','104','111','112','113','114','115','116','117','118')
$purchasing = $Phase -in @('71','72','73','74','75','76','77','78','81','82','83','84','85','86','87','88','89','91','92','93','94','95','96','97','98','99','101','102','103','104','111','112','113','114','115','116','117','118')
$task = if ($Phase -in @('111','112','113','114','115','116','117','118')) { 'task11' } elseif ($Phase -in @('101','102','103','104','111','112','113','114','115','116','117','118')) { 'task10' } elseif ($Phase -in @('91','92','93','94','95','96','97','98','99','101','102','103','104','111','112','113','114','115','116','117','118')) { 'task9' } elseif ($sales) { 'task8' } elseif ($purchasing) { 'task7' } else { 'task6' }
$log = Join-Path $backend "logs/$task-phase$Phase-$run.log"
$migration = if ($Phase -in @('102','103','104','111','112','113','114','115','116','117','118')) { 42 } elseif ($Phase -eq '101') { 41 } elseif ($Phase -in @('95','96','97','98','99','101','102','103','104','111','112','113','114','115','116','117','118')) { 40 } elseif ($Phase -in @('94','95','96','97','98','99','101','102','103','104','111','112','113','114','115','116','117','118')) { 39 } elseif ($Phase -in @('93','94','95','96','97','98','99','101','102','103','104','111','112','113','114','115','116','117','118')) { 38 } elseif ($Phase -in @('92','93','94','95','96','97','98','99','101','102','103','104','111','112','113','114','115','116','117','118')) { 37 } elseif ($Phase -eq '91') { 36 } elseif ($Phase -in @('85','86','87','88','89','91','92','93','94','95','96','97','98','99','101','102','103','104','111','112','113','114','115','116','117','118')) { 35 } elseif ($Phase -eq '84') { 34 } elseif ($Phase -in @('82','83')) { 33 } elseif ($sales) { 32 } elseif ($Phase -eq '63') { 26 } elseif ($Phase -eq '71') { 28 } elseif ($Phase -eq '72') { 29 } elseif ($Phase -eq '73') { 30 } elseif ($Phase -in @('74','75','76','77','78','81','82','83','84','85','86','87','88','89','91','92','93','94','95','96','97','98','99','101','102','103','104','111','112','113','114','115','116','117','118')) { 31 } else { 27 }
$tableCount = if ($Phase -in @('102','103','104','111','112','113','114','115','116','117','118')) { 48 } elseif ($Phase -eq '101') { 45 } elseif ($Phase -in @('95','96','97','98','99','101','102','103','104','111','112','113','114','115','116','117','118')) { 43 } elseif ($Phase -in @('93','94','95','96','97','98','99','101','102','103','104','111','112','113','114','115','116','117','118')) { 42 } elseif ($Phase -in @('85','86','87','88','89','91','92','93','94','95','96','97','98','99','101','102','103','104','111','112','113','114','115','116','117','118')) { 41 } elseif ($Phase -eq '63') { 38 } elseif ($Phase -in @('74','75','76','77','78','81','82','83','84','85','86','87','88','89','91','92','93','94','95','96','97','98','99','101','102','103','104','111','112','113','114','115','116','117','118')) { 40 } else { 39 }
$permissionCount = if ($Phase -in @('102','103','104','111','112','113','114','115','116','117','118')) { 76 } elseif ($Phase -eq '101') { 75 } elseif ($Phase -in @('94','95','96','97','98','99','101','102','103','104','111','112','113','114','115','116','117','118')) { 72 } elseif ($sales) { 71 } elseif ($purchasing) { 69 } else { 67 }
$inventoryTables = @('batches','stock_balances','stock_movements','stock_reservations',
                     'inventory_valuations','stock_posting_evidence','inventory_valuation_currency')
if ($Phase -ne '63') { $inventoryTables += 'stock_reservation_operations' }
$fingerprintTables = $inventoryTables
if ($purchasing) {
    $fingerprintTables += @('purchase_orders','purchase_order_items','goods_receipts','goods_receipt_items','document_sequences')
}
if ($Phase -in @('74','75','76','77','78','81','82','83','84','85','86','87','88','89','91','92','93','94','95','96','97','98','99','101','102','103','104','111','112','113','114','115','116','117','118')) {
    $fingerprintTables += 'goods_receipt_posting_operations'
}
if ($sales) {
    $fingerprintTables += @('sales_orders','sales_order_items','goods_issues','goods_issue_items')
}
if ($Phase -in @('85','86','87','88','89','91','92','93','94','95','96','97','98','99','101','102','103','104','111','112','113','114','115','116','117','118')) { $fingerprintTables += 'goods_issue_posting_operations' }
if ($Phase -in @('91','92','93','94','95','96','97','98','99','101','102','103','104','111','112','113','114','115','116','117','118')) {
    $fingerprintTables += @('stock_transfers','stock_transfer_items','stock_adjustments','stock_adjustment_items')
}
if ($Phase -in @('93','94','95','96','97','98','99','101','102','103','104','111','112','113','114','115','116','117','118')) { $fingerprintTables += 'stock_transfer_posting_operations' }
if ($Phase -in @('95','96','97','98','99','101','102','103','104','111','112','113','114','115','116','117','118')) { $fingerprintTables += 'stock_adjustment_posting_operations' }
$token = $null
$state = $null
$family = $null
$result = 0
$step = 'Preflight'
$verificationClient = $null
if ($Phase -in @('87','88','89','91','92','93','94','95','96','97','98','99','101','102','103','104','111','112','113','114','115','116','117','118')) {
    Add-Type -AssemblyName System.Net.Http
    $handler = [System.Net.Http.HttpClientHandler]::new()
    $handler.AllowAutoRedirect = $false
    $handler.UseProxy = $false
    $verificationClient = [System.Net.Http.HttpClient]::new($handler)
    $verificationClient.Timeout = [TimeSpan]::FromSeconds(12)
}

function Record([string]$message) {
    for ($attempt = 0; $attempt -lt 5; $attempt++) {
        try {
            [IO.File]::AppendAllText($log, $message + [Environment]::NewLine, [Text.UTF8Encoding]::new($false))
            break
        } catch {
            $cause = $_.Exception.GetBaseException()
            if ($cause -isnot [IO.IOException] -or $attempt -eq 4) { throw }
            Start-Sleep -Milliseconds 80
        }
    }
    Write-Host $message
}

function Require([bool]$passed, [string]$message) {
    if (-not $passed) { throw 'Verification assertion failed' }
    Record "PASS $message"
}

function Db([string]$sql) {
    $execOptions = if ($Phase -in @('116','117','118')) { @('--env','PGOPTIONS=-c default_transaction_read_only=on') } else { @() }
    $value = & docker.exe exec @execOptions stockflow-db psql -X -qAt -v ON_ERROR_STOP=1 -U stockflow -d stockflow -c $sql 2>$null
    if ($LASTEXITCODE -ne 0) { throw 'PostgreSQL verification failed' }
    $value
}

$script:skippedBusinessWrites = 0
function Check([string]$label, [string]$path, [int]$expected, [bool]$authenticated = $false,
               [string]$method = 'GET', [string]$body = '', [hashtable]$extraHeaders = @{}) {
    if ($Phase -in @('116','117','118') -and $method -ne 'GET' -and
        ($method -ne 'POST' -or $path -notin @('/api/v1/auth/login','/api/v1/auth/logout'))) {
        if ($expected -lt 400) { throw 'This phase permits only read-only business requests' }
        $script:skippedBusinessWrites++
        return
    }
    $script:step = $label
    if ($Phase -in @('87','88','89','91','92','93','94','95','96','97','98','99','101','102','103','104','111','112','113','114','115','116','117','118')) {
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
                if ($Phase -in @('117','118') -and $status -ne $expected) { Record "$label returned HTTP $status rather than $expected" }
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

function BusinessState([switch]$V38Compatible, [switch]$V39Compatible) {
    foreach ($table in $fingerprintTables) {
        if ($V39Compatible -and $table -eq 'stock_adjustment_posting_operations') { continue }
        $projection = 'to_jsonb(t)'
        if ($Phase -in @('84','85','86','87','88','89','91','92','93','94','95','96','97','98','99','101','102','103','104','111','112','113','114','115','116','117','118')) {
            if ($table -eq 'goods_issues') { $projection += " - ARRAY['trusted_claims','supported_order_id']" }
            if ($table -eq 'goods_issue_items') {
                $projection += " - ARRAY['reservation_id','live_claim','entered_unit_id','base_unit_id','entered_quantity','conversion_id','conversion_version','conversion_factor','conversion_direction']"
            }
        }
        if ($V38Compatible) {
            if ($table -eq 'stock_adjustments') {
                $projection += " - ARRAY['supported_workflow','document_date','submitted_by','submitted_at','cancelled_by','cancelled_at','cancellation_reason']"
            }
            if ($table -eq 'stock_adjustment_items') {
                $projection += " - ARRAY['direction','base_quantity','evidence_reference','positive_unit_cost','currency','entered_unit_id','base_unit_id','entered_quantity','conversion_id','conversion_version','conversion_direction','conversion_factor']"
            }
        }
        Db "SELECT '$table',count(*),md5(coalesce(string_agg(row_hash,'' ORDER BY row_hash),'')) FROM (SELECT md5(($projection)::text) AS row_hash FROM $table t) s"
    }
}

function StocktakingState([switch]$ExcludeRecountColumn) {
    foreach ($table in @('stocktaking_sessions','stocktaking_coordinates')) {
        $projection = if ($ExcludeRecountColumn -and $table -eq 'stocktaking_coordinates') {
            "to_jsonb(t) - 'previous_coordinate_id'"
        } else { 'to_jsonb(t)' }
        Db "SELECT '$table',count(*),md5(coalesce(string_agg(md5(($projection)::text),'' ORDER BY id),'')) FROM $table t"
    }
    Db "SELECT 'stocktaking_audit',count(*),md5(coalesce(string_agg(to_jsonb(a)::text,'' ORDER BY id),'')) FROM audit_logs a WHERE entity_type='STOCKTAKING_SESSION'"
}

function CountCorrectionState {
    foreach ($table in @('stocktaking_variance_reviews','stocktaking_corrections','stocktaking_closures')) {
        Db "SELECT '$table',count(*),md5(coalesce(string_agg(row_hash,'' ORDER BY row_hash),'')) FROM (SELECT md5(to_jsonb(t)::text) AS row_hash FROM $table t) s"
    }
}

function ClaimState {
    Db "SELECT (SELECT md5(coalesce(string_agg(to_jsonb(g)::text,'' ORDER BY id),'')) FROM goods_issues g WHERE trusted_claims),(SELECT md5(coalesce(string_agg(to_jsonb(i)::text,'' ORDER BY id),'')) FROM goods_issue_items i WHERE reservation_id IS NOT NULL),(SELECT count(*) FROM audit_logs WHERE entity_type='GOODS_ISSUE_PRESELECTION')"
}

function TransferAuditState {
    Db "SELECT count(*),md5(coalesce(string_agg(to_jsonb(a)::text,'' ORDER BY id),'')) FROM audit_logs a WHERE entity_type='STOCK_TRANSFER'"
}

function AdjustmentAuditState {
    Db "SELECT count(*),md5(coalesce(string_agg(to_jsonb(a)::text,'' ORDER BY id),'')) FROM audit_logs a WHERE entity_type='STOCK_ADJUSTMENT'"
}

function MigrationState {
    $business = switch ($Phase) {
        '96' { @(BusinessState) }
        '97' { @(BusinessState) }
        '98' { @(BusinessState) }
        '99' { @(BusinessState) }
        '101' { @(BusinessState) }
        '102' { @(BusinessState) }
        '103' { @(BusinessState) }
        '104' { @(BusinessState) }
        { $_ -in @('111','112','113','114','115','116','117','118') } { @(BusinessState) }
        '95' { @(BusinessState -V39Compatible) }
        default { @(BusinessState -V38Compatible) }
    }
    if ($business.Count -ne $baselineFingerprintCount) { throw 'Unexpected baseline business fingerprint count' }
    $business
    "V34|$(ClaimState)"
    "transfer_audit|$(TransferAuditState)"
    "adjustment_audit|$(AdjustmentAuditState)"
    if ($Phase -eq '102') {
        if ($CaptureMigrationBaseline) { StocktakingState } else { StocktakingState -ExcludeRecountColumn }
    }
    if ($Phase -in @('103','104','111','112','113','114','115','116','117','118')) {
        StocktakingState
        CountCorrectionState
    }
}

function CheckFields($row, [string[]]$fields, [string]$label) {
    $script:step = "$label field allowlist"
    Require ((@($row.PSObject.Properties.Name | Sort-Object) -join '|') -ceq
             (@($fields | Sort-Object) -join '|')) "$label field allowlist"
}

$priorMigration = if ($Phase -in @('103','104','111','112','113','114','115','116','117','118')) { 42 } elseif ($Phase -eq '102') { 41 } elseif ($Phase -eq '101') { 40 } elseif ($Phase -in @('96','97','98','99','101','102','103','104','111','112','113','114','115','116','117','118')) { $migration } else { $migration - 1 }
$baselineFingerprintCount = if ($Phase -in @('96','97','98','99','101','102','103','104','111','112','113','114','115','116','117','118')) { 25 } else { 24 }
$migrationBaseline = Join-Path $backend "logs/$task-phase$Phase-v$priorMigration-fingerprints.log"
if ($CaptureMigrationBaseline) {
    if ($Phase -notin @('94','95','96','97','98','99','101','102','103','104','111','112','113','114','115','116','117','118')) { throw 'Migration baseline capture requires Phase 94 through 99 or 101 through 104' }
    if ((Db "SELECT current_database(),count(*),max(version::int),bool_and(success) FROM flyway_schema_history") -cne "stockflow|$priorMigration|$priorMigration|t") {
        throw "Phase $Phase migration baseline requires persistent V$priorMigration"
    }
    MigrationState | Set-Content -LiteralPath $migrationBaseline -Encoding ASCII
    Write-Host "Captured $baselineFingerprintCount V$priorMigration fingerprints, V34 state, transfer audit and adjustment audit"
    exit 0
}

if ($Phase -in @('111','112','113','114','115','116','117','118')) { Record "Phase 11.$($Phase.Substring(2)) run $run" } elseif ($Phase -eq '104') { Record "Phase 10.4 run $run" } elseif ($Phase -eq '103') { Record "Phase 10.3 run $run" } elseif ($Phase -eq '102') { Record "Phase 10.2 run $run" } elseif ($Phase -eq '101') { Record "Phase 10.1 run $run" } elseif ($Phase -in @('91','92','93','94','95','96','97','98','99','101','102','103','104','111','112','113','114','115','116','117','118')) { Record "Phase 9.$($Phase.Substring(1)) run $run" } elseif ($sales) { Record "Phase 8.$($Phase.Substring(1)) run $run" } elseif ($purchasing) { Record "Phase 7.$($Phase.Substring(1)) run $run" } else { Record "Phase 6.$($Phase.Substring(1)) run $run" }
Record "Sanitized log $log"
try {
    Require ((Check 'Initial loopback health' '/actuator/health' 200).status -eq 'UP') 'Initial backend UP'
    $null = Check 'Anonymous inventory access' "$api/balances" 401
    if ($Phase -in @('66','67','68','71','72','73','74','75','76','77','78','81','82','83','84','85','86','87','88','89','91','92','93','94','95','96','97','98','99','101','102','103','104','111','112','113','114','115','116','117','118')) {
        $null = Check 'Anonymous valuation access' "$api/valuations" 401
    }
    if ($purchasing) {
        $null = Check 'Anonymous purchase order access' '/api/v1/purchase-orders' 401
    }
    if ($Phase -in @('72','73','74','75','76','77','78','81','82','83','84','85','86','87','88','89','91','92','93','94','95','96','97','98','99','101','102','103','104','111','112','113','114','115','116','117','118')) {
        $null = Check 'Anonymous purchase order submission denied' '/api/v1/purchase-orders/9223372036854775807/submit' 401 $false 'POST' '{"version":0}'
    }
    if ($Phase -in @('73','74','75','76','77','78','81','82','83','84','85','86','87','88','89','91','92','93','94','95','96','97','98','99','101','102','103','104','111','112','113','114','115','116','117','118')) {
        $null = Check 'Anonymous goods receipt access' '/api/v1/goods-receipts' 401
        $null = Check 'Anonymous batch registration denied' "$api/batches" 401 $false 'POST' '{"warehouseId":1,"productId":1,"batchNumber":"probe"}'
    }
    if ($Phase -in @('74','75','76','77','78','81','82','83','84','85','86','87','88','89','91','92','93','94','95','96','97','98','99','101','102','103','104','111','112','113','114','115','116','117','118')) {
        $postProbe = '/api/v1/goods-receipts/9223372036854775807/post'
        $postingHeaders = @{'Idempotency-Key' = [guid]::NewGuid().ToString()}
        $null = Check 'Anonymous posting denied' $postProbe 401 $false 'POST' '{"version":0}' $postingHeaders
    }
    if ($Phase -in @('75','76','77','78','81','82','83','84','85','86','87','88','89','91','92','93','94','95','96','97','98','99','101','102','103','104','111','112','113','114','115','116','117','118')) {
        $fulfillmentProbe = '/api/v1/purchase-orders/9223372036854775807/fulfillment'
        $null = Check 'Anonymous fulfillment denied' $fulfillmentProbe 401
    }
    if ($sales) {
        $null = Check 'Anonymous sales order denied' '/api/v1/sales-orders' 401
        if ($Phase -in @('82','83','84','85','86','87','88','89','91','92','93','94','95','96','97','98','99','101','102','103','104','111','112','113','114','115','116','117','118')) {
            $null = Check 'Anonymous sales submission denied' '/api/v1/sales-orders/9223372036854775807/submit' 401 $false 'POST' '{"version":0}'
        }
    }
    if ($Phase -in @('83','84','85','86','87','88','89','91','92','93','94','95','96','97','98','99','101','102','103','104','111','112','113','114','115','116','117','118')) {
        $null = Check 'Anonymous sales allocations denied' '/api/v1/sales-orders/9223372036854775807/reservations' 401
    }
    if ($Phase -in @('84','85','86','87','88','89','91','92','93','94','95','96','97','98','99','101','102','103','104','111','112','113','114','115','116','117','118')) {
        $issueApi = '/api/v1/goods-issues'
        $issueProbe = "$issueApi/9223372036854775807"
        $selectionProbe = '/api/v1/sales-orders/9223372036854775807/reservations/9223372036854775807/preselection'
        $null = Check 'Anonymous goods issues denied' $issueApi 401
        $null = Check 'Anonymous preselection denied' $selectionProbe 401 $false 'POST' '{"recipientUserId":20}'
    }
    if ($Phase -in @('86','87','88','89','91','92','93','94','95','96','97','98','99','101','102','103','104','111','112','113','114','115','116','117','118')) {
        $salesFulfillment = '/api/v1/sales-orders/9223372036854775807/fulfillment'
        $null = Check 'Anonymous sales fulfillment denied' $salesFulfillment 401
    }
    if ($Phase -in @('85','86','87','88','89','91','92','93','94','95','96','97','98','99','101','102','103','104','111','112','113','114','115','116','117','118')) {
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
        $loopbackJar = (Resolve-Path (Join-Path $backend "logs/$task-phase$runtimePhase-loopback.jar")).Path
        Require ($serverProcess.CommandLine.Contains($loopbackJar) -and
                 (Get-FileHash -LiteralPath $testedJar).Hash -ceq (Get-FileHash -LiteralPath $loopbackJar).Hash) 'Tested JAR owns loopback and SHA-256 matches'
        $bootLog = Join-Path $backend "logs/$task-phase$runtimePhase-backend.out.log"
        Require ((Select-String -LiteralPath $bootLog "Successfully validated $migration migrations" -Quiet) -and
                 (Select-String -LiteralPath $bootLog 'Initialized JPA EntityManagerFactory' -Quiet)) "Flyway V$migration and Hibernate startup validation"
        if ($Phase -in @('87','88','89','91','92','93','94','95','96','97','98','99','101','102','103','104','111','112','113','114','115','116','117','118')) {
            $routeReport = Join-Path $backend 'target/surefire-reports/TEST-com.nguyentandung.stockflow.wms.SecurityIntegrationTests.xml'
            [xml]$routeResults = Get-Content -LiteralPath $routeReport -Raw
            $routeCase = @($routeResults.SelectNodes('/testsuite/testcase[@name="productionApiHandlersDependOnApplicationServicesAndExposeTheExpectedRoutes"]'))
            $businessEndpoints = if ($Phase -in @('115','116','117','118')) { 134 } elseif ($Phase -eq '114') { 133 } elseif ($Phase -eq '113') { 132 } elseif ($Phase -eq '112') { 129 } elseif ($Phase -eq '111') { 127 } elseif ($Phase -in @('103','104','111','112','113','114','115','116','117','118')) { 124 } elseif ($Phase -eq '102') { 122 } elseif ($Phase -eq '101') { 116 } elseif ($Phase -in @('96','97','98','99','101','102','103','104','111','112','113','114','115','116','117','118')) { 111 } elseif ($Phase -in @('95','96','97','98','99','101','102','103','104','111','112','113','114','115','116','117','118')) { 109 } elseif ($Phase -in @('94','95','96','97','98','99','101','102','103','104','111','112','113','114','115','116','117','118')) { 108 } elseif ($Phase -in @('93','94','95','96','97','98','99','101','102','103','104','111','112','113','114','115','116','117','118')) { 101 } elseif ($Phase -in @('92','93','94','95','96','97','98','99','101','102','103','104','111','112','113','114','115','116','117','118')) { 100 } elseif ($Phase -eq '91') { 97 } else { 93 }
            Require ($routeCase.Count -eq 1 -and -not $routeCase[0].SelectSingleNode('failure|error|skipped')) "Tested runtime mapping inventory has $businessEndpoints business endpoints"
            if ($Phase -eq '118') {
                Require ($routeCase[0].InnerText.Contains('PHASE118 mapping inventory: 134 business endpoints, 154 v1 handlers, 10 reporting mappings')) 'Observed Phase 118 runtime mapping counts'
                $suite = Join-Path $backend 'target/surefire-reports/TEST-com.nguyentandung.stockflow.wms.SalesOrderIntegrationTests.xml'
                [xml]$journey = Get-Content -LiteralPath $suite -Raw
                $case = @($journey.SelectNodes('/testsuite/testcase[starts-with(@name,"phase118")]'))
                Require ($case.Count -eq 1 -and -not $case[0].SelectSingleNode('failure|error|skipped')) 'Integrated Phase 118 reporting journey passed'
            }
            if ($Phase -eq '104') {
                $journeyReport = Join-Path $backend 'target/surefire-reports/TEST-com.nguyentandung.stockflow.wms.SalesOrderIntegrationTests.xml'
                [xml]$journeyResults = Get-Content -LiteralPath $journeyReport -Raw
                $journeys = @($journeyResults.SelectNodes('/testsuite/testcase[starts-with(@name,"phase104")]'))
                Require ($journeys.Count -eq 2 -and @($journeys | Where-Object { $_.SelectSingleNode('failure|error|skipped') }).Count -eq 0) 'Integrated count journey and performance tests passed'
            }
            if ($Phase -in @('98','99')) {
                $scheduleReport = Join-Path $backend 'target/surefire-reports/TEST-com.nguyentandung.stockflow.wms.SalesOrderIntegrationTests.xml'
                [xml]$scheduleResults = Get-Content -LiteralPath $scheduleReport -Raw
                $schedules = @($scheduleResults.SelectNodes('/testsuite/testcase[starts-with(@name,"phase98")]'))
                Require ($schedules.Count -eq 10 -and @($schedules | Where-Object { $_.SelectSingleNode('failure|error|skipped') }).Count -eq 0) 'All ten Phase 98 PostgreSQL schedule and rollback regressions passed'
                if ($Phase -eq '99') {
                    $finalCases = @($scheduleResults.SelectNodes('/testsuite/testcase[starts-with(@name,"phase99")]'))
                    Require ($finalCases.Count -eq 2 -and @($finalCases | Where-Object { $_.SelectSingleNode('failure|error|skipped') }).Count -eq 0) 'Phase 99 integrated journeys and benchmark regressions passed'
                }
            }
        }
        $issuePostProbe = "$issueProbe/post"
        $issuePostKey = @{'Idempotency-Key' = [guid]::NewGuid().ToString()}
        $null = Check 'Anonymous Goods Issue posting denied' $issuePostProbe 401 $false 'POST' '{"version":0}' $issuePostKey
    }
    $step = 'PostgreSQL identity and schema'
    if ($Phase -in @('91','92','93','94','95','96','97','98','99','101','102','103','104','111','112','113','114','115','116','117','118')) {
        $transferApi = '/api/v1/stock-transfers'
        $null = Check 'Anonymous transfer list denied' $transferApi 401
        if ($Phase -in @('92','93','94','95','96','97','98','99','101','102','103','104','111','112','113','114','115','116','117','118')) {
            $transferSubmitProbe = "$transferApi/9223372036854775807/submit"
            $null = Check 'Anonymous transfer submission denied' $transferSubmitProbe 401 $false 'POST' '{"version":0}'
        }
        if ($Phase -in @('93','94','95','96','97','98','99','101','102','103','104','111','112','113','114','115','116','117','118')) {
            $transferPostProbe = "$transferApi/9223372036854775807/post"
            $transferPostKey = @{'Idempotency-Key' = [guid]::NewGuid().ToString()}
            $null = Check 'Anonymous transfer posting denied' $transferPostProbe 401 $false 'POST' '{"version":0}' $transferPostKey
        }
    }
    if ($Phase -in @('94','95','96','97','98','99','101','102','103','104','111','112','113','114','115','116','117','118')) {
        $adjustmentApi = '/api/v1/stock-adjustments'
        $missingAdjustment = "$adjustmentApi/9223372036854775807"
        $null = Check 'Anonymous adjustment list denied' $adjustmentApi 401
        $null = Check 'Anonymous adjustment submission denied' "$missingAdjustment/submit" 401 $false 'POST' '{"version":0}'
        if ($Phase -in @('95','96','97','98','99','101','102','103','104','111','112','113','114','115','116','117','118')) {
            $adjustmentPostKey = @{'Idempotency-Key' = [guid]::NewGuid().ToString()}
            $adjustmentPostProbe = "$missingAdjustment/post"
            $null = Check 'Anonymous adjustment posting denied' $adjustmentPostProbe 401 $false 'POST' '{"version":0}' $adjustmentPostKey
        }
    }
    if ($Phase -in @('96','97','98','99','101','102','103','104','111','112','113','114','115','116','117','118')) {
        $transferReconciliation = "$transferApi/9223372036854775807/reconciliation"
        $adjustmentReconciliation = "$missingAdjustment/reconciliation"
        $null = Check 'Anonymous transfer reconciliation denied' $transferReconciliation 401
        $null = Check 'Anonymous adjustment reconciliation denied' $adjustmentReconciliation 401
    }
    $binding = @(& docker.exe port stockflow-db 5432/tcp 2>$null)
    Require ($LASTEXITCODE -eq 0 -and @($binding -match ':5432$').Count -gt 0) 'Persistent PostgreSQL host port 5432'
    Require ((Db "SELECT current_database(),current_setting('port'),count(*),max(version::int),bool_and(success) FROM flyway_schema_history") -ceq
             "stockflow|5432|$migration|$migration|t") "Persistent stockflow V$migration with $migration successful migrations"
    Require ((Db "SELECT (SELECT count(*) FROM information_schema.tables WHERE table_schema='public' AND table_type='BASE TABLE' AND table_name<>'flyway_schema_history'),(SELECT count(*) FROM roles),(SELECT count(*) FROM permissions)") -ceq
             "$tableCount|6|$permissionCount") "$tableCount application tables, six roles and $permissionCount permissions"
    Require ((Db "SELECT count(*) FROM users u JOIN user_roles ur ON ur.user_id=u.id JOIN roles r ON r.id=ur.role_id WHERE u.id=20 AND u.username='admin' AND u.status='ACTIVE' AND u.deleted_at IS NULL AND r.code='ADMIN'") -ceq
             '1') 'Expected administrator ID 20'
    if ($Phase -in @('84','85','86','87','88','89','91','92','93','94','95','96','97','98','99','101','102','103','104','111','112','113','114','115','116','117','118')) {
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
    if ($Phase -in @('85','86','87','88','89','91','92','93','94','95','96','97','98','99','101','102','103','104','111','112','113','114','115','116','117','118')) {
        Require ((Db "SELECT string_agg(r.code,',' ORDER BY r.code) FROM role_permissions rp JOIN roles r ON r.id=rp.role_id JOIN permissions p ON p.id=rp.permission_id WHERE p.code='GOODS_ISSUE_COMPLETE'") -ceq
            'ADMIN,STOREKEEPER,WAREHOUSE_MANAGER') 'Persistent Goods Issue completion grant matrix'
    }
    if ($Phase -in @('101','102','103','104','111','112','113','114','115','116','117','118')) {
        $stocktakingApi = '/api/v1/stocktaking-sessions'
        $missingCount = "$stocktakingApi/9223372036854775807"
        $null = Check 'Anonymous stocktaking denied' $missingCount 401
        Require ((Db 'SELECT count(*) FROM stocktaking_sessions WHERE id=9223372036854775807') -ceq '0') 'Missing stocktaking probe confirmed'
        $countState = @(StocktakingState)
        Require ($countState.Count -eq 3) 'Captured separate stocktaking and count audit fingerprints'
        foreach ($entry in $countState) { Record "Phase 101 fingerprint $entry" }
        $countGrantMatrix = @(Db "SELECT p.code,string_agg(r.code,',' ORDER BY r.code) FROM role_permissions rp JOIN roles r ON r.id=rp.role_id JOIN permissions p ON p.id=rp.permission_id WHERE p.code IN ('STOCKTAKING_READ','STOCKTAKING_ENTRY','STOCKTAKING_REVIEW') GROUP BY p.code ORDER BY p.code")
        $expectedCountGrants = @(
            'STOCKTAKING_ENTRY|ADMIN,STOREKEEPER,WAREHOUSE_MANAGER,WAREHOUSE_STAFF',
            'STOCKTAKING_READ|ADMIN,STOREKEEPER,WAREHOUSE_MANAGER,WAREHOUSE_STAFF',
            'STOCKTAKING_REVIEW|ADMIN,WAREHOUSE_MANAGER'
        )
        Require (($countGrantMatrix -join ';') -ceq ($expectedCountGrants -join ';')) 'Persistent stocktaking grant matrix'
        if ($Phase -in @('102','103','104','111','112','113','114','115','116','117','118')) {
            Require ((Db "SELECT string_agg(r.code,',' ORDER BY r.code) FROM role_permissions rp JOIN roles r ON r.id=rp.role_id JOIN permissions p ON p.id=rp.permission_id WHERE p.code='STOCKTAKING_CORRECTION_REPLACE'") -ceq 'ADMIN,WAREHOUSE_MANAGER') 'Persistent correction replacement grant'
            $correctionState = @(CountCorrectionState)
            Require ($correctionState.Count -eq 3) 'Captured three new review, correction and closure fingerprints'
            foreach ($entry in $correctionState) { Record "Phase 102 fingerprint $entry" }
        }
    }
    $state = @(BusinessState)
    Require ($state.Count -eq $fingerprintTables.Count) "Captured $($fingerprintTables.Count) business table fingerprints"
    if ($Phase -in @('91','92','93','94','95','96','97','98','99','101','102','103','104','111','112','113','114','115','116','117','118')) {
        $step = 'V36 transfer draft constraints'
        Require ((Db "SELECT count(*) FROM pg_trigger WHERE NOT tgisinternal AND tgname IN ('stock_transfers_protect_draft_identity','stock_transfer_items_validate_draft_snapshot')") -ceq '2') 'V36 transfer identity and snapshot guards'
        $transferAuditState = TransferAuditState
        if ($Phase -in @('92','93','94','95','96','97','98','99','101','102','103','104','111','112','113','114','115','116','117','118')) {
            Require ((Db "SELECT count(*) FROM pg_trigger WHERE NOT tgisinternal AND tgname IN ('stock_transfers_protect_lifecycle_evidence','stock_transfer_items_protect_frozen')") -ceq '2') 'V37 lifecycle evidence and freeze guards'
        }
        if ($Phase -in @('93','94','95','96','97','98','99','101','102','103','104','111','112','113','114','115','116','117','118')) {
            Require ((Db "SELECT count(*) FROM pg_trigger WHERE tgname IN ('stock_transfer_posting_operations_append_only','supported_transfer_posting_header_commit','supported_transfer_posting_operation_commit','supported_transfer_posting_movement_commit')") -ceq '4') 'V38 immutable replay and deferred posting guards'
            $transferPostingState = @($state | Where-Object { $_ -like 'stock_transfer_posting_operations|*' })
            Require ($transferPostingState.Count -eq 1) 'Captured V38 posting evidence fingerprint'
        }
    }
    if ($Phase -in @('94','95','96','97','98','99','101','102','103','104','111','112','113','114','115','116','117','118')) {
        $step = "V$migration migration preservation"
        Require ((Test-Path -LiteralPath $migrationBaseline) -and
            ((@(MigrationState) -join ',') -ceq ((Get-Content -LiteralPath $migrationBaseline) -join ','))) "V$migration preserved all $baselineFingerprintCount V$priorMigration fingerprints, V34 state and both audit histories"
        Require ((Db "SELECT count(*) FROM pg_trigger WHERE NOT tgisinternal AND tgname IN ('stock_adjustments_protect_lifecycle_evidence','stock_adjustment_items_protect_frozen')") -ceq '2') 'V39 adjustment lifecycle and line freeze guards'
        Require ((Db "SELECT string_agg(r.code,',' ORDER BY r.code) FROM role_permissions rp JOIN roles r ON r.id=rp.role_id JOIN permissions p ON p.id=rp.permission_id WHERE p.code='STOCK_ADJUSTMENT_COST_WRITE'") -ceq 'ADMIN') 'V39 ADMIN-only adjustment cost grant'
        $adjustmentAuditState = AdjustmentAuditState
        if ($Phase -in @('95','96','97','98','99','101','102','103','104','111','112','113','114','115','116','117','118')) {
            Require ((Db "SELECT count(*) FROM pg_trigger WHERE tgname IN ('stock_adjustment_posting_operations_append_only','supported_adjustment_posting_header_commit','supported_adjustment_posting_operation_commit','supported_adjustment_posting_movement_commit')") -ceq '4') 'V40 immutable replay and deferred posting guards'
            $adjustmentPostingState = @($state | Where-Object { $_ -like 'stock_adjustment_posting_operations|*' })
            Require ($adjustmentPostingState.Count -eq 1) 'Captured V40 posting evidence fingerprint'
        }
    }
    $step = 'Record database row inventory'
    foreach ($entry in $state) { $parts = $entry -split '\|'; Record "Rows $($parts[0]) $($parts[1])" }
    if (-not $PreflightOnly) {
        $step = 'Masked administrator sign-in'
        $secret = Read-Host 'Password for existing StockFlow administrator admin' -AsSecureString
        if (-not $secret -or -not $secret.Length) { throw 'Masked prompt cancelled' }
        try {
            if ($Phase -eq '104') {
                $step = 'Complete Task 10 Newman suite'
                Require (-not [string]::IsNullOrWhiteSpace($StocktakingNewmanModule)) 'Local Newman module available'
                $previousEncoding = $OutputEncoding
                try {
                    $OutputEncoding = [Text.UTF8Encoding]::new($false)
                    @{ password = [pscredential]::new('admin', $secret).GetNetworkCredential().Password } |
                        ConvertTo-Json -Compress |
                        & node.exe (Join-Path $backend 'scripts/verification/run-task10-newman.cjs') $StocktakingNewmanModule |
                        ForEach-Object { Record $_ }
                    Require ($LASTEXITCODE -eq 0) 'Newman passed all 19 requests in the complete Task 10 suite'
                } finally {
                    $OutputEncoding = $previousEncoding
                }
            }
            if ($Phase -eq '118') {
                $step = 'Complete Task 11 Newman suite'
                Require (-not [string]::IsNullOrWhiteSpace($StocktakingNewmanModule)) 'Local Newman module available'
                $previousEncoding = $OutputEncoding
                try {
                    $OutputEncoding = [Text.UTF8Encoding]::new($false)
                    @{ password = [pscredential]::new('admin', $secret).GetNetworkCredential().Password } |
                        ConvertTo-Json -Compress |
                        & node.exe (Join-Path $backend 'scripts/verification/run-task11-newman.cjs') $StocktakingNewmanModule |
                        ForEach-Object { Record $_ }
                    Require ($LASTEXITCODE -eq 0) 'Complete Task 11 Newman suite and independent session cleanup'
                } finally { $OutputEncoding = $previousEncoding }
            }
            $token = (Check 'Administrator login' '/api/v1/auth/login' 200 $false 'POST' (
                @{ username = 'admin'; password = [pscredential]::new('admin', $secret).GetNetworkCredential().Password } |
                    ConvertTo-Json -Compress)).data.accessToken
        } finally { $secret.Dispose(); Remove-Variable secret }
        $step = 'Verification session identity'
        $claims = $token.Split('.')[1].Replace('-', '+').Replace('_', '/')
        $claims = $claims.PadRight(($claims.Length + 3) -band (-bnot 3), '=')
        $family = [guid]([Text.Encoding]::UTF8.GetString([Convert]::FromBase64String($claims)) | ConvertFrom-Json).sid
        $me = (Check 'Administrator identity' '/api/v1/auth/me' 200 $true).data
        if ($Phase -in @('101','102','103','104','111','112','113','114','115','116','117','118')) {
            Require (@('STOCKTAKING_READ','STOCKTAKING_ENTRY','STOCKTAKING_REVIEW' |
                       Where-Object { $me.permissions -notcontains $_ }).Count -eq 0) 'Effective stocktaking permissions'
            $null = Check 'Missing stocktaking session' $missingCount 404 $true
            $null = Check 'Fractional stocktaking warehouse rejected' $stocktakingApi 400 $true 'POST' '{"warehouseId":1.5,"mode":"FULL"}'
            $null = Check 'Fractional stocktaking version rejected' "$missingCount/coordinates/1/open" 400 $true 'POST' '{"version":0.5}'
            $null = Check 'Missing stocktaking observation' "$missingCount/coordinates/1/observe" 404 $true 'POST' '{"version":0,"quantity":0,"evidence":"Probe"}'
            if ($Phase -eq '102') {
                Require ($me.permissions -contains 'STOCKTAKING_CORRECTION_REPLACE') 'Effective correction replacement permission'
                $version = '{"version":0}'
                $reason = '{"version":0,"reason":"Persistent probe"}'
                $correctionHeaders = @{ 'Idempotency-Key' = [guid]::NewGuid().ToString() }
                $null = Check 'Missing count review' "$missingCount/coordinates/1/review" 404 $true 'POST' $version
                $null = Check 'Missing count recount' "$missingCount/coordinates/1/recount" 404 $true 'POST' $reason
                $null = Check 'Missing count completion' "$missingCount/complete" 404 $true 'POST' $version
                $null = Check 'Missing count cancellation' "$missingCount/cancel" 404 $true 'POST' $reason
                $null = Check 'Missing count correction' "$missingCount/coordinates/1/correction" 404 $true 'POST' $version $correctionHeaders
                $null = Check 'Missing count replacement' "$missingCount/coordinates/1/replace-correction" 404 $true 'POST' $version $correctionHeaders
                $null = Check 'Zero correction operation ID rejected' "$missingCount/coordinates/1/correction" 400 $true 'POST' $version @{ 'Idempotency-Key' = '00000000-0000-0000-0000-000000000000' }
                $null = Check 'Fractional correction version rejected' "$missingCount/coordinates/1/replace-correction" 400 $true 'POST' '{"version":0.5}' $correctionHeaders
            }
            if ($Phase -in @('103','104','111','112','113','114','115','116','117','118')) {
                Require ($me.permissions -contains 'AUDIT_READ') 'Effective operational audit permission'
                $investigation = "$missingCount/investigation"
                $auditApi = '/api/v1/operational-audit'
                $null = Check 'Missing stocktaking investigation' $investigation 404 $true
                $auditPage = (Check 'Scoped operational audit page' "${auditApi}?limit=1&entityType=STOCKTAKING_SESSION" 200 $true).data
                CheckFields $auditPage @('events','nextBeforeId') 'Operational audit page'
                foreach ($event in $auditPage.events) {
                    Require (@($event.PSObject.Properties.Name | Where-Object {
                        $_ -notin @('id','createdAt','actorId','action','entityType','entityId','warehouseId','destinationWarehouseId')
                    }).Count -eq 0) 'Operational audit event is metadata-only'
                }
                $null = Check 'Unknown audit filter rejected' "${auditApi}?beforeValues=true" 400 $true
                $null = Check 'Repeated investigation cursor rejected' "${investigation}?afterAttempt=1&afterAttempt=1" 400 $true
            }
            if ($Phase -in @('111','112','113','114','115','116','117','118')) {
                Require ($me.permissions -contains 'REPORT_READ') 'Effective REPORT_READ'
                Require (-not [string]::IsNullOrWhiteSpace($StocktakingNewmanModule)) 'Local Newman module available'
                $reportApi = '/api/v1/reports/inventory'
                $null = Check 'Reporting rejects an oversized movement window' "$reportApi/movements?postedFrom=2001-01-01T00:00:00Z&postedBefore=2001-05-01T00:00:00Z" 400 $true
                $null = Check 'Reporting rejects invalid cursor' "$reportApi/quantities?cursor=invalid" 400 $true
                $runner = @"
const newman = require(process.argv[1]);
let token = '';
process.stdin.setEncoding('utf8');
process.stdin.on('data', chunk => token += chunk);
process.stdin.on('end', () => newman.run({
  collection: process.argv[2],
  folder: process.argv[3],
  environment: { values: [
    { key: 'base_url', value: 'http://127.0.0.1:8080' },
    { key: 'access_token', value: token.trim() }
  ] },
  reporters: []
}, (error, summary) => {
  if (error || summary.run.failures.length || summary.run.stats.assertions.total !== Number(process.argv[4])) process.exitCode = 1;
}));
"@
                if ($Phase -eq '113') {
                    $null = Check 'Expiry report requires an explicit horizon' '/api/v1/reports/batches' 400 $true
                    $null = Check 'Stocktaking rejects variance filters' '/api/v1/reports/stocktaking?varianceStatus=ZERO' 400 $true
                }
                if ($Phase -eq '114') {
                    $null = Check 'Dashboard rejects oversized daily buckets' '/api/v1/reports/dashboard?from=2000-01-01&to=2000-04-01' 400 $true
                }
                if ($Phase -eq '115') {
                    $null = Check 'CSV rejects pagination selectors' '/api/v1/reports/exports/inventory-quantities?limit=1' 400 $true
                    $null = Check 'CSV rejects unlisted dashboard route' '/api/v1/reports/exports/dashboard' 404 $true
                }
                if ($Phase -in @('116','117','118')) {
                    $null = Check 'Reporting rejects fractional warehouse selector' '/api/v1/reports/warehouses?warehouseId=1.5' 400 $true
                    $null = Check 'Reporting rejects malformed cursor' '/api/v1/reports/inventory/quantities?cursor=invalid' 400 $true
                    $null = Check 'CSV rejects cursor selector' '/api/v1/reports/exports/stocktaking?cursor=invalid' 400 $true
                }
                $step = "Phase $Phase Newman reporting probes"
                $reportFolder = if ($Phase -in @('117','118')) { 'Phase 117 reporting semantics probes' } elseif ($Phase -eq '116') { 'Phase 116 reporting security probes' } elseif ($Phase -eq '115') { 'Phase 115 CSV export probes' } elseif ($Phase -eq '114') { 'Phase 114 dashboard probe' } elseif ($Phase -eq '113') { 'Phase 113 operational reporting probes' } elseif ($Phase -eq '112') { 'Phase 112 order reporting probes' } else { 'Phase 111 reporting probes' }
                $assertions = if ($Phase -in @('117','118')) { 4 } elseif ($Phase -eq '115') { 8 } elseif ($Phase -eq '114') { 1 } elseif ($Phase -eq '112') { 2 } else { 3 }
                $token | & node.exe -e $runner $StocktakingNewmanModule (Join-Path $backend 'postman/StockFlow-Task11.postman_collection.json') $reportFolder $assertions
                Require ($LASTEXITCODE -eq 0) "Newman passed all $assertions reporting routes"
            }
            if ($StocktakingNewmanModule -and $Phase -notin @('104','111','112','113','114','115','116','117','118')) {
                $step = "Phase $Phase Newman stocktaking probes"
                $nodeRunner = @"
const newman = require(process.argv[1]);
let token = '';
process.stdin.setEncoding('utf8');
process.stdin.on('data', chunk => token += chunk);
process.stdin.on('end', () => {
    newman.run({
        collection: process.argv[2],
        folder: { '101': 'Persistent-safe stocktaking probes', '102': 'Persistent-safe variance and correction probes', '103': 'Persistent-safe investigation and audit probes' }[process.argv[3]],
        environment: { values: [
            { key: 'base_url', value: 'http://127.0.0.1:8080', enabled: true },
            { key: 'access_token', value: token.trim(), enabled: true }
        ] },
        reporters: []
    }, (error, summary) => {
        if (error || summary.run.failures.length || summary.run.stats.assertions.total !== ({ '101': 5, '102': 6, '103': 2 }[process.argv[3]])) {
            process.exitCode = 1;
        }
    });
});
"@
                $token | & node.exe -e $nodeRunner $StocktakingNewmanModule (Join-Path $backend 'postman/StockFlow-Task10.postman_collection.json') $Phase
                if ($Phase -eq '103') {
                    Require ($LASTEXITCODE -eq 0) 'Newman passed both Phase 103 routes'
                } elseif ($Phase -eq '102') {
                    Require ($LASTEXITCODE -eq 0) 'Newman passed all six Phase 102 routes'
                } else {
                    Require ($LASTEXITCODE -eq 0) 'Newman passed all five Phase 101 routes'
                }
            }
        }
        Require ($me.id -eq 20 -and $me.username -ceq 'admin' -and $me.roles -contains 'ADMIN') 'Existing administrator admin ID 20'
        Require (@('INVENTORY_READ','BATCH_READ','WAREHOUSE_ACCESS_GLOBAL','INVENTORY_COST_READ' |
            Where-Object { $me.permissions -notcontains $_ }).Count -eq 0) 'Effective inventory, batch, financial and warehouse grants'
        if ($Phase -in @('91','92','93','94','95','96','97','98','99','101','102','103','104','111','112','113','114','115','116','117','118')) {
            Require (@('STOCK_TRANSFER_READ','STOCK_TRANSFER_CREATE','UNIT_READ','PRODUCT_READ' |
                Where-Object { $me.permissions -notcontains $_ }).Count -eq 0) 'Effective transfer draft and catalog grants'
            $page = (Check 'Scoped transfer list' $transferApi 200 $true).data
            CheckFields $page @('content','page','size','totalElements') 'Transfer page'
            $missingTransfer = "$transferApi/9223372036854775807"
            Require ((Db "SELECT count(*) FROM stock_transfers WHERE id=9223372036854775807") -ceq '0') 'Missing transfer probe confirmed'
            $null = Check 'Missing transfer detail' $missingTransfer 404 $true
            $null = Check 'Missing transfer patch' $missingTransfer 404 $true 'PATCH' '{"version":0}'
            $null = Check 'Fractional transfer version rejected' $missingTransfer 400 $true 'PATCH' '{"version":0.5}'
            $null = Check 'Fractional transfer warehouse rejected' $transferApi 400 $true 'POST' '{"sourceWarehouseId":1.5,"destinationWarehouseId":1}'
            $null = Check 'Financial transfer selector rejected' "${transferApi}?cost=true" 400 $true
            $null = Check 'Repeated transfer parameter rejected' "${transferApi}?page=0&page=0" 400 $true
            if ($Phase -in @('92','93','94','95','96','97','98','99','101','102','103','104','111','112','113','114','115','116','117','118')) {
                Require ($me.permissions -contains 'STOCK_TRANSFER_APPROVE') 'Effective transfer approval grant'
                $null = Check 'Missing transfer submission' "$missingTransfer/submit" 404 $true 'POST' '{"version":0}'
                $null = Check 'Missing transfer approval' "$missingTransfer/approve" 404 $true 'POST' '{"version":0}'
                $null = Check 'Missing transfer cancellation' "$missingTransfer/cancel" 404 $true 'POST' '{"version":0,"reason":"Verification"}'
                $null = Check 'Fractional transfer approval version rejected' "$missingTransfer/approve" 400 $true 'POST' '{"version":0.5}'
                $null = Check 'Blank transfer cancellation reason rejected' "$missingTransfer/cancel" 400 $true 'POST' '{"version":0,"reason":" "}'
            }
            if ($Phase -in @('93','94','95','96','97','98','99','101','102','103','104','111','112','113','114','115','116','117','118')) {
                Require ($me.permissions -contains 'STOCK_TRANSFER_COMPLETE') 'Effective transfer posting grant'
                $null = Check 'Missing transfer posting' $transferPostProbe 404 $true 'POST' '{"version":0}' $transferPostKey
                $null = Check 'Fractional transfer posting version rejected' $transferPostProbe 400 $true 'POST' '{"version":0.5}' $transferPostKey
                $null = Check 'Zero transfer posting UUID rejected' $transferPostProbe 400 $true 'POST' '{"version":0}' @{'Idempotency-Key' = '00000000-0000-0000-0000-000000000000'}
            }
        }
        if ($Phase -in @('94','95','96','97','98','99','101','102','103','104','111','112','113','114','115','116','117','118')) {
            Require (@('STOCK_ADJUSTMENT_READ','STOCK_ADJUSTMENT_CREATE','STOCK_ADJUSTMENT_APPROVE','STOCK_ADJUSTMENT_COST_WRITE' |
                Where-Object { $me.permissions -notcontains $_ }).Count -eq 0) 'Effective adjustment lifecycle and cost grants'
            $page = (Check 'Scoped adjustment list' $adjustmentApi 200 $true).data
            CheckFields $page @('content','page','size','totalElements') 'Adjustment page'
            Require ((Db "SELECT count(*) FROM stock_adjustments WHERE id=9223372036854775807") -ceq '0') 'Missing adjustment probe confirmed'
            $null = Check 'Missing adjustment detail' $missingAdjustment 404 $true
            $null = Check 'Missing adjustment patch' $missingAdjustment 404 $true 'PATCH' '{"version":0}'
            $null = Check 'Missing adjustment submission' "$missingAdjustment/submit" 404 $true 'POST' '{"version":0}'
            $null = Check 'Missing adjustment approval' "$missingAdjustment/approve" 404 $true 'POST' '{"version":0}'
            $null = Check 'Missing adjustment cancellation' "$missingAdjustment/cancel" 404 $true 'POST' '{"version":0,"reason":"Verification"}'
            $null = Check 'Fractional adjustment version rejected' "$missingAdjustment/approve" 400 $true 'POST' '{"version":0.5}'
            $null = Check 'Invalid adjustment creation rejected' $adjustmentApi 400 $true 'POST' '{"warehouseId":1.5,"reason":"Verification"}'
            $null = Check 'Blank adjustment reason rejected' $adjustmentApi 400 $true 'POST' '{"warehouseId":1,"reason":" "}'
            $null = Check 'Financial adjustment selector rejected' "${adjustmentApi}?cost=true" 400 $true
            $null = Check 'Repeated adjustment parameter rejected' "${adjustmentApi}?page=0&page=0" 400 $true
            if ($Phase -in @('95','96','97','98','99','101','102','103','104','111','112','113','114','115','116','117','118')) {
                Require ($me.permissions -contains 'STOCK_ADJUSTMENT_COMPLETE') 'Effective adjustment posting grant'
                $null = Check 'Missing adjustment posting' $adjustmentPostProbe 404 $true 'POST' '{"version":0}' $adjustmentPostKey
                $null = Check 'Fractional adjustment posting version rejected' $adjustmentPostProbe 400 $true 'POST' '{"version":0.5}' $adjustmentPostKey
                $null = Check 'Zero adjustment posting UUID rejected' $adjustmentPostProbe 400 $true 'POST' '{"version":0}' @{'Idempotency-Key' = '00000000-0000-0000-0000-000000000000'}
            }
        }
        if ($Phase -in @('96','97','98','99','101','102','103','104','111','112','113','114','115','116','117','118')) {
            $null = Check 'Missing transfer reconciliation' $transferReconciliation 404 $true
            $null = Check 'Missing adjustment reconciliation' "${adjustmentReconciliation}?limit=1&afterMovementId=1" 404 $true
            $null = Check 'Repeated reconciliation limit rejected' "${transferReconciliation}?limit=1&limit=2" 400 $true
            $null = Check 'Oversized reconciliation limit rejected' "${adjustmentReconciliation}?limit=101" 400 $true
            $null = Check 'Zero reconciliation cursor rejected' "${adjustmentReconciliation}?afterMovementId=0" 400 $true
            $null = Check 'Financial reconciliation selector rejected' "${transferReconciliation}?financial=true" 400 $true
        }
        if ($Phase -in @('97','98','99','101','102','103','104','111','112','113','114','115','116','117','118')) {
            $null = Check 'Duplicate transfer version rejected' $missingTransfer 400 $true 'PATCH' '{"version":0,"version":1}'
            $null = Check 'Duplicate adjustment version rejected' $missingAdjustment 400 $true 'PATCH' '{"version":0,"version":1}'
            $null = Check 'Quoted adjustment quantity rejected' $adjustmentApi 400 $true 'POST' '{"warehouseId":1,"reason":"Validation","lines":[{"locationId":1,"productId":1,"enteredUnitId":1,"enteredQuantity":"1","direction":"DECREASE","evidenceReference":"probe"}]}'
            $null = Check 'Numeric adjustment direction rejected' $adjustmentApi 400 $true 'POST' '{"warehouseId":1,"reason":"Validation","lines":[{"locationId":1,"productId":1,"enteredUnitId":1,"enteredQuantity":1,"direction":1,"evidenceReference":"probe"}]}'
            $null = Check 'Quoted transfer quantity rejected' $transferApi 400 $true 'POST' '{"sourceWarehouseId":1,"destinationWarehouseId":1,"lines":[{"sourceLocationId":1,"destinationLocationId":2,"productId":1,"enteredUnitId":1,"enteredQuantity":"1"}]}'
        }
        if ($Phase -in @('98','99')) {
            Require (@('GOODS_RECEIPT_READ','GOODS_RECEIPT_COMPLETE','UNIT_READ','PRODUCT_READ' |
                Where-Object { $me.permissions -notcontains $_ }).Count -eq 0) 'Effective Purchasing posting and catalog grants'
            $null = Check 'Duplicate Purchasing posting version rejected' $postProbe 400 $true 'POST' '{"version":0,"version":1}' $postingHeaders
        }
        if ($Phase -eq '99') {
            Require (@('STOCK_TRANSFER_READ','STOCK_TRANSFER_CREATE','STOCK_TRANSFER_APPROVE','STOCK_TRANSFER_COMPLETE',
                'STOCK_ADJUSTMENT_READ','STOCK_ADJUSTMENT_CREATE','STOCK_ADJUSTMENT_APPROVE','STOCK_ADJUSTMENT_COMPLETE',
                'STOCK_ADJUSTMENT_COST_WRITE','INVENTORY_READ','INVENTORY_COST_READ','UNIT_READ','PRODUCT_READ' |
                Where-Object { $me.permissions -notcontains $_ }).Count -eq 0) 'Phase 99 effective Task 9 and Inventory grants'
            $null = Check 'Final transfer reconciliation fractional cursor rejected' "${transferReconciliation}?afterMovementId=1.5" 400 $true
        }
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
            if ($Phase -in @('86','87','88','89','91','92','93','94','95','96','97','98','99','101','102','103','104','111','112','113','114','115','116','117','118')) {
                $salesFulfillment = "$missingSale/fulfillment"
                $null = Check 'Missing sales fulfillment' $salesFulfillment 404 $true
                $null = Check 'Invalid sales fulfillment cursor' "$salesFulfillment`?issueTrace=true&afterIssueLineId=0" 400 $true
                $null = Check 'Invalid sales fulfillment limit' "$salesFulfillment`?reservationTrace=true&reservationLimit=101" 400 $true
                $null = Check 'Unsupported sales fulfillment financial selector' "$salesFulfillment`?cost=true" 400 $true
                $null = Check 'Unrequested sales fulfillment trace limit' "$salesFulfillment`?issueLimit=20" 400 $true
                $null = Check 'Duplicate sales fulfillment selector' "$salesFulfillment`?issueTrace=true&issueTrace=false" 400 $true
            }
            if ($Phase -in @('87','88','89','91','92','93','94','95','96','97','98','99','101','102','103','104','111','112','113','114','115','116','117','118')) {
                $null = Check 'Unexpected sales field rejected' $missingSale 400 $true 'PATCH' '{"version":0,"currency":"VND"}'
                $null = Check 'Unexpected Goods Issue field rejected' $issueProbe 400 $true 'PATCH' '{"version":0,"unitCost":1}'
                $null = Check 'Fractional Goods Issue approval version rejected' "$issueProbe/approve" 400 $true 'POST' '{"version":0.5}'
                $null = Check 'Fractional preselection recipient rejected' $selectionProbe 400 $true 'POST' '{"recipientUserId":20.5}'
                $null = Check 'Zero Goods Issue operation key rejected' $issuePostProbe 400 $true 'POST' '{"version":0}' @{'Idempotency-Key' = '00000000-0000-0000-0000-000000000000'}
            }
            if ($Phase -in @('82','83','84','85','86','87','88','89','91','92','93','94','95','96','97','98','99','101','102','103','104','111','112','113','114','115','116','117','118')) {
                Require (@('SALES_ORDER_APPROVE','SALES_ORDER_CANCEL','UNIT_READ','PRODUCT_READ','INVENTORY_RESERVE' |
                    Where-Object { $me.permissions -notcontains $_ }).Count -eq 0) 'Approved sales lifecycle and release grants'
                $null = Check 'Missing sales submission rejected' "$missingSale/submit" 404 $true 'POST' '{"version":0}'
                $null = Check 'Missing sales approval rejected' "$missingSale/approve" 404 $true 'POST' '{"version":0}'
                $null = Check 'Missing sales cancellation rejected' "$missingSale/cancel" 404 $true 'POST' '{"version":0,"reason":"Verification"}'
                $null = Check 'Blank sales cancellation reason rejected' "$missingSale/cancel" 400 $true 'POST' '{"version":0,"reason":" "}'
                $null = Check 'Fractional sales transition rejected' "$missingSale/submit" 400 $true 'POST' '{"version":0.9}'
            }
            if ($Phase -in @('83','84','85','86','87','88','89','91','92','93','94','95','96','97','98','99','101','102','103','104','111','112','113','114','115','116','117','118')) {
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
            if ($Phase -in @('84','85','86','87','88','89','91','92','93','94','95','96','97','98','99','101','102','103','104','111','112','113','114','115','116','117','118')) {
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
            if ($Phase -in @('85','86','87','88','89','91','92','93','94','95','96','97','98','99','101','102','103','104','111','112','113','114','115','116','117','118')) {
                Require (@('GOODS_ISSUE_COMPLETE','SALES_ORDER_READ','INVENTORY_RESERVE','UNIT_READ','PRODUCT_READ' |
                    Where-Object { $me.permissions -notcontains $_ }).Count -eq 0) 'Effective Goods Issue posting and first-write conversion grants'
                $null = Check 'Missing Goods Issue posting UUID denied' $issuePostProbe 400 $true 'POST' '{"version":0}'
                $null = Check 'Malformed Goods Issue posting UUID denied' $issuePostProbe 400 $true 'POST' '{"version":0}' @{'Idempotency-Key'='invalid'}
                $null = Check 'Fractional posting version denied' $issuePostProbe 400 $true 'POST' '{"version":0.5}' $issuePostKey
                $null = Check 'Missing Goods Issue posting target' $issuePostProbe 404 $true 'POST' '{"version":0}' $issuePostKey
            }
            $inactiveSalesWarehouse = Db "SELECT min(id) FROM warehouses WHERE status='INACTIVE' AND deleted_at IS NULL"
            if ($inactiveSalesWarehouse) {
                if ($Phase -in @('84','85','86','87','88','89','91','92','93','94','95','96','97','98','99','101','102','103','104','111','112','113','114','115','116','117','118')) {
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
            if ($Phase -in @('75','76','77','78','81','82','83','84','85','86','87','88','89','91','92','93','94','95','96','97','98','99','101','102','103','104','111','112','113','114','115','116','117','118')) {
                $null = Check 'Missing fulfillment order' $fulfillmentProbe 404 $true
                $null = Check 'Invalid fulfillment page size' "${fulfillmentProbe}?size=101" 400 $true
                $null = Check 'Unsupported financial fulfillment selector' "${fulfillmentProbe}?sort=verifiedAcquisitionValue" 400 $true
                if ($Phase -in @('76','77','78','81','82','83','84','85','86','87','88','89','91','92','93','94','95','96','97','98','99','101','102','103','104','111','112','113','114','115','116','117','118')) {
                    $null = Check 'Fractional draft version denied' "$orderApi/9223372036854775807" 400 $true 'PATCH' '{"version":0.9}'
                }
                if ($purchasePage.content.Count -gt 0) {
                    $null = Check 'Existing scoped fulfillment' "$orderApi/$orderId/fulfillment" 200 $true
                }
            }
            if ($Phase -in @('72','73','74','75','76','77','78','81','82','83','84','85','86','87','88','89','91','92','93','94','95','96','97','98','99','101','102','103','104','111','112','113','114','115','116','117','118')) {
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
        if ($Phase -in @('72','73','74','75','76','77','78','81','82','83','84','85','86','87','88','89','91','92','93','94','95','96','97','98','99','101','102','103','104','111','112','113','114','115','116','117','118') -and $inactive) {
            $null = Check 'Inactive purchase order warehouse denied' "${orderApi}?warehouseId=$inactive" 403 $true
        }
        if ($Phase -in @('73','74','75','76','77','78','81','82','83','84','85','86','87','88','89','91','92','93','94','95','96','97','98','99','101','102','103','104','111','112','113','114','115','116','117','118')) {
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
            if ($Phase -in @('74','75','76','77','78','81','82','83','84','85','86','87','88','89','91','92','93','94','95','96','97','98','99','101','102','103','104','111','112','113','114','115','116','117','118')) {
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
        if ($Phase -in @('65','66','67','68','71','72','73','74','75','76','77','78','81','82','83','84','85','86','87','88','89','91','92','93','94','95','96','97','98','99','101','102','103','104','111','112','113','114','115','116','117','118')) {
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
        if ($Phase -in @('66','67','68','71','72','73','74','75','76','77','78','81','82','83','84','85','86','87','88','89','91','92','93','94','95','96','97','98','99','101','102','103','104','111','112','113','114','115','116','117','118')) {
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
    Record "FAIL $step [$($_.Exception.GetBaseException().GetType().Name)]"
} finally {
    if ($token) {
        try {
            $null = Check 'Verification session logout' '/api/v1/auth/logout' 200 $true 'POST'
            if ($Phase -in @('101','102','103','104','111','112','113','114','115','116','117','118')) { $null = Check 'Revoked bearer denied stocktaking' $missingCount 401 $true }
            if ($Phase -eq '102') {
                $null = Check 'Revoked bearer denied count correction' "$missingCount/coordinates/1/correction" 401 $true 'POST' '{"version":0}' @{ 'Idempotency-Key' = [guid]::NewGuid().ToString() }
            }
            if ($Phase -in @('103','104','111','112','113','114','115','116','117','118')) {
                $null = Check 'Revoked bearer denied stocktaking investigation' $investigation 401 $true
                $null = Check 'Revoked bearer denied operational audit' $auditApi 401 $true
            }
            if ($Phase -in @('111','112','113','114','115','116','117','118')) {
                $null = Check 'Revoked bearer denied inventory reports' "$reportApi/quantities" 401 $true
                if ($Phase -eq '112') {
                    $null = Check 'Revoked bearer denied Purchasing report' '/api/v1/reports/purchasing' 401 $true
                    $null = Check 'Revoked bearer denied Sales report' '/api/v1/reports/sales' 401 $true
                }
            }
            if ($Phase -eq '113') {
                $null = Check 'Revoked bearer denied Warehouse report' '/api/v1/reports/warehouses' 401 $true
                $null = Check 'Revoked bearer denied Batch report' '/api/v1/reports/batches?horizonDays=0' 401 $true
                $null = Check 'Revoked bearer denied Stocktaking report' '/api/v1/reports/stocktaking' 401 $true
            }
            if ($Phase -eq '114') {
                $null = Check 'Revoked bearer denied dashboard' '/api/v1/reports/dashboard' 401 $true
            }
            if ($Phase -eq '115') {
                $null = Check 'Revoked bearer denied CSV export' '/api/v1/reports/exports/inventory-quantities' 401 $true
            }
            if ($Phase -in @('116','117','118')) {
                $null = Check 'Revoked bearer denied dashboard' '/api/v1/reports/dashboard' 401 $true
                $null = Check 'Revoked bearer denied reporting CSV' '/api/v1/reports/exports/stocktaking' 401 $true
            }
            $null = Check 'Revoked bearer rejected' "$api/batches" 401 $true
            if ($Phase -in @('66','67','68','71','72','73','74','75','76','77','78','81','82','83','84','85','86','87','88','89','91','92','93','94','95','96','97','98','99','101','102','103','104','111','112','113','114','115','116','117','118')) {
                $null = Check 'Revoked bearer denied valuation' "$api/valuations" 401 $true
            }
            if ($purchasing) {
                $null = Check 'Revoked bearer denied purchase orders' '/api/v1/purchase-orders' 401 $true
            }
            if ($Phase -in @('73','74','75','76','77','78','81','82','83','84','85','86','87','88','89','91','92','93','94','95','96','97','98','99','101','102','103','104','111','112','113','114','115','116','117','118')) {
                $null = Check 'Revoked bearer denied goods receipts' '/api/v1/goods-receipts' 401 $true
            }
            if ($Phase -in @('74','75','76','77','78','81','82','83','84','85','86','87','88','89','91','92','93','94','95','96','97','98','99','101','102','103','104','111','112','113','114','115','116','117','118')) {
                $null = Check 'Revoked bearer denied posting' $postProbe 401 $true 'POST' '{"version":0}' $postingHeaders
            }
            if ($Phase -in @('75','76','77','78','81','82','83','84','85','86','87','88','89','91','92','93','94','95','96','97','98','99','101','102','103','104','111','112','113','114','115','116','117','118')) {
                $null = Check 'Revoked bearer denied fulfillment' $fulfillmentProbe 401 $true
            }
            if ($sales) {
                $null = Check 'Revoked bearer denied sales orders' '/api/v1/sales-orders' 401 $true
            }
            if ($Phase -in @('83','84','85','86','87','88','89','91','92','93','94','95','96','97','98','99','101','102','103','104','111','112','113','114','115','116','117','118')) {
                $null = Check 'Revoked bearer denied sales allocations' '/api/v1/sales-orders/9223372036854775807/reservations' 401 $true
            }
            if ($Phase -in @('84','85','86','87','88','89','91','92','93','94','95','96','97','98','99','101','102','103','104','111','112','113','114','115','116','117','118')) { $null = Check 'Revoked bearer denied goods issues' $issueApi 401 $true }
            if ($Phase -in @('86','87','88','89','91','92','93','94','95','96','97','98','99','101','102','103','104','111','112','113','114','115','116','117','118')) { $null = Check 'Revoked bearer denied sales fulfillment' $salesFulfillment 401 $true }
            if ($Phase -in @('85','86','87','88','89','91','92','93','94','95','96','97','98','99','101','102','103','104','111','112','113','114','115','116','117','118')) { $null = Check 'Revoked bearer denied Goods Issue posting' $issuePostProbe 401 $true 'POST' '{"version":0}' $issuePostKey }
            $step = 'Verification session family'
            if ($Phase -in @('91','92','93','94','95','96','97','98','99','101','102','103','104','111','112','113','114','115','116','117','118')) {
                $null = Check 'Revoked bearer denied transfers' $transferApi 401 $true
                if ($Phase -in @('92','93','94','95','96','97','98','99','101','102','103','104','111','112','113','114','115','116','117','118')) {
                    $null = Check 'Revoked bearer denied transfer submission' $transferSubmitProbe 401 $true 'POST' '{"version":0}'
                }
                if ($Phase -in @('93','94','95','96','97','98','99','101','102','103','104','111','112','113','114','115','116','117','118')) {
                    $null = Check 'Revoked bearer denied transfer posting' $transferPostProbe 401 $true 'POST' '{"version":0}' $transferPostKey
                }
                $step = 'Verification session family'
            }
            if ($Phase -in @('94','95','96','97','98','99','101','102','103','104','111','112','113','114','115','116','117','118')) {
                $null = Check 'Revoked bearer denied adjustments' $adjustmentApi 401 $true
                $null = Check 'Revoked bearer denied adjustment approval' "$missingAdjustment/approve" 401 $true 'POST' '{"version":0}'
                if ($Phase -in @('95','96','97','98','99','101','102','103','104','111','112','113','114','115','116','117','118')) {
                    $null = Check 'Revoked bearer denied adjustment posting' $adjustmentPostProbe 401 $true 'POST' '{"version":0}' $adjustmentPostKey
                }
                $step = 'Verification session family'
            }
            if ($Phase -in @('96','97','98','99','101','102','103','104','111','112','113','114','115','116','117','118')) {
                $null = Check 'Revoked bearer denied transfer reconciliation' $transferReconciliation 401 $true
                $null = Check 'Revoked bearer denied adjustment reconciliation' $adjustmentReconciliation 401 $true
                $step = 'Verification session family'
            }
            Require ($family -and (Db "SELECT count(*) FILTER (WHERE revoked_at IS NOT NULL),count(*) FILTER (WHERE revoked_at IS NULL) FROM refresh_tokens WHERE user_id=20 AND family_id='$family'::uuid") -ceq
                '1|0') 'New verification session family revoked'
        } catch { $result = 1; Record "FAIL $step [$($_.Exception.GetBaseException().GetType().Name)]" }
        Remove-Variable token -ErrorAction SilentlyContinue
    }
    try {
        $step = 'Business data preservation'
        $finalState = @(BusinessState)
        Require ($state -and (($finalState -join ',') -ceq ($state -join ','))) 'Persistent business fingerprints unchanged'
        if ($Phase -in @('93','94','95','96','97','98','99','101','102','103','104','111','112','113','114','115','116','117','118')) {
            $step = 'V38 posting evidence preservation'
            Require ((@($finalState | Where-Object { $_ -like 'stock_transfer_posting_operations|*' }) -join ',') -ceq
                ($transferPostingState -join ',')) 'V38 transfer posting evidence unchanged'
        }
        if ($Phase -in @('84','85','86','87','88','89','91','92','93','94','95','96','97','98','99','101','102','103','104','111','112','113','114','115','116','117','118')) {
            Require ((ClaimState) -ceq $claimState) 'V34 trusted claims and redemption state unchanged'
        }
        if ($Phase -in @('91','92','93','94','95','96','97','98','99','101','102','103','104','111','112','113','114','115','116','117','118')) {
            $step = 'Transfer audit preservation'
            Require ((TransferAuditState) -ceq $transferAuditState) 'Persistent transfer audit unchanged'
        }
        if ($Phase -in @('94','95','96','97','98','99','101','102','103','104','111','112','113','114','115','116','117','118')) {
            $step = 'Adjustment audit preservation'
            Require ((AdjustmentAuditState) -ceq $adjustmentAuditState) 'Persistent adjustment audit unchanged'
        }
        if ($Phase -in @('95','96','97','98','99','101','102','103','104','111','112','113','114','115','116','117','118')) {
            $step = 'V40 posting evidence preservation'
            Require ((@($finalState | Where-Object { $_ -like 'stock_adjustment_posting_operations|*' }) -join ',') -ceq
                ($adjustmentPostingState -join ',')) 'V40 adjustment posting evidence unchanged'
        }
        if ($Phase -in @('101','102','103','104','111','112','113','114','115','116','117','118')) { Require ((@(StocktakingState) -join ';') -ceq ($countState -join ';')) 'Stocktaking and count audit fingerprints unchanged' }
        if ($Phase -in @('102','103','104','111','112','113','114','115','116','117','118')) { Require ((@(CountCorrectionState) -join ';') -ceq ($correctionState -join ';')) 'Review, correction and closure fingerprints unchanged' }
        Require ((Check 'Final health' '/actuator/health' 200).status -eq 'UP') 'Final backend UP'
    } catch { $result = 1; Record "FAIL $step [$($_.Exception.GetBaseException().GetType().Name)]" }
}
if ($Phase -in @('116','117','118')) {
    Record "Phase $Phase used read-only SQL and business HTTP reads. Legacy negative mutation probes skipped $script:skippedBusinessWrites"
}
if ($verificationClient) { $verificationClient.Dispose() }
if ($result -ne 0) { Record 'RESULT FAIL' }
elseif ($PreflightOnly) { Record 'PREFLIGHT PASS (authentication still pending)' }
else { Record 'RESULT PASS' }
exit $result

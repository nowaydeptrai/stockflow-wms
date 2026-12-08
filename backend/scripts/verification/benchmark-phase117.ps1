param([Parameter(Mandatory)][string]$Jar,[ValidateSet('baseline','candidate')][string]$Run,[int]$Samples=30,[string]$JavaExecutable)
$ErrorActionPreference='Stop'
if (-not $JavaExecutable) {
    $JavaExecutable = if ($env:JAVA_HOME) {
        Join-Path $env:JAVA_HOME 'bin/java.exe'
    } else {
        'java.exe'
    }
}
$JavaExecutable = (Get-Command -Name $JavaExecutable -CommandType Application -ErrorAction Stop).Source
Add-Type -AssemblyName System.Net.Http
$backend=(Resolve-Path (Join-Path $PSScriptRoot '../..')).Path
$Jar=(Resolve-Path $Jar).Path
$prefix=Join-Path $backend "logs/task11-phase117-$Run"
$secret='P117!aA'+[guid]::NewGuid().ToString('N')
$dbSecret=[guid]::NewGuid().ToString('N')
$client=[Net.Http.HttpClient]::new()
$client.Timeout=[TimeSpan]::FromSeconds(35)
$server=$null
$container=(& docker run --rm --detach --label stockflow.phase117=benchmark -p '127.0.0.1::5432' -e "POSTGRES_PASSWORD=$dbSecret" postgres:16 -c shared_preload_libraries=pg_stat_statements,auto_explain -c pg_stat_statements.track_planning=on).Trim()
if($LASTEXITCODE -ne 0 -or $container -notmatch '^[a-f0-9]{64}$'){throw 'Isolated PostgreSQL did not start'}

function Db([string]$sql,[string]$database='reportperf') {
    $out=& docker exec $container psql -X -qAt -v ON_ERROR_STOP=1 -U postgres -d $database -c $sql
    if($LASTEXITCODE -ne 0){throw 'Isolated benchmark SQL failed'}
    $out
}
function Begin-Request([string]$path,[string]$method='GET',$body=$null,[string]$token=$script:bearer,[switch]$Key) {
    $r=[Net.Http.HttpRequestMessage]::new([Net.Http.HttpMethod]::new($method),$script:origin+$path)
    if($token){$r.Headers.Authorization=[Net.Http.Headers.AuthenticationHeaderValue]::new('Bearer',$token)}
    if($Key){$r.Headers.Add('Idempotency-Key',[guid]::NewGuid().ToString())}
    if($null -ne $body){$r.Content=[Net.Http.StringContent]::new(($body|ConvertTo-Json -Depth 12 -Compress),[Text.Encoding]::UTF8,'application/json')}
    @{Request=$r;Watch=[Diagnostics.Stopwatch]::StartNew()
      Task=$client.SendAsync($r,[Net.Http.HttpCompletionOption]::ResponseHeadersRead)}
}
function End-Request($pending,[switch]$Parse) {
    try{
        $response=$pending.Task.GetAwaiter().GetResult()
        try{
            $head=$pending.Watch.Elapsed.TotalMilliseconds
            $bytes=$response.Content.ReadAsByteArrayAsync().GetAwaiter().GetResult()
            $result=[pscustomobject]@{Status=[int]$response.StatusCode;HeaderMs=$head
                TotalMs=$pending.Watch.Elapsed.TotalMilliseconds;Bytes=$bytes.Length;Body=$null}
            if($Parse){$result.Body=([Text.Encoding]::UTF8.GetString($bytes)|ConvertFrom-Json).data}
            $result
        }finally{$response.Dispose()}
    }finally{$pending.Request.Dispose()}
}
function Api([string]$path,[int]$expected=200,[string]$method='GET',$body=$null,[string]$token=$script:bearer,[switch]$Key) {
    $r=End-Request (Begin-Request $path $method $body $token -Key:$Key) -Parse
    if($r.Status -ne $expected){throw "Fixture $method $path returned HTTP $($r.Status); expected $expected"}
    $r.Body
}
function Prepare-Receipt {
    $order=Api '/api/v1/purchase-orders' 201 POST @{
        warehouseId=$warehouse;supplierId=$supplier;lines=@(@{productId=$product;orderUnitId=$unit;quantity=10;unitPrice=50})
    }
    $id=$order.order.id
    $null=Api "/api/v1/purchase-orders/$id/submit" 200 POST @{version=0}
    $null=Api "/api/v1/purchase-orders/$id/approve" 200 POST @{version=1}
    $receipt=Api '/api/v1/goods-receipts' 201 POST @{
        purchaseOrderId=$id;lines=@(@{purchaseOrderLineId=$order.lines[0].id;locationId=$location;enteredUnitId=$unit;enteredQuantity=5})
    }
    $id=$receipt.receipt.id
    $null=Api "/api/v1/goods-receipts/$id/submit" 200 POST @{version=0;reviewedPackagingLineIds=@()}
    $null=Api "/api/v1/goods-receipts/$id/approve" 200 POST @{version=1}
    $id
}
function Seed-Issue {
    $order=Api '/api/v1/sales-orders' 201 POST @{
        warehouseId=$warehouse;customerId=$customer;lines=@(@{productId=$product;orderUnitId=$unit;quantity=10;unitPrice=75})
    }
    $id=$order.order.id
    $null=Api "/api/v1/sales-orders/$id/submit" 200 POST @{version=0}
    $null=Api "/api/v1/sales-orders/$id/approve" 200 POST @{version=1}
    $allocation=Api "/api/v1/sales-orders/$id/reservations" 200 POST @{
        salesOrderLineId=$order.lines[0].id;balanceId=$balance;baseQuantity=5
    } -Key
    $reservation=$allocation.reservation.id
    $selection=Api "/api/v1/sales-orders/$id/reservations/$reservation/preselection" 200 POST @{recipientUserId=$reviewerId}
    $issue=Api '/api/v1/goods-issues' 201 POST @{
        salesOrderId=$id;lines=@(@{credential=$selection.credential;enteredUnitId=$unit;enteredQuantity=5})
    } $reviewerToken
    $issueId=$issue.issue.id
    $null=Api "/api/v1/goods-issues/$issueId/submit" 200 POST @{version=0} $reviewerToken
    $null=Api "/api/v1/goods-issues/$issueId/approve" 200 POST @{version=1} $reviewerToken
    $null=Api "/api/v1/goods-issues/$issueId/post" 200 POST @{version=2} -Key
}
function Measure-Case($case) {
    for($i=0;$i -lt 5;$i++){$null=End-Request (Begin-Request $case.path)}
    $null=Db 'SELECT pg_stat_statements_reset()'
    $server.Refresh()
    $startCpu=$server.TotalProcessorTime.TotalMilliseconds
    $peak=$server.WorkingSet64
    $privatePeak=$server.PrivateMemorySize64
    $timings=for($i=0;$i -lt $Samples;$i++){
        End-Request (Begin-Request $case.path)
        $server.Refresh()
        $peak=[Math]::Max($peak,$server.WorkingSet64)
        $privatePeak=[Math]::Max($privatePeak,$server.PrivateMemorySize64)
    }
    $cpu=$server.TotalProcessorTime.TotalMilliseconds-$startCpu
    $stats=(Db "SELECT coalesce(sum(calls),0),coalesce(round(sum(total_exec_time)::numeric,3),0),
       coalesce(round(sum(total_plan_time)::numeric,3),0),coalesce(sum(shared_blks_hit),0),
       coalesce(sum(shared_blks_read),0),coalesce(sum(temp_blks_written),0)
       FROM pg_stat_statements WHERE userid=(SELECT oid FROM pg_roles WHERE rolname='bench_app')").Split('|')
    $totals=@($timings.TotalMs|Sort-Object)
    $headers=($timings|Measure-Object HeaderMs -Average).Average
    $codes=(@($timings|Group-Object Status|Sort-Object Name|ForEach-Object {"$($_.Name)=$($_.Count)"}) -join ';')
    $m=[pscustomobject]@{
        workload=$case.name;warmup=5;samples=$Samples;status=$codes;expected=$case.expected
        median_ms=[Math]::Round(($totals[[int][Math]::Floor(($Samples-1)/2)]+$totals[[int][Math]::Floor($Samples/2)])/2,3)
        p95_ms=[Math]::Round($totals[[int][Math]::Ceiling(.95*$Samples)-1],3)
        mean_headers_ms=[Math]::Round($headers,3);mean_http_ms=[Math]::Round(($totals|Measure-Object -Average).Average,3)
        mean_sql_exec_ms=[Math]::Round([double]$stats[1]/$Samples,3);mean_sql_plan_ms=[Math]::Round([double]$stats[2]/$Samples,3)
        mean_non_sql_to_headers_ms=[Math]::Round($headers-([double]$stats[1]+[double]$stats[2])/$Samples,3)
        statements_per_request=[Math]::Round([double]$stats[0]/$Samples,2)
        postgres_shared_hits=[long]$stats[3];postgres_shared_reads=[long]$stats[4];postgres_temp_written=[long]$stats[5]
        max_body_bytes=($timings|Measure-Object Bytes -Maximum).Maximum
        app_cpu_ms=[Math]::Round($cpu,2);app_peak_working_mib=[Math]::Round($peak/1MB,1);app_peak_private_mib=[Math]::Round($privatePeak/1MB,1)
    }
    $m|Export-Csv -LiteralPath "$prefix-timing.csv" -NoTypeInformation -Encoding UTF8 -Append
    Write-Host "$($m.workload) HTTP $codes median $($m.median_ms) ms P95 $($m.p95_ms) ms SQL $($m.mean_sql_exec_ms) ms"
}

try{
    for($i=0;$i -lt 30;$i++){
        & docker exec $container pg_isready -q -U postgres
        if($LASTEXITCODE -eq 0){break}
        Start-Sleep -Seconds 1
    }
    $null=Db "CREATE ROLE bench_app LOGIN PASSWORD '$dbSecret'" postgres
    $null=Db 'CREATE DATABASE reportperf OWNER bench_app' postgres
    $null=Db 'CREATE EXTENSION pg_stat_statements'
    $published=(& docker port $container 5432/tcp|Select-Object -First 1)
    if($published -notmatch '^127\.0\.0\.1:(\d+)$'){throw 'Benchmark database must be loopback-only'}
    $env:DB_URL="jdbc:postgresql://127.0.0.1:$($Matches[1])/reportperf"
    $env:DB_USERNAME='bench_app'
    $env:DB_PASSWORD=$dbSecret
    $env:APP_ADMIN_BOOTSTRAP_ENABLED='true'
    $env:APP_ADMIN_USERNAME='reportbench'
    $env:APP_ADMIN_PASSWORD=$secret
    $env:JWT_PRIVATE_KEY_PATH=Join-Path $backend 'secrets/jwt-private.pem'
    $env:JWT_PUBLIC_KEY_PATH=Join-Path $backend 'secrets/jwt-public.pem'
    $env:JWT_ISSUER='urn:stockflow:phase117-isolated'
    $env:JWT_AUDIENCE='stockflow-phase117-isolated'
    $app=@{FilePath=$JavaExecutable;WorkingDirectory=$backend;WindowStyle='Hidden';PassThru=$true
        ArgumentList=@('-Duser.timezone=UTC','-Xms256m','-Xmx768m','-jar',('"{0}"' -f $Jar),
            '--spring.profiles.active=dev','--server.address=127.0.0.1','--server.port=0',
            '--logging.level.com.nguyentandung.stockflow.wms=INFO')
        RedirectStandardOutput="$prefix-backend.out.log";RedirectStandardError="$prefix-backend.err.log"}
    $server=Start-Process @app
    for($i=0;$i -lt 60;$i++){
        if($server.HasExited){throw 'Benchmark app exited during startup'}
        $port=Select-String -LiteralPath "$prefix-backend.out.log" -Pattern 'Tomcat started on port (\d+)'|Select-Object -Last 1
        if($port -and (Db "select count(*) from users where username='reportbench'") -eq '1'){break}
        Start-Sleep -Seconds 1
    }
    if(-not $port){throw 'Benchmark app port unavailable'}
    $script:origin='http://127.0.0.1:'+$port.Matches[0].Groups[1].Value
    Get-Content -Raw (Join-Path $PSScriptRoot 'phase117-fixture.sql.txt')| & docker exec -i $container psql -X -qAt -v ON_ERROR_STOP=1 -U postgres -d reportperf
    if($LASTEXITCODE -ne 0){throw 'Phase 117 fixture failed'}
    $script:bearer=(Api '/api/v1/auth/login' 200 POST @{username='reportbench';password=$secret} '').accessToken
    $reviewerId=[long](Db "WITH made AS (
      INSERT INTO users(username,password_hash) SELECT 'reportreview',password_hash FROM users WHERE username='reportbench' RETURNING id
    ), added AS (INSERT INTO user_roles(user_id,role_id) SELECT made.id,roles.id FROM made CROSS JOIN roles WHERE roles.code='ADMIN') SELECT id FROM made")
    $reviewerToken=(Api '/api/v1/auth/login' 200 POST @{username='reportreview';password=$secret} '').accessToken
    $warehouse=[long](Db "SELECT id FROM warehouses WHERE code='P117-W-1'")
    $cold=[long](Db "SELECT id FROM warehouses WHERE code='P117-W-12'")
    $location=[long](Db "SELECT id FROM locations WHERE warehouse_id=$warehouse AND code='P117-L-1'")
    $product=[long](Db "SELECT id FROM products WHERE sku='P117-P-1'")
    $unit=[long](Db "SELECT base_unit_id FROM products WHERE id=$product")
    $balance=[long](Db "SELECT id FROM stock_balances WHERE location_id=$location AND product_id=$product")
    $supplier=[long](Db "SELECT id FROM suppliers WHERE code='P117-SUP'")
    $customer=[long](Db "SELECT id FROM customers WHERE code='P117-CUST'")
    $receipt=Prepare-Receipt
    $null=Api "/api/v1/goods-receipts/$receipt/post" 200 POST @{version=2} -Key
    Seed-Issue
    $pendingReceipt=Prepare-Receipt
    $null=Db 'ANALYZE'
    $hw=Get-CimInstance Win32_Processor|Select-Object -First 1
    $ram=(Get-CimInstance Win32_ComputerSystem).TotalPhysicalMemory
    $engine=(& docker info --format '{{.NCPU}} CPUs; {{.MemTotal}} bytes').Trim()
    @("Jar SHA-256 $((Get-FileHash -LiteralPath $Jar).Hash)",
      "Host $($hw.Name); $($hw.NumberOfCores) cores, $($hw.NumberOfLogicalProcessors) threads; $([math]::Round($ram/1GB,2)) GiB RAM",
      "Docker $engine","PostgreSQL $(Db 'SHOW server_version')","JVM heap 256 to 768 MiB, timezone UTC",
      "Loopback authenticated sequential HTTP; 5 warmups and $Samples samples")|Set-Content "$prefix-environment.log"
    Db "SELECT json_build_object(
     'warehouses',(SELECT count(*) FROM warehouses WHERE code LIKE 'P117-W-%'),
     'locations',(SELECT count(*) FROM locations WHERE code LIKE 'P117-L-%'),
     'products',(SELECT count(*) FROM products WHERE sku LIKE 'P117-P-%'),
     'batches',(SELECT count(*) FROM batches WHERE batch_number='P117-LOT'),
     'balances',(SELECT count(*) FROM stock_balances),'pools',(SELECT count(*) FROM inventory_valuations),
     'purchase_orders',(SELECT count(*) FROM purchase_orders),'purchase_lines',(SELECT count(*) FROM purchase_order_items),
     'sales_orders',(SELECT count(*) FROM sales_orders),'sales_lines',(SELECT count(*) FROM sales_order_items),
     'receipts',(SELECT count(*) FROM goods_receipts),'issues',(SELECT count(*) FROM goods_issues),
     'movements',(SELECT count(*) FROM stock_movements),'reservations',(SELECT count(*) FROM stock_reservations),
     'count_sessions',(SELECT count(*) FROM stocktaking_sessions),'count_coordinates',(SELECT count(*) FROM stocktaking_coordinates))"|Set-Content "$prefix-fixtures.json"

    $root='/api/v1/reports'
    $movement="$root/inventory/movements?postedFrom=2025-05-31T17:00:00Z&postedBefore=2025-06-30T17:00:00Z"
    $late="$movement&limit=100"
    for($i=0;$i -lt 30;$i++){
        $page=Api $late
        if(-not $page.nextCursor){throw 'The deep movement page is unavailable'}
        $late="$movement&limit=100&cursor=$($page.nextCursor)"
    }
    $workloads=@(
      @{name='purchase_broad';path="$root/purchasing";expected=200},
      @{name='sales_broad';path="$root/sales";expected=200},
      @{name='dashboard_broad';path="$root/dashboard?from=2025-06-01&to=2025-07-01";expected=200},
      @{name='purchase_csv_9602';path="$root/exports/purchasing";expected=200},
      @{name='sales_csv_9601';path="$root/exports/sales";expected=200},
      @{name='purchase_narrow';path="$root/purchasing?warehouseId=$cold&productId=$product";expected=200},
      @{name='sales_narrow';path="$root/sales?warehouseId=$cold&productId=$product";expected=200},
      @{name='dashboard_narrow';path="$root/dashboard?warehouseId=$cold&from=2025-06-01&to=2025-06-08";expected=200},
      @{name='inventory_broad';path="$root/inventory/quantities";expected=200},
      @{name='inventory_narrow';path="$root/inventory/quantities?warehouseId=$warehouse&productId=$product";expected=200},
      @{name='valuation_broad';path="$root/inventory/valuations?groupBy=WAREHOUSE";expected=200},
      @{name='warehouse_broad';path="$root/warehouses";expected=200},
      @{name='batch_broad';path="$root/batches?horizonDays=30";expected=200},
      @{name='stocktaking_broad';path="$root/stocktaking";expected=200},
      @{name='stocktaking_narrow_review';path="$root/stocktaking?warehouseId=$cold&includeVariance=true&groupBy=WAREHOUSE";expected=200},
      @{name='movement_narrow';path="$movement&warehouseId=$warehouse&productId=$product";expected=200},
      @{name='movement_first';path="$movement&limit=100";expected=200},
      @{name='movement_after_3000';path=$late;expected=200},
      @{name='movement_export_near_cap';path="$root/exports/inventory-movements?postedFrom=2025-05-31T17:00:00Z&postedBefore=2025-06-29T17:00:00Z";expected=200},
      @{name='movement_export_overflow';path=$movement.Replace('/inventory/movements','/exports/inventory-movements');expected=413}
    )
    foreach($case in $workloads){Measure-Case $case}
    foreach($setting in @("auto_explain.log_min_duration='2ms'",'auto_explain.log_analyze=on',
        'auto_explain.log_buffers=on','auto_explain.log_timing=off')){
        $null=Db "ALTER SYSTEM SET $setting" postgres
    }
    $null=Db 'SELECT pg_reload_conf()' postgres
    Start-Sleep -Milliseconds 500
    $since=[DateTimeOffset]::UtcNow.ToString('yyyy-MM-ddTHH:mm:ssZ')
    foreach($case in $workloads){
        $r=End-Request (Begin-Request $case.path)
        Write-Host "Plan $($case.name) HTTP $($r.Status)"
    }
    $old=$ErrorActionPreference
    $ErrorActionPreference='Continue'
    & docker logs --since $since $container 2>&1|ForEach-Object {$_.ToString()}|Set-Content "$prefix-plans.log"
    $ErrorActionPreference=$old
    $null=Db "ALTER SYSTEM SET auto_explain.log_min_duration='-1'" postgres
    $null=Db 'SELECT pg_reload_conf()' postgres

    $point="$root/inventory/valuations?warehouseId=$warehouse&productId=$product"
    $before=(Api $point).rows[0]
    $hold="BEGIN; SELECT id FROM warehouses WHERE id=$warehouse FOR UPDATE; SELECT pg_sleep(5); COMMIT"
    $holder=@{FilePath=(Get-Command docker.exe).Source;WindowStyle='Hidden';PassThru=$true
        ArgumentList=@('exec',$container,'psql','-X','-qAt','-U','postgres','-d','reportperf','-c',('"{0}"' -f $hold))
        RedirectStandardOutput="$prefix-lock-holder.log";RedirectStandardError="$prefix-lock-holder.err.log"}
    $null=Start-Process @holder
    $locked=$false
    for($i=0;$i -lt 20;$i++){
        if((Db "SELECT count(*) FROM pg_stat_activity WHERE wait_event='PgSleep' AND query LIKE '%FOR UPDATE%pg_sleep(5)%'") -eq '1'){
            $locked=$true;break
        }
        Start-Sleep -Milliseconds 100
    }
    if(-not $locked){throw 'Warehouse lock holder was not observed'}
    $writer=Begin-Request "/api/v1/goods-receipts/$pendingReceipt/post" POST @{version=2} -Key
    $overlap=End-Request (Begin-Request $point) -Parse
    $blocked=0
    for($i=0;$i -lt 10 -and $blocked -lt 1;$i++){
        $blocked=[int](Db "SELECT count(*) FROM pg_stat_activity WHERE usename='bench_app' AND cardinality(pg_blocking_pids(pid))>0")
    }
    $posted=End-Request $writer
    $after=(Api $point).rows[0]
    if($overlap.Status -ne 200 -or $posted.Status -ne 200 -or $blocked -lt 1 -or
        $overlap.Body.rows[0].inventoryValue -cne $before.inventoryValue -or
        ([decimal]$after.inventoryValue-[decimal]$before.inventoryValue) -ne 250 -or
        ([decimal]$after.physical-[decimal]$before.physical) -ne 5){throw 'Concurrent read/post invariant failed'}
    "Reader $($overlap.TotalMs) ms; writer $($posted.TotalMs) ms; blocked app backends $blocked; value $($before.inventoryValue) -> $($after.inventoryValue); quantity $($before.physical) -> $($after.physical)" |
        Set-Content "$prefix-concurrency.log"
    $null=Api '/api/v1/auth/logout' 200 POST
    $null=Api '/api/v1/auth/logout' 200 POST $null $reviewerToken
}finally{
    $client.Dispose()
    if($server -and -not $server.HasExited){Stop-Process -Id $server.Id}
    & docker stop $container|Out-Null
}

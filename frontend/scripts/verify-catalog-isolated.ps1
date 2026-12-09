param([string]$NodeExecutable='node.exe',[switch]$Inventory,[switch]$Purchasing,[switch]$Sales,[switch]$Operations,[switch]$Stocktaking,[switch]$Reports,[switch]$Administration,[switch]$ReleaseSecurity)
$ErrorActionPreference='Stop'
$frontend=Split-Path -Parent $PSScriptRoot
$backend=Join-Path (Split-Path -Parent $frontend) 'backend'
if((& $NodeExecutable --version) -notmatch '^v24\.') {throw 'Use Node 24.'}
if(Get-NetTCPConnection -State Listen -LocalPort 18083,5175 -ErrorAction SilentlyContinue){throw 'Isolated ports in use.'}
$container='stockflow-phase123-'+[guid]::NewGuid().ToString('N').Substring(0,8)
$launch=$null
$started=$false
$values=@{
 STOCKFLOW_DEV_API_PORT='18083';STOCKFLOW_E2E_PORT='5175';STOCKFLOW_CATALOG_ISOLATED='1'
 BROWSER_AUTH_ORIGIN='https://localhost:5175';APP_ADMIN_BOOTSTRAP_ENABLED='true'
 APP_ADMIN_USERNAME='catalog-fixture-admin';APP_ADMIN_PASSWORD=[guid]::NewGuid().ToString('N')+'Qa7!'
 POSTGRES_PASSWORD=[guid]::NewGuid().ToString('N');SPRING_DATASOURCE_USERNAME='catalog_fixture'
 SPRING_DATASOURCE_URL=$null;SPRING_DATASOURCE_PASSWORD=$null
 JWT_PRIVATE_KEY_PATH=(Resolve-Path (Join-Path $backend 'secrets\jwt-private.pem')).Path
 JWT_PUBLIC_KEY_PATH=(Resolve-Path (Join-Path $backend 'secrets\jwt-public.pem')).Path
}
$values.SPRING_DATASOURCE_PASSWORD=$values.POSTGRES_PASSWORD
$previous=@{}
foreach($key in $values.Keys){$previous[$key]=[Environment]::GetEnvironmentVariable($key,'Process')}
try{
 foreach($key in $values.Keys){[Environment]::SetEnvironmentVariable($key,$values[$key],'Process')}
 & docker run -d --name $container --tmpfs /var/lib/postgresql/data -p '127.0.0.1::5432' -e POSTGRES_USER=catalog_fixture -e POSTGRES_DB=catalog_phase123 -e POSTGRES_PASSWORD postgres:16|Out-Null
 if($LASTEXITCODE -ne 0){throw 'Disposable PostgreSQL failed.'}
 $started=$true
 $binding=& docker port $container '5432/tcp'|Select-Object -First 1
 if($binding -notmatch '^127\.0\.0\.1:(\d+)$' -or $Matches[1] -eq '5432'){throw 'Invalid isolated binding.'}
 $env:SPRING_DATASOURCE_URL="jdbc:postgresql://$binding/catalog_phase123"
 $ready=$false
 foreach($attempt in 1..30){
  & docker exec $container pg_isready -h 127.0.0.1 -U catalog_fixture -d catalog_phase123|Out-Null
  if($LASTEXITCODE -eq 0){$ready=$true;break}
  Start-Sleep -Seconds 1
 }
 if(-not $ready){throw 'Database not ready.'}
 $log=Join-Path $backend 'logs\task12-phase123-isolated'
 $boot="& .\mvnw.cmd spring-boot:run '-Dspring-boot.run.profiles=dev' '-Dspring-boot.run.jvmArguments=-Duser.timezone=UTC' '-Dspring-boot.run.arguments=--server.address=127.0.0.1 --server.port=18083 --spring.datasource.url=$env:SPRING_DATASOURCE_URL --spring.datasource.username=catalog_fixture'"
 $launch=Start-Process powershell.exe -ArgumentList @('-NoProfile','-Command',$boot) -WorkingDirectory $backend -WindowStyle Hidden -RedirectStandardOutput ($log+'.out.log') -RedirectStandardError ($log+'.err.log') -PassThru
 $ready=$false
 foreach($attempt in 1..65){
  $status=& curl.exe --noproxy '*' -s --max-time 1 -o NUL -w '%{http_code}' http://127.0.0.1:18083/actuator/health
  if($status -eq '200'){$ready=$true;break}
  if($launch.HasExited){break}
  Start-Sleep -Seconds 1
 }
 if(-not $ready){throw 'Isolated backend failed. Inspect ignored local logs.'}
 if($Inventory -or $Purchasing -or $Sales -or $Operations -or $Stocktaking -or $Reports -or $Administration -or $ReleaseSecurity){
  Get-Content -Raw (Join-Path $PSScriptRoot 'inventory-fixture.sql')|& docker exec -i $container psql -X -v ON_ERROR_STOP=1 -U catalog_fixture -d catalog_phase123|Out-Null
  if($LASTEXITCODE -ne 0){throw 'Fixture initialization failed.'}
 }
 if($Sales){
  Get-Content -Raw (Join-Path $PSScriptRoot 'sales-fixture.sql')|& docker exec -i $container psql -X -v ON_ERROR_STOP=1 -U catalog_fixture -d catalog_phase123|Out-Null
  if($LASTEXITCODE -ne 0){throw 'Sales fixture failed.'}
 }
 if($Operations -or $Stocktaking -or $Reports -or $Administration -or $ReleaseSecurity){
  Get-Content -Raw (Join-Path $PSScriptRoot 'operations-fixture.sql')|& docker exec -i $container psql -X -v ON_ERROR_STOP=1 -U catalog_fixture -d catalog_phase123|Out-Null
  if($LASTEXITCODE -ne 0){throw 'Operations fixture failed.'}
 }
 $filter=if($ReleaseSecurity){'isolated release security'}elseif($Administration){'isolated administration'}elseif($Reports){'isolated reports'}elseif($Stocktaking){'isolated stocktaking'}elseif($Operations){'isolated operations'}elseif($Sales){'isolated sales'}elseif($Purchasing){'isolated purchasing'}elseif($Inventory){'isolated inventory workflow'}else{'isolated catalog mutation'}
 Push-Location $frontend
 try{
  & $NodeExecutable ./node_modules/@playwright/test/cli.js test --grep $filter
  if($LASTEXITCODE -ne 0){throw 'Isolated browser verification failed.'}
  if($Administration){
   Get-Content -Raw (Join-Path $PSScriptRoot 'administration-audit.sql')|& docker exec -i $container psql -X -v ON_ERROR_STOP=1 -U catalog_fixture -d catalog_phase123
   if($LASTEXITCODE -ne 0){throw 'Administrative audit verification failed.'}
  }
 }finally{Pop-Location}
}finally{
 try{
  if($launch){
   $listener=Get-NetTCPConnection -LocalAddress 127.0.0.1 -LocalPort 18083 -State Listen -ErrorAction SilentlyContinue
   if($listener){
    $process=Get-CimInstance Win32_Process -Filter "ProcessId=$($listener.OwningProcess)"
    if($process.CommandLine -match 'StockFlowApplication' -and $process.CommandLine -match 'server.port=18083'){Stop-Process -Id $listener.OwningProcess -ErrorAction SilentlyContinue}
   }
   if(-not $launch.HasExited){Stop-Process -Id $launch.Id -ErrorAction SilentlyContinue}
  }
  if($started){& docker rm -f $container|Out-Null;if($LASTEXITCODE -ne 0){throw 'Cleanup failed.'};'Disposable PostgreSQL removed.'}
 }finally{foreach($key in $previous.Keys){[Environment]::SetEnvironmentVariable($key,$previous[$key],'Process')}}
}



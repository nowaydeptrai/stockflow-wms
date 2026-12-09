param()
$ErrorActionPreference='Stop'
$repo=Split-Path -Parent (Split-Path -Parent $PSScriptRoot)
$evidence=Join-Path $repo 'backend/logs/task12-phase129-persistent-read.json'
if(-not $env:STOCKFLOW_TEST_USERNAME -or -not $env:STOCKFLOW_TEST_PASSWORD){throw 'Existing test credential variables are required in this PowerShell session.'}
$base='http://127.0.0.1:8080/api/v1'
$token=$null
try{
 $login=Invoke-RestMethod -Uri "$base/auth/login" -Method Post -ContentType 'application/json' -Body (@{username=$env:STOCKFLOW_TEST_USERNAME;password=$env:STOCKFLOW_TEST_PASSWORD}|ConvertTo-Json -Compress)
 $token=$login.data.accessToken
 if(-not $token){throw 'Existing account authentication failed.'}
 $headers=@{Authorization="Bearer $token"}
 $user=Invoke-RestMethod -Uri "$base/auth/me" -Headers $headers
 if($user.data.permissions -notcontains 'REPORT_READ'){throw 'The existing test account needs REPORT_READ for this read-only verification.'}
 $today=[TimeZoneInfo]::ConvertTimeBySystemTimeZoneId([DateTimeOffset]::UtcNow,'SE Asia Standard Time').ToString('yyyy-MM-dd')
 $from=([datetime]::ParseExact($today,'yyyy-MM-dd',$null)).AddDays(-1).ToString('yyyy-MM-dd')
 $paths=@('/reports/dashboard','/reports/inventory/quantities','/reports/inventory/valuations',"/reports/inventory/movements?postedFrom=${from}T00%3A00%3A00%2B07%3A00&postedBefore=${today}T00%3A00%3A00%2B07%3A00",'/reports/purchasing','/reports/sales','/reports/warehouses','/reports/batches?horizonDays=30','/reports/stocktaking')
 $outcomes=@()
 foreach($path in $paths){
  $reply=Invoke-RestMethod -Uri ($base+$path) -Headers $headers
  $rowCount=if($null -ne $reply.data.rows){@($reply.data.rows).Count}else{$null}
  $outcomes+=@{path=$path;success=$reply.success;rows=$rowCount}
 }
 $empty=($outcomes|Where-Object {$null -ne $_.rows -and $_.path -notlike '/reports/warehouses*' -and $_.rows -ne 0}).Count -eq 0
 $record=@{verifiedAt=[DateTimeOffset]::UtcNow.ToString('o');readOnly=$true;emptyBusinessReportRows=$empty;projections=$outcomes;sessionRevoked=$false}
} catch {throw 'Read-only reporting verification did not finish. Check backend availability and existing account reporting grants; no credentials were logged.'}
finally{
 if($token){
  $logout=Invoke-RestMethod -Uri "$base/auth/logout" -Method Post -Headers @{Authorization="Bearer $token"}
  $revoked=$false
  try{Invoke-RestMethod -Uri "$base/auth/me" -Headers @{Authorization="Bearer $token"}|Out-Null}catch{if([int]$_.Exception.Response.StatusCode -eq 401){$revoked=$true}}
  if(-not $logout.success -or -not $revoked){throw 'Verification session revocation was not confirmed.'}
  if($record){$record.sessionRevoked=$true;$record|ConvertTo-Json -Depth 5|Set-Content -Encoding UTF8 -LiteralPath $evidence}
 }
}
'Persistent read-only reports verified; session revoked. Evidence saved in ignored backend/logs/task12-phase129-persistent-read.json.'

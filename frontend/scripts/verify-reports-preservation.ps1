param([string]$EvidenceName='task12-phase129-preservation-after.txt')
$ErrorActionPreference='Stop'
if($EvidenceName -notmatch '^task12-phase[0-9]+-preservation-(before|after)\.txt$'){throw 'Invalid local evidence name.'}
$repo=Split-Path -Parent (Split-Path -Parent $PSScriptRoot)
$baseline=@(Get-Content (Join-Path $repo 'backend/logs/task12-preservation-after.txt'))
if($baseline.Count -ne 47){throw 'Expected 47 accepted fingerprints.'}
$queries=@('BEGIN TRANSACTION ISOLATION LEVEL REPEATABLE READ READ ONLY;')
foreach($line in $baseline){
 $table=$line.Split('|')[0]
 if($table -notmatch '^[a-z_]+$'){throw 'Invalid baseline table.'}
 # The accepted baseline excludes authentication/authorization audit events.
 $where=if($table -eq 'audit_logs'){" WHERE action NOT LIKE 'AUTH_%'"}else{''}
 $queries+="SELECT '$table',count(*),md5(coalesce(string_agg(row_hash,'' ORDER BY row_hash),'')) FROM (SELECT md5(row_to_json(t)::text) AS row_hash FROM $table t$where) s;"
}
$queries+='COMMIT;'
$actual=@(($queries -join "`n")|& docker exec -i stockflow-db psql -X -qAt -v ON_ERROR_STOP=1 -U stockflow -d stockflow)
if($LASTEXITCODE -ne 0){throw 'Read-only preservation query failed.'}
$actual|Set-Content (Join-Path $repo ('backend/logs/'+$EvidenceName))
if($actual.Count -ne 47 -or (Compare-Object $baseline $actual)){Compare-Object $baseline $actual;throw 'Persistent fingerprint mismatch; inspect locally.'}
'PASS: all 47 persistent fingerprints preserved in a read-only repeatable-read transaction.'

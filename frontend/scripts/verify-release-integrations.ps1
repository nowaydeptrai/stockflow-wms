param([string]$NodeExecutable='node.exe')
$ErrorActionPreference='Stop'
$oldProduction=$env:STOCKFLOW_PRODUCTION_E2E
$oldEvidence=$env:STOCKFLOW_EVIDENCE_NAME
try {
 $env:STOCKFLOW_PRODUCTION_E2E='1'
 foreach($name in @('catalog','inventory','purchasing','sales','operations','stocktaking','reports','administration','security')) {
  $env:STOCKFLOW_EVIDENCE_NAME="task12-phase1212-$name-live.json"
  $arguments=@{NodeExecutable=$NodeExecutable}
  if($name -eq 'security'){$arguments.ReleaseSecurity=$true}
  elseif($name -ne 'catalog'){$arguments[$name]=$true}
  Write-Output "Production acceptance: $name"
  & (Join-Path $PSScriptRoot 'verify-catalog-isolated.ps1') @arguments
 }
} finally {
 $env:STOCKFLOW_PRODUCTION_E2E=$oldProduction
 $env:STOCKFLOW_EVIDENCE_NAME=$oldEvidence
}

$ErrorActionPreference = 'Stop'

$privateKey = Join-Path $PSScriptRoot 'secrets\jwt-private.pem'
$publicKey = Join-Path $PSScriptRoot 'secrets\jwt-public.pem'
foreach ($key in @($privateKey, $publicKey)) {
    if (-not (Test-Path -LiteralPath $key -PathType Leaf)) {
        throw "Missing development JWT key at '$key'. Restore the development key pair in backend\secrets."
    }
}

$previousPrivateKey = $env:JWT_PRIVATE_KEY_PATH
$previousPublicKey = $env:JWT_PUBLIC_KEY_PATH
Push-Location -LiteralPath $PSScriptRoot
try {
    $env:JWT_PRIVATE_KEY_PATH = $privateKey
    $env:JWT_PUBLIC_KEY_PATH = $publicKey
    $mavenArguments = @(
        'spring-boot:run'
        '-Dspring-boot.run.profiles=dev'
        '-Dspring-boot.run.arguments=--server.address=127.0.0.1 --server.port=8080'
    )
    & .\mvnw.cmd @mavenArguments
    if ($LASTEXITCODE -ne 0) {
        throw "Backend exited with code $LASTEXITCODE."
    }
} finally {
    $env:JWT_PRIVATE_KEY_PATH = $previousPrivateKey
    $env:JWT_PUBLIC_KEY_PATH = $previousPublicKey
    Pop-Location
}

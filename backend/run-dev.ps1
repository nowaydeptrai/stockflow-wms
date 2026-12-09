$ErrorActionPreference = 'Stop'

$previousPassword = $env:DB_PASSWORD
$previousPrivateKey = $env:JWT_PRIVATE_KEY_PATH
$previousPublicKey = $env:JWT_PUBLIC_KEY_PATH
Push-Location -LiteralPath $PSScriptRoot
try {
    if (-not $env:DB_PASSWORD) {
        $dotenv = Join-Path (Split-Path -Parent $PSScriptRoot) '.env'
        if (-not (Test-Path -LiteralPath $dotenv -PathType Leaf)) {
            throw 'Set DB_PASSWORD in the shell or the ignored root .env.'
        }
        $entries = @(Get-Content -LiteralPath $dotenv | Where-Object { $_ -match '^\s*DB_PASSWORD\s*=' })
        if ($entries.Count -ne 1) {
            throw 'Define exactly one DB_PASSWORD entry in the ignored root .env.'
        }
        $value = ($entries[0] -split '=', 2)[1].Trim()
        if ($value.StartsWith('"') -or $value.StartsWith("'")) {
            $quote = $value[0]
            $end = $value.IndexOf($quote, 1)
            if ($end -lt 1 -or $value.Substring($end + 1).Trim() -notmatch '^(#.*)?$') {
                throw 'Use a single-line DB_PASSWORD in the ignored root .env.'
            }
            $value = $value.Substring(1, $end - 1)
        } else {
            $value = ($value -split '\s+#', 2)[0].TrimEnd()
        }
        if (-not $value) {
            throw 'DB_PASSWORD is empty.'
        }
        $env:DB_PASSWORD = $value
    }

    if (-not $env:JWT_PRIVATE_KEY_PATH) {
        $env:JWT_PRIVATE_KEY_PATH = Join-Path $PSScriptRoot 'secrets\jwt-private.pem'
    }
    if (-not $env:JWT_PUBLIC_KEY_PATH) {
        $env:JWT_PUBLIC_KEY_PATH = Join-Path $PSScriptRoot 'secrets\jwt-public.pem'
    }
    foreach ($key in @($env:JWT_PRIVATE_KEY_PATH, $env:JWT_PUBLIC_KEY_PATH)) {
        if (-not (Test-Path -LiteralPath $key -PathType Leaf)) {
            throw 'A development JWT key is missing. Configure the existing key pair.'
        }
    }

    $mavenArguments = @(
        'spring-boot:run'
        '-Dspring-boot.run.profiles=dev'
        '-Dspring-boot.run.jvmArguments=-Duser.timezone=UTC'
        '-Dspring-boot.run.arguments=--server.address=127.0.0.1 --server.port=8080'
    )
    & .\mvnw.cmd @mavenArguments
    if ($LASTEXITCODE -ne 0) {
        throw "Backend exited with code $LASTEXITCODE."
    }
} finally {
    $env:DB_PASSWORD = $previousPassword
    $env:JWT_PRIVATE_KEY_PATH = $previousPrivateKey
    $env:JWT_PUBLIC_KEY_PATH = $previousPublicKey
    Pop-Location
}

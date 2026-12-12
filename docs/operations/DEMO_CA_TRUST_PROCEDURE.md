# Demo CA trust procedure — CurrentUser installation approved and verified

Owner approved the exact CA on 2026-12-12 and its public certificate was installed in CurrentUser Root after rechecking both SHA-256 pins, self-signature/chain, encrypted RSA-3072 key/certificate match, separate protected passphrase path, restricted file/parent ACLs and absence of issuer/passphrase runtime mounts. No private key was imported. LocalMachine and unrelated roots are unchanged. Ordinary Edge authenticated UI verification remains pending because browser/native automation access is unavailable; API TLS success is not its substitute.

The launcher remains `application-files`; the optional root addition is separately checkpointed and is not automatically removed on launcher stop. Exact install/protection evidence and a preexisting=false, added=true removal checkpoint are retained in ignored `backend/logs/local-demo-ready-20261212/`. Same-host protection does not establish production independent custody. The earlier file-only approval below is historical and superseded only for this exact CurrentUser public certificate.

## Exact reversible removal (procedure only; not executed)

On an owner-requested removal, run from the repository root. This removes only the added exact pinned public root and refuses preexisting/ambiguous identities. It never clears a store or touches LocalMachine:

```powershell
$ErrorActionPreference = 'Stop'
$checkpoint = Get-Content -LiteralPath 'backend/logs/local-demo-ready-20261212/currentuser-trust-checkpoint.json' -Raw | ConvertFrom-Json
$thumb = '4350A6450B4D6142D3CBCBFAB81F25928BCB7FB9'
$derHash = '274d3ba7ad9fad4a42305d69e421db2da5f83e42c64ea0dba5c8b7521ae90095'
if ($checkpoint.preexisted -or -not $checkpoint.added -or $checkpoint.thumbprint -ne $thumb -or $checkpoint.der_sha256 -ne $derHash) { throw 'Removal ownership mismatch' }
$store = [Security.Cryptography.X509Certificates.X509Store]::new('Root','CurrentUser')
$store.Open([Security.Cryptography.X509Certificates.OpenFlags]::ReadWrite)
try {
    $found = @($store.Certificates.Find('FindByThumbprint',$thumb,$false))
    if ($found.Count -ne 1 -or $found[0].HasPrivateKey) { throw 'Exact public root required' }
    $sha = [Security.Cryptography.SHA256]::Create()
    try { $actual = [BitConverter]::ToString($sha.ComputeHash($found[0].RawData)).Replace('-','').ToLowerInvariant() } finally { $sha.Dispose() }
    if ($actual -ne $derHash) { throw 'DER fingerprint mismatch' }
    $store.Remove($found[0])
} finally { $store.Close() }
$store.Open([Security.Cryptography.X509Certificates.OpenFlags]::ReadOnly)
try { if ($store.Certificates.Find('FindByThumbprint',$thumb,$false).Count -ne 0) { throw 'Removal verification failed' } } finally { $store.Close() }
```

Retain the original checkpoint and record removal time/result separately. File-scoped HTTPS should continue to work; ordinary Edge trust will cease unless another approved arrangement exists. Do not bypass warnings. The original future-install/renewal guidance below remains reference material, not a request to install twice or renew again.

# Historical file-only trust procedure

Owner selected **application-specific CA files only** on 2026-12-12. Do not add
or remove Windows CurrentUser or LocalMachine certificates under that approval.
Normal Edge trust acceptance remains pending. Do not bypass browser warnings,
disable verification or use certificate-ignore flags.

The current demo CA is used explicitly by the Python HTTPS clients through
`ssl.create_default_context(cafile=...)`; no global SSL environment variable is
installed. `demo-state.json` selects `trust_mode=application-files`, so launcher
start/stop performs no Windows trust-store operation. The encrypted CA signing key
and its passphrase are in protected sibling directories, separate from runtime;
neither is mounted in the proxy/backend. Same-host path separation is not separate
physical custody. The old CA trust, if present from prior work, is left untouched.

## Current independently verified identity

These are public certificate hashes, never private key material:

- CA PEM file SHA-256: `42ee2c05b94168e44b0b86cc6502d1dd0d6257415b8ffe6355d1fb9207f2809c`.
- CA DER SHA-256: `274d3ba7ad9fad4a42305d69e421db2da5f83e42c64ea0dba5c8b7521ae90095`.
- Windows SHA-1 thumbprint (identifier only): `4350A6450B4D6142D3CBCBFAB81F25928BCB7FB9`.
- CA expiry: **2027-12-12 02:26:39 Asia/Ho_Chi_Minh**.
- Leaf expiry: **2027-03-12 02:26:40 Asia/Ho_Chi_Minh**.
- Leaf SAN: `DNS:localhost`, `IP:127.0.0.1`. Neither is a public-production domain.

Revalidate these identities against the current protected rollover record before
any future action. Later certificate rotation invalidates this procedure's pins.

## Future exact CurrentUser installation — requires separate approval

1. Obtain explicit approval naming this CA, CurrentUser scope, intended Edge client
   and rollback interval. Do not elevate and do not use LocalMachine.
2. Resolve the current `PROD_TLS_CA_FILE` privately from the dedicated demo config.
   Use a new state-file path in protected external storage; never supply a private key.
3. In PowerShell verify before opening a writable store:

```powershell
$caPath = '<privately verified absolute CA certificate path>'
$statePath = '<new protected external trust-checkpoint.json>'
$expectedFile = '42ee2c05b94168e44b0b86cc6502d1dd0d6257415b8ffe6355d1fb9207f2809c'
$expectedDer = '274d3ba7ad9fad4a42305d69e421db2da5f83e42c64ea0dba5c8b7521ae90095'
$expectedThumb = '4350A6450B4D6142D3CBCBFAB81F25928BCB7FB9'
if (Test-Path -LiteralPath $statePath) { throw 'Existing checkpoint refused' }
if ((Get-FileHash -LiteralPath $caPath -Algorithm SHA256).Hash.ToLowerInvariant() -ne $expectedFile) { throw 'CA file mismatch' }
$cert = [System.Security.Cryptography.X509Certificates.X509Certificate2]::new($caPath)
$sha = [System.Security.Cryptography.SHA256]::Create()
try { $der = [BitConverter]::ToString($sha.ComputeHash($cert.RawData)).Replace('-','').ToLowerInvariant() } finally { $sha.Dispose() }
if ($der -ne $expectedDer -or $cert.Thumbprint -ne $expectedThumb) { throw 'CA identity mismatch' }
if ($cert.NotBefore -gt (Get-Date) -or $cert.NotAfter -le (Get-Date).AddDays(30)) { throw 'CA validity insufficient' }
$basic = $cert.Extensions | Where-Object {$_.Oid.Value -eq '2.5.29.19'}
if (-not $basic.CertificateAuthority) { throw 'Not a CA certificate' }
$store = [System.Security.Cryptography.X509Certificates.X509Store]::new('Root','CurrentUser')
$store.Open([System.Security.Cryptography.X509Certificates.OpenFlags]::ReadOnly)
try { $existed = $store.Certificates.Find('FindByThumbprint',$expectedThumb,$false).Count -gt 0 } finally { $store.Close() }
$checkpoint = @{thumbprint=$expectedThumb;der_sha256=$expectedDer;preexisted=$existed;added=$false}
$json = $checkpoint | ConvertTo-Json -Compress
$stream = [IO.File]::Open($statePath,[IO.FileMode]::CreateNew,[IO.FileAccess]::Write,[IO.FileShare]::None)
try { $bytes=[Text.Encoding]::UTF8.GetBytes($json);$stream.Write($bytes,0,$bytes.Length);$stream.Flush() } finally { $stream.Dispose() }
```

4. Only after approval and the checks above, open the SAME CurrentUser store with
   ReadWrite, add `$cert` only if `$existed` is false, and update the protected
   checkpoint's `added` flag. If interrupted between add/checkpoint, stop and inspect
   exact identity instead of guessing ownership. Do not remove a preexisting root.
5. Reopen/read the store and verify exact DER SHA-256/expiry. Use a fresh ordinary
   Edge session, with normal verification enabled, for login, refresh, reads,
   CSRF denial and logout. This acceptance cannot be replaced by API-only checks.
   Record results without credentials/cookies. Keep launcher file-trust mode; this
   optional root addition/removal is a separately controlled client operation.

## Reversible removal — separately approved client operation

Read the protected checkpoint. Remove only when `preexisted=false`, `added=true`
and the exact currently stored certificate matches BOTH the pinned thumbprint and
DER SHA-256. Use `X509Store('Root','CurrentUser')` ReadWrite and `Remove` on that
single matched certificate; retain the checkpoint and record removal. Never clear
a store, delete by subject name, remove an old/unrelated CA or call LocalMachine.
If ownership/identity differs, stop for review. Reverify file-scoped HTTPS afterward;
normal Edge trust will intentionally cease unless another explicitly approved
trust arrangement exists.

## Server certificate rollback limits

The rollover actually exercised old configuration/chain activation, authenticated
HTTPS, then forward activation of the new generation. All prior certificate/key/
launcher-state bytes are retained. The old leaf expires December 15, 2026 at
02:04:13 UTC+7; existing preflight requires >24 hours of leaf validity, so ordinary
guarded rollback becomes unavailable by December 14 at 02:04:13 UTC+7 (or earlier
if another chain/input requirement fails). CA expiry is also enforced. Never alter
the clock, disable TLS validation or substitute an expired chain to claim rollback.
After that boundary, repair forward with a new valid reviewed generation; stop
the demo if a trustworthy forward configuration cannot be established.

## Future leaf renewal with the SAME encrypted CA

No unattended renewal or future credential rotation is implicitly authorized.
The 90-day lifetime avoids the former three-day cycle; the watchdog warns about
both leaf and CA expiry. Do not use the legacy adjacent-key, three-day TLS helper
on this layout: it now refuses before stopping ingress if the adjacent issuer key
is absent.

For an authorized renewal, resolve `ca_issuer_directory` privately from the pinned
demo state and its sibling protected passphrase directory. Create a NEW protected
leaf generation. Use the existing no-network reviewed crypto image to generate
the new RSA-3072 leaf key/CSR, sign with `/issuer/ca.key` using
`-passin file:/pass/ca-password.secret`, the existing `leaf.ext`, SHA-256 and a new
random serial. Mount issuer/passphrase READ-ONLY, leaf output separately, and never
mount the issuer in a runtime service. Request 90 days only if the CA has enough
remaining validity plus review margin; otherwise obtain CA rollover approval.
Retain the old generation.

Verify key pair, chain, DNS/IP SAN, purpose and remaining validity, then stage the
candidate on a separate loopback HTTPS listener exactly as in the accepted CA
rollover. Change ONLY leaf/key paths in the dedicated demo configuration; leave
the CA path/hash/thumbprint and file-trust mode unchanged. Recreate only the proxy,
verify served identity and authenticated HTTPS, and roll back the prior leaf/key
paths if necessary while the old generation still satisfies preflight. Record
actual expiry and alert behavior. No Windows store update is needed when the CA
identity is unchanged.

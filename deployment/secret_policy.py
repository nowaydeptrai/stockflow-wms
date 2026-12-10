"""Local file-secret policy and permissions; never prints secret values."""
import json
import os
from pathlib import Path
import re
import stat
import subprocess

ROOT = Path(__file__).resolve().parent.parent
PASSWORD_KEYS = ('PROD_DB_ADMIN_PASSWORD_FILE', 'PROD_DB_MIGRATION_PASSWORD_FILE', 'PROD_DB_RUNTIME_PASSWORD_FILE')
FILE_KEYS = PASSWORD_KEYS + ('PROD_JWT_PRIVATE_KEY_FILE', 'PROD_JWT_PUBLIC_KEY_FILE', 'PROD_TLS_CERT_FILE', 'PROD_TLS_KEY_FILE', 'PROD_TLS_CA_FILE')


def password_policy(data):
    clean = data.rstrip(b'\r\n')
    if not 32 <= len(clean) <= 72 or clean != clean.strip() or not all(33 <= byte <= 126 for byte in clean):
        raise ValueError('Secret must contain 32–72 printable ASCII bytes without whitespace')
    if len(set(clean)) < 12 or re.match(rb'(?i)(?:change.?me|replace.?me|your.?|example|password|stockflow|admin|secret|default|dummy|development)', clean):
        raise ValueError('Insecure default or obvious low-complexity secret rejected')
    return clean


def permissions(paths):
    paths = [Path(path).resolve() for path in paths]
    if os.name == 'nt':
        # Read only ACL metadata, never interpolate private values or path text
        # into PowerShell. JSON paths are delivered through stdin.
        script = r"""
$paths = [Console]::In.ReadToEnd() | ConvertFrom-Json
$owner = [Security.Principal.WindowsIdentity]::GetCurrent().User.Value
$allowed = @($owner, 'S-1-5-18', 'S-1-5-32-544')
$ok = $true
foreach ($path in $paths) {
  foreach ($item in @($path, [IO.Path]::GetDirectoryName($path))) {
    $acl = Get-Acl -LiteralPath $item -ErrorAction Stop
    foreach ($rule in $acl.GetAccessRules($true,$true,[Security.Principal.SecurityIdentifier])) {
      if ($rule.AccessControlType -eq 'Allow' -and $rule.IdentityReference.Value -notin $allowed) { $ok = $false }
    }
  }
}
if (-not $ok) { exit 7 }
"""
        result = subprocess.run(['powershell', '-NoProfile', '-NonInteractive', '-Command', script],
                                input=json.dumps([str(p) for p in paths]).encode(), capture_output=True)
        if result.returncode:
            raise ValueError('Secret files and parent ACLs must restrict access to owner/System/administrators')
    else:
        for path in paths:
            if path.parent.stat().st_uid != os.getuid() or stat.S_IMODE(path.parent.stat().st_mode) & 0o077:
                raise ValueError('Secret parent must be owner-controlled mode 0700')
            if path.stat().st_mode & 0o222:
                raise ValueError('Published secret generation files must be read-only')


def validate_files(values):
    files, passwords = [], []
    for key in FILE_KEYS:
        raw = Path(values.get(key, ''))
        if not raw.is_absolute() or raw.is_symlink() or not raw.is_file() or not 0 < raw.stat().st_size <= 1048576:
            raise ValueError('Secret/certificate must be an existing nonempty nonsymlink absolute file')
        path = raw.resolve()
        if path.is_relative_to(ROOT) and not path.is_relative_to(ROOT / 'backend/logs/phase135'):
            raise ValueError('Production secrets must be outside Git; disposable Phase 13.5 evidence is isolated')
        if key in PASSWORD_KEYS:
            passwords.append(password_policy(path.read_bytes()))
        files.append(path)
    if len(set(files)) != len(files) or len(set(passwords)) != len(passwords):
        raise ValueError('Secret files and database credentials must be distinct')
    permissions(files)
    return files

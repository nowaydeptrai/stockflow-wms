"""TLS input validation and deterministic Nginx rendering; no secret output."""
import ipaddress
import json
from pathlib import Path
import re
import subprocess

ROOT = Path(__file__).resolve().parent.parent


def topology(values):
    host = values.get('PROD_HOSTNAME', '').lower()
    if len(host) > 253 or not re.fullmatch(r'[a-z0-9](?:[a-z0-9.-]*[a-z0-9])?', host) or any(
            not label or len(label) > 63 or label.startswith('-') or label.endswith('-') for label in host.split('.')):
        raise ValueError('Use a valid literal DNS hostname')
    port = int(values.get('PROD_HTTPS_PORT', '8443'))
    if not 1024 <= port <= 65535 or port == int(values.get('PROD_HTTP_PORT', '8088')):
        raise ValueError('Use distinct unprivileged HTTP and HTTPS ports')
    authority = host if port == 443 else host + ':' + str(port)
    if values.get('PROD_BROWSER_ORIGIN') != 'https://' + authority:
        raise ValueError('Browser origin must exactly match the configured HTTPS authority')
    subnet = ipaddress.ip_network(values.get('PROD_APP_SUBNET', ''), strict=True)
    proxy = ipaddress.ip_address(values.get('PROD_PROXY_APP_IP', ''))
    if subnet.version != 4 or not subnet.is_private or subnet.prefixlen != 24 or proxy not in subnet or proxy in (subnet.network_address, subnet.broadcast_address):
        raise ValueError('Use a dedicated private /24 and a usable proxy address inside it')
    values['PROD_HOSTNAME'] = host
    values['PROD_TRUSTED_PROXY_REGEX'] = re.escape(str(proxy))
    values['PROD_BACKEND_APP_IP'] = str(next(address for address in subnet.hosts()
                                           if address != proxy and address != subnet.network_address + 1))
    return host, port, authority, subnet


def prepare(values):
    host, port, authority, subnet = topology(values)
    files = []
    for key in ('PROD_TLS_CERT_FILE', 'PROD_TLS_KEY_FILE', 'PROD_TLS_CA_FILE'):
        file = Path(values.get(key, ''))
        if not file.is_absolute() or not file.is_file() or not 0 < file.stat().st_size < 1048576:
            raise ValueError('TLS certificate/key/CA must be existing nonempty external files')
        file = file.resolve()
        if file.is_relative_to(ROOT / 'backend/secrets') or str(file) in (values['PROD_JWT_PRIVATE_KEY_FILE'], values['PROD_JWT_PUBLIC_KEY_FILE']):
            raise ValueError('TLS material must be separate from development and JWT keys')
        files.append(file)
    if len(set(files)) != 3:
        raise ValueError('TLS certificate, key and CA must use distinct files')
    cert, key, ca = files
    base = ['docker', 'run', '--rm', '--network', 'none', '--user', '101:101', '--read-only']
    for file, target in zip(files, ('tls.crt', 'tls.key', 'ca.crt')):
        base += ['--mount', f'type=bind,src={file},dst=/proof/{target},readonly']
    base += ['--entrypoint', 'sh', values['PROD_BACKEND_IMAGE'], '-c']
    verification = (
        'set -eu; openssl pkey -in /proof/tls.key -check -noout >/dev/null 2>&1; '
        'openssl x509 -in /proof/tls.crt -checkend 86400 -noout >/dev/null 2>&1; '
        f'openssl verify -purpose sslserver -verify_hostname {host} -CAfile /proof/ca.crt /proof/tls.crt >/dev/null 2>&1; '
        'cert=$(openssl x509 -in /proof/tls.crt -pubkey -noout | openssl pkey -pubin -outform DER | openssl dgst -sha256); '
        'key=$(openssl pkey -in /proof/tls.key -pubout -outform DER | openssl dgst -sha256); test "$cert" = "$key"'
    )
    result = subprocess.run(base + [verification], capture_output=True, timeout=30)
    if result.returncode:
        raise ValueError('TLS key access, pair, chain, hostname or expiry validation failed; values withheld')
    networks = subprocess.run(['docker', 'network', 'ls', '--format', '{{.ID}}'], capture_output=True, check=True).stdout.decode().split()
    if networks:
        records = json.loads(subprocess.check_output(['docker', 'network', 'inspect', *networks]))
        for record in records:
            if (record.get('Labels') or {}).get('com.docker.compose.project') == values['PROD_PROJECT_NAME']:
                continue
            for config in record.get('IPAM', {}).get('Config', []) or []:
                if config.get('Subnet'):
                    other = ipaddress.ip_network(config['Subnet'])
                    if other.version == 4 and subnet.overlaps(other):
                        raise ValueError('Application subnet overlaps another Docker network')
    directory = Path(values.get('PROD_PROXY_CONFIG_DIR', ''))
    if not directory.is_absolute():
        raise ValueError('Use an absolute dedicated generated proxy configuration directory')
    directory = directory.resolve()
    if directory.is_relative_to(ROOT) and not any(directory.is_relative_to(ROOT / f'backend/logs/{phase}') for phase in ('phase134', 'phase135')):
        raise ValueError('Generated TLS configuration must not overwrite repository or development inputs')
    marker = directory / 'phase134.generated'
    if directory.exists() and any(directory.iterdir()) and (not marker.is_file() or marker.read_text() != 'StockFlow Phase 13.4\n'):
        raise ValueError('Refusing to overwrite an unrelated configuration directory')
    directory.mkdir(parents=True, exist_ok=True, mode=0o755)
    directory.chmod(0o755)
    source = ROOT / 'deployment/nginx'
    replacements = {'@@HOST@@': host, '@@AUTHORITY@@': authority, '@@HTTPS_PORT@@': str(port)}
    inputs = {'proxy.conf': 'edge.https.conf.template', 'proxy-headers.inc': 'proxy-headers.inc.template',
              'security-headers.inc': 'security-headers.inc', 'frontend.conf': 'frontend.static.conf'}
    for output, template in inputs.items():
        text = (source / template).read_text()
        for token, value in replacements.items():
            text = text.replace(token, value)
        target = directory / output
        if target.is_symlink():
            raise ValueError('Refusing a generated configuration symlink')
        if not target.exists() or target.read_text() != text:
            if target.exists():
                target.chmod(0o644)
            target.write_text(text, encoding='utf-8')
            target.chmod(0o444)
    marker.write_text('StockFlow Phase 13.4\n')
    values['PROD_PROXY_CONFIG_DIR'] = directory.as_posix()
    # Test the same UID, read-only mounts and parsed TLS config used at runtime.
    check = ['docker', 'run', '--rm', '--network', 'none', '--read-only', '--user', '101:101',
             '--tmpfs', '/tmp:rw,noexec,nosuid,size=32m,mode=1777',
             '--mount', f'type=bind,src={directory},dst=/etc/stockflow,readonly',
             '--mount', f'type=bind,src={cert},dst=/run/secrets/tls.crt,readonly',
             '--mount', f'type=bind,src={key},dst=/run/secrets/tls.key,readonly',
             '--entrypoint', 'nginx', values['PROD_FRONTEND_IMAGE'], '-c', '/etc/stockflow/proxy.conf', '-t']
    if subprocess.run(check, capture_output=True, timeout=30).returncode:
        raise ValueError('Nginx rejected generated TLS configuration; values withheld')

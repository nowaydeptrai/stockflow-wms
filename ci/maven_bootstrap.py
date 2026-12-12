"""Pinned Maven bootstrap. Only transport failures are retried; reports contain no raw messages."""
import argparse
from datetime import datetime, timezone
from email.utils import parsedate_to_datetime
import errno
import hashlib
import http.client
import json
import os
from pathlib import Path, PurePosixPath
import re
import socket
import ssl
import stat
import subprocess
import tempfile
import time
import urllib.error
import urllib.request
import zipfile

ROOT = Path(__file__).resolve().parent.parent
REPORT = ROOT/'backend/logs/phase137/pipeline/diagnostics/maven-bootstrap.json'
TRANSIENT_HTTP = {408, 425, 429, 500, 502, 503, 504}
MAX_ARCHIVE = 32*1024*1024


class BootstrapFailure(RuntimeError):
    def __init__(self, stage, reason, transient=False, http_status=None):
        self.stage, self.safe_reason = stage, reason
        self.transient, self.http_status = transient, http_status
        self.retry_after = None
        super().__init__(reason)


def configuration(root):
    properties = root/'backend/.mvn/wrapper/maven-wrapper.properties'
    values = dict(line.strip().split('=', 1) for line in properties.read_text().splitlines()
                  if '=' in line and not line.lstrip().startswith('#'))
    url, digest = values.get('distributionUrl', ''), values.get('distributionSha256Sum', '')
    match = re.fullmatch(r'https://repo\.maven\.apache\.org/maven2/org/apache/maven/apache-maven/(\d+\.\d+\.\d+)/apache-maven-\1-bin\.zip', url)
    if not match or not re.fullmatch('[a-f0-9]{64}', digest):
        raise BootstrapFailure('configuration', 'invalid_official_source_or_sha256_pin')
    return {'url': url, 'sha256': digest, 'version': match[1]}


def keys(root, config):
    pom = hashlib.sha256((root/'backend/pom.xml').read_bytes()).hexdigest()
    identity = 'maven-v1-'+config['version']+'-'+config['sha256']
    return identity, identity+'-jdk21-'+pom


def safe_repository(folder):
    if folder.is_symlink():
        return False
    for path in folder.rglob('*') if folder.exists() else []:
        if path.is_symlink():
            return False
        if path.is_file() and not (path.suffix in {'.jar', '.pom', '.sha1', '.sha256', '.sha512', '.md5', '.asc'}
                                   or path.name == '_remote.repositories'
                                   or re.fullmatch(r'maven-metadata(?:-[A-Za-z0-9_.-]+)?\.xml', path.name)):
            return False
    return True


def classify(error):
    if isinstance(error, BootstrapFailure):
        return error
    if isinstance(error, urllib.error.HTTPError):
        failure = BootstrapFailure('download', 'http_status', error.code in TRANSIENT_HTTP, error.code)
        hint = (error.headers or {}).get('Retry-After', '')
        if hint and failure.transient:
            try:
                failure.retry_after = max(0, int(hint) if hint.isdigit() else int((parsedate_to_datetime(hint)-datetime.now(timezone.utc)).total_seconds())+1)
            except (ValueError, TypeError, OverflowError):
                pass
        return failure
    reason = error.reason if isinstance(error, urllib.error.URLError) else error
    if isinstance(reason, ssl.SSLError):
        return BootstrapFailure('download', 'tls_validation_or_handshake_failure')
    if isinstance(reason, (TimeoutError, socket.timeout)):
        return BootstrapFailure('download', 'network_timeout', True)
    if isinstance(reason, http.client.IncompleteRead):
        return BootstrapFailure('download', 'incomplete_transfer', True)
    if isinstance(reason, (ConnectionResetError, ConnectionAbortedError, http.client.RemoteDisconnected)):
        return BootstrapFailure('download', 'connection_failure', True)
    if isinstance(reason, socket.gaierror):
        return BootstrapFailure('download', 'dns_temporary' if reason.errno == socket.EAI_AGAIN else 'dns_permanent', reason.errno == socket.EAI_AGAIN)
    if isinstance(reason, OSError) and reason.errno in {errno.ECONNRESET, errno.ECONNREFUSED, errno.ETIMEDOUT, errno.ENETUNREACH, errno.EHOSTUNREACH}:
        return BootstrapFailure('download', 'connection_failure', True)
    return BootstrapFailure('download', 'unclassified_download_failure')


class OfficialRedirects(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        # No alternate mirror, credential-bearing URL or insecure redirect is accepted.
        if newurl != req.full_url:
            raise BootstrapFailure('download', 'redirect_refused', http_status=code)
        return super().redirect_request(req, fp, code, msg, headers, newurl)


def fetch(url, destination):
    opener = urllib.request.build_opener(OfficialRedirects())
    request = urllib.request.Request(url, headers={'User-Agent': 'StockFlow-pinned-Maven-bootstrap/1'})
    started, size = time.monotonic(), 0
    with opener.open(request, timeout=15) as response, destination.open('wb') as stream:
        if response.status != 200 or response.geturl() != url:
            raise BootstrapFailure('download', 'unexpected_response', http_status=response.status)
        announced = response.headers.get('Content-Length')
        if announced is not None and (not announced.isdigit() or int(announced) > MAX_ARCHIVE):
            raise BootstrapFailure('download', 'invalid_archive_size')
        while True:
            data = response.read(128*1024)
            if not data:
                break
            size += len(data)
            if size > MAX_ARCHIVE:
                raise BootstrapFailure('download', 'archive_size_limit')
            if time.monotonic()-started > 45:
                raise BootstrapFailure('download', 'network_timeout', True)
            stream.write(data)
        if announced is not None and size != int(announced):
            raise BootstrapFailure('download', 'incomplete_transfer', True)
    return 200


def verify_archive(path, config):
    if path.is_symlink() or not path.is_file() or path.stat().st_size > MAX_ARCHIVE:
        raise BootstrapFailure('checksum', 'unsafe_cached_archive')
    if hashlib.sha256(path.read_bytes()).hexdigest() != config['sha256']:
        raise BootstrapFailure('checksum', 'sha256_mismatch')


def archive(config, cache, report, downloader=fetch, sleep=time.sleep, require_cached=False):
    if cache.is_symlink():
        raise BootstrapFailure('cache', 'unsafe_cache_directory')
    cache.mkdir(parents=True, exist_ok=True)
    path = cache/(config['version']+'-'+config['sha256']+'.zip')
    report['cache_hit'] = path.exists() or path.is_symlink()
    if report['cache_hit']:
        verify_archive(path, config)
        report['checksum'] = 'PASS'
        return path
    if require_cached:
        raise BootstrapFailure('cache', 'warm_cache_missing')
    for attempt in range(1, 5):
        with tempfile.TemporaryDirectory(prefix='download-', dir=cache) as temp:
            candidate = Path(temp)/'maven.zip'
            try:
                status = downloader(config['url'], candidate)
            except Exception as error:
                failure = classify(error)
                event = {'attempt': attempt, 'stage': failure.stage, 'reason': failure.safe_reason,
                         'http_status': failure.http_status, 'transient': failure.transient}
                report['attempts'].append(event)
                if not failure.transient or attempt == 4:
                    raise failure from None
                if failure.retry_after is not None and failure.retry_after > 60:
                    raise BootstrapFailure('download', 'retry_after_exceeds_budget', http_status=failure.http_status) from None
                event['backoff_seconds'] = max(2**(attempt-1), failure.retry_after or 0)
                sleep(event['backoff_seconds'])
                continue
            report['attempts'].append({'attempt': attempt, 'stage': 'download', 'http_status': status, 'reason': 'download_complete', 'bytes': candidate.stat().st_size})
            # Integrity failures happen outside the retry handler and never trigger another request.
            verify_archive(candidate, config)
            report['checksum'] = 'PASS'
            candidate.replace(path)
            return path


def entries(bundle, config):
    prefix = 'apache-maven-'+config['version']
    rows, names, size = [], set(), 0
    for item in bundle.infolist():
        name = PurePosixPath(item.filename)
        size += item.file_size
        mode = item.external_attr >> 16
        if (name.is_absolute() or '..' in name.parts or '\\' in item.filename or ':' in item.filename
                or not name.parts or name.parts[0] != prefix or item.filename in names
                or stat.S_ISLNK(mode) or len(item.filename) > 240 or len(names) > 2000 or size > 128*1024*1024):
            raise BootstrapFailure('extraction', 'unsafe_archive_entry')
        names.add(item.filename)
        rows.append((item, Path(*name.parts[1:])))
    return rows


def extract(path, config, runtime):
    runtime.mkdir(parents=True, exist_ok=True)
    home = Path(tempfile.mkdtemp(prefix='verified-maven-', dir=runtime))
    try:
        with zipfile.ZipFile(path) as bundle:
            rows = entries(bundle, config)
            for item, relative in rows:
                destination = home/relative
                if item.is_dir():
                    destination.mkdir(parents=True, exist_ok=True)
                else:
                    destination.parent.mkdir(parents=True, exist_ok=True)
                    with destination.open('xb') as stream:
                        stream.write(bundle.read(item))
                    if os.name != 'nt':
                        destination.chmod(0o555 if relative.as_posix().startswith('bin/') else 0o444)
    except BootstrapFailure:
        raise
    except (OSError, zipfile.BadZipFile, RuntimeError):
        raise BootstrapFailure('extraction', 'archive_extraction_failed') from None
    return home


def verified_launcher(root):
    """Recheck cached bytes and the fresh extracted tree immediately before CI execution."""
    config = configuration(root)
    home, path = Path(os.environ['CI_MAVEN_HOME']), Path(os.environ['CI_MAVEN_ARCHIVE'])
    if os.environ.get('CI_MAVEN_REPOSITORY') and not safe_repository(Path(os.environ['CI_MAVEN_REPOSITORY'])):
        raise BootstrapFailure('cache', 'unsafe_dependency_repository')
    verify_archive(path, config)
    with zipfile.ZipFile(path) as bundle:
        rows = entries(bundle, config)
        expected = {relative.as_posix() for item, relative in rows if not item.is_dir()}
        contents = list(home.rglob('*'))
        if home.is_symlink() or any(p.is_symlink() for p in contents) or {p.relative_to(home).as_posix() for p in contents if p.is_file()} != expected:
            raise BootstrapFailure('launcher', 'extracted_distribution_changed')
        for item, relative in rows:
            target = home/relative
            if not item.is_dir() and (target.is_symlink() or not target.is_file() or hashlib.sha256(target.read_bytes()).digest() != hashlib.sha256(bundle.read(item)).digest()):
                raise BootstrapFailure('launcher', 'extracted_distribution_changed')
    return home/'bin'/('mvn.cmd' if os.name == 'nt' else 'mvn')


def wrapper_probe(root, report):
    """One bounded reproduction of the original cold wrapper, never a test rerun."""
    from backend_diagnostics import log_facts
    with tempfile.TemporaryDirectory(prefix='stockflow-wrapper-probe-') as temp:
        env = dict(os.environ, MAVEN_USER_HOME=temp, MVNW_VERBOSE='true')
        for key in ('MVNW_REPOURL', 'MVNW_USERNAME', 'MVNW_PASSWORD'):
            env.pop(key, None)
        args = [str(root/'backend/mvnw.cmd'), '-v'] if os.name == 'nt' else ['timeout', '-s', 'TERM', '-k', '5', '85', 'sh', './mvnw', '-v']
        try:
            result = subprocess.run(args, cwd=root/'backend', env=env, capture_output=True, timeout=95)
            output = result.stdout+result.stderr
            facts = log_facts(output)
            engine = 'wget' if b'using wget' in output else 'curl' if b'using curl' in output else 'powershell_webclient' if os.name == 'nt' else 'java_or_unclassified'
            timed_out = result.returncode in (124, 137)
            report['original_wrapper_probe'] = dict(facts, exit_code=result.returncode, downloader=engine, timeout=timed_out)
            if result.returncode:
                markers, statuses = facts['markers'], facts['http_status_codes']
                if 'checksum_failure' in markers:
                    raise BootstrapFailure('checksum', 'original_wrapper_sha256_mismatch')
                if 'tls_failure' in markers:
                    raise BootstrapFailure('download', 'original_wrapper_tls_failure')
                if 'wrapper_archive' in markers:
                    raise BootstrapFailure('extraction', 'original_wrapper_extraction_failure')
                failures = [n for n in statuses if n >= 400]
                permanent = [n for n in failures if n not in TRANSIENT_HTTP]
                if permanent:
                    raise BootstrapFailure('wrapper_probe', 'permanent_http_status', http_status=permanent[0])
                if not failures and not timed_out and not any(n in markers for n in ('dns_failure', 'connection_failure')):
                    raise BootstrapFailure('wrapper_probe', 'unclassified_wrapper_failure')
        except subprocess.TimeoutExpired as error:
            facts = log_facts((error.stdout or b'')+(error.stderr or b''))
            report['original_wrapper_probe'] = dict(facts, exit_code=None, timeout=True)


def emit(report):
    REPORT.parent.mkdir(parents=True, exist_ok=True)
    path = REPORT.with_name('maven-cache-size.json') if report['mode'] == 'cache-size' else REPORT.with_name('maven-bootstrap-configuration.json') if report['mode'] == 'prepare' else REPORT
    path.write_text(json.dumps(report, indent=2)+'\n', encoding='utf-8')
    print('Maven bootstrap: '+json.dumps(report, sort_keys=True), flush=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('mode', choices=('prepare', 'install', 'warm', 'cache-size'))
    parser.add_argument('--diagnose-wrapper', action='store_true')
    args = parser.parse_args()
    base = Path(os.environ.get('RUNNER_TEMP', str(ROOT/'.temp')))/'stockflow-maven'
    cache, runtime, repository = base/'archive', base/'runtime', base/'repository'
    report = {'status': 'RUNNING', 'stage': 'configuration', 'attempts': [], 'cache_hit': False,
              'checksum': 'NOT_RUN', 'extraction': 'NOT_RUN', 'mode': args.mode}
    try:
        config = configuration(ROOT)
        distribution_key, dependency_key = keys(ROOT, config)
        report.update(version=config['version'], sha256=config['sha256'])
        if args.mode == 'prepare':
            if os.environ.get('GITHUB_OUTPUT'):
                with open(os.environ['GITHUB_OUTPUT'], 'a', encoding='utf-8') as stream:
                    stream.write('distribution_key='+distribution_key+'\ndependency_key='+dependency_key+'\n')
            report.update(status='PASS', stage='configuration')
        elif args.mode == 'cache-size':
            sizes = {}
            for name, folder, limit in [('distribution', cache, 16*1024*1024), ('dependencies', repository, 256*1024*1024)]:
                files = list(folder.rglob('*')) if folder.exists() else []
                safe = not folder.is_symlink() and not any(p.is_symlink() for p in files)
                if name == 'dependencies':
                    safe = safe and safe_repository(folder)
                size = sum(p.stat().st_size for p in files if p.is_file() and not p.is_symlink())
                sizes[name] = size
                if os.environ.get('GITHUB_OUTPUT'):
                    with open(os.environ['GITHUB_OUTPUT'], 'a', encoding='utf-8') as stream:
                        stream.write(name+'_cache_allowed='+str(safe and 0 < size <= limit).lower()+'\n')
            report.update(status='PASS', stage='cache_size', bytes=sizes)
        else:
            expected_cache = cache/(config['version']+'-'+config['sha256']+'.zip')
            if args.diagnose_wrapper and not expected_cache.exists():
                wrapper_probe(ROOT, report)
            report['stage'] = 'download'
            if args.mode == 'warm' and not cache.exists():
                raise BootstrapFailure('cache', 'warm_cache_missing')
            path = archive(config, cache, report, require_cached=args.mode == 'warm')
            if args.mode == 'warm' and not report['cache_hit']:
                raise BootstrapFailure('cache', 'warm_cache_miss')
            home = extract(path, config, runtime)
            report['extraction'] = 'PASS'
            report['stage'] = 'launcher'
            launcher = home/'bin'/('mvn.cmd' if os.name == 'nt' else 'mvn')
            result = subprocess.run([str(launcher), '--version'], capture_output=True, timeout=60)
            valid = bool(re.search(r'^Apache Maven '+re.escape(config['version'])+r'\b', result.stdout.decode(errors='replace'), re.M))
            report['launcher'] = {'exit_code': result.returncode, 'version_match': valid}
            if result.returncode or not valid:
                raise BootstrapFailure('launcher', 'pinned_maven_launch_failed')
            repository.mkdir(parents=True, exist_ok=True)
            if not safe_repository(repository):
                raise BootstrapFailure('cache', 'unsafe_dependency_repository')
            if os.environ.get('GITHUB_ENV'):
                with open(os.environ['GITHUB_ENV'], 'a', encoding='utf-8') as stream:
                    stream.write('CI_MAVEN_HOME='+str(home)+'\nCI_MAVEN_ARCHIVE='+str(path)+'\nCI_MAVEN_REPOSITORY='+str(repository)+'\n')
            report.update(status='PASS', stage='verified_launcher')
    except Exception as error:
        failure = error if isinstance(error, BootstrapFailure) else BootstrapFailure(report['stage'], 'timeout' if isinstance(error, subprocess.TimeoutExpired) else 'bootstrap_execution_failure')
        report.update(status='FAIL', stage=failure.stage, reason=failure.safe_reason, http_status=failure.http_status)
        if failure.stage == 'checksum':
            report['checksum'] = 'FAIL'
        if failure.stage == 'extraction':
            report['extraction'] = 'FAIL'
    emit(report)
    if args.mode == 'install':
        REPORT.with_name('maven-bootstrap-cold.json').write_text(json.dumps(report, indent=2)+'\n', encoding='utf-8')
    if args.mode == 'warm':
        REPORT.with_name('maven-bootstrap-warm.json').write_text(json.dumps(report, indent=2)+'\n', encoding='utf-8')
    return 0 if report['status'] == 'PASS' else 1


if __name__ == '__main__':
    raise SystemExit(main())

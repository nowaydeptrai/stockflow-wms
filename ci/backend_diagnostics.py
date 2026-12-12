"""Allowlisted backend evidence. Never publish log lines, XML messages or properties."""
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import time
import xml.etree.ElementTree as ET

COUNTS = ('tests', 'failures', 'errors', 'skipped')
MAX_SUITES, MAX_FAILURES, MAX_FRAMES = 100, 50, 12
EXCEPTIONS = {
    'java.lang.IllegalArgumentException', 'java.lang.IllegalStateException',
    'java.lang.NullPointerException', 'java.lang.AssertionError',
    'java.lang.OutOfMemoryError', 'java.lang.ClassNotFoundException',
    'java.lang.NoClassDefFoundError', 'java.lang.UnsatisfiedLinkError',
    'java.io.IOException', 'java.io.FileNotFoundException',
    'java.nio.file.NoSuchFileException', 'java.nio.file.AccessDeniedException',
    'java.net.UnknownHostException', 'java.net.ConnectException',
    'java.net.SocketTimeoutException', 'javax.net.ssl.SSLHandshakeException',
    'java.sql.SQLException', 'org.postgresql.util.PSQLException',
    'org.opentest4j.AssertionFailedError', 'org.opentest4j.MultipleFailuresError',
    'org.springframework.beans.factory.BeanCreationException',
    'org.springframework.beans.factory.UnsatisfiedDependencyException',
    'org.springframework.jdbc.CannotGetJdbcConnectionException',
    'org.apache.maven.lifecycle.LifecycleExecutionException',
    'org.apache.maven.plugin.MojoFailureException',
    'org.apache.maven.plugin.MojoExecutionException',
    'org.apache.maven.plugin.compiler.CompilationFailureException',
}
# These labels are fixed; matching input is never echoed.
MARKERS = {
    'wrapper_configuration': r'cannot read distributionUrl|distributionUrl is not valid',
    'wrapper_download': r'failed to fetch|failed to download|Could not transfer artifact|Could not resolve dependencies',
    'wrapper_archive': r'failed to unzip|failed to untar|not a zipfile|zip END header not found|End-of-central-directory signature',
    'checksum_failure': r'Failed to validate Maven distribution SHA-256',
    'java_home_invalid': r'JAVA_HOME.*(?:not defined correctly|not set)|java/javac command does not exist',
    'executable_missing': r'cannot exec|command not found|No such file or directory',
    'permission_denied': r'Permission denied|AccessDeniedException',
    'launcher_class_missing': r'Could not find or load main class|ClassNotFoundException: org.codehaus.plexus.classworlds',
    'jvm_options': r'Unrecognized VM option|Unrecognized option|Could not create the Java Virtual Machine',
    'memory_failure': r'OutOfMemoryError|Cannot allocate memory|Native memory allocation',
    'dns_failure': r'UnknownHostException|Could not resolve host|unable to resolve host',
    'connection_failure': r'ConnectException|Connection refused|Connection timed out|Connection reset|Read timed out',
    'tls_failure': r'SSLHandshakeException|PKIX path building failed|certificate verify failed|cannot verify.*certificate|Unable to locally verify|GnuTLS.*error',
    'repository_authentication': r'401 Unauthorized|403 Forbidden|status code: (?:401|403)|HTTP Status: (?:401|403)',
    'repository_rate_limit': r'429 Too Many Requests|status code: 429|HTTP Status: 429',
    'compilation_failure': r'COMPILATION ERROR|Compilation failure',
    'surefire_failure': r'There are test failures|<<< FAILURE!|Failed to execute goal.*maven-surefire-plugin',
    'docker_unavailable': r'Could not find a valid Docker environment|client version.*too old|Docker environment.*not found',
    'missing_authorization_matrix': r'docs[/\\]AUTHORIZATION_MATRIX\.md',
    'unknown_lifecycle_phase': r'Unknown lifecycle phase',
    'invalid_cli_option': r'Unrecognized option:|Unable to parse command line options',
}


def report_path(out):
    return out/'diagnostics/backend.json'


def save(out, report):
    path = report_path(out)
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(report, indent=2)+'\n', encoding='utf-8')


def startup(root):
    wrapper = root/'backend'/('mvnw.cmd' if os.name == 'nt' else 'mvnw')
    properties = root/'backend/.mvn/wrapper/maven-wrapper.properties'
    data = wrapper.read_bytes() if wrapper.is_file() else b''
    config = properties.read_text(errors='replace') if properties.is_file() else ''
    url = next((line.split('=', 1)[1].strip() for line in config.splitlines()
                if line.startswith('distributionUrl=')), '')
    version = re.search(r'/apache-maven/(\d+\.\d+\.\d+)/', url)
    # Match the unchanged wrapper's public URL hash; never expose home paths/URLs.
    value = 0
    for char in url:
        value = (value*31+ord(char)) % 4294967296
    home = Path(os.environ.get('MAVEN_USER_HOME', str(Path.home()/'.m2')))
    distribution = home/'wrapper/dists'/('apache-maven-'+version[1] if version else 'unknown')/format(value, 'x')
    java_home = os.environ.get('JAVA_HOME')
    java = Path(java_home)/'bin'/('java.exe' if os.name == 'nt' else 'java') if java_home else None
    launcher = distribution/'bin'/('mvn.cmd' if os.name == 'nt' else 'mvn')
    return {'wrapper_exists': wrapper.is_file(), 'wrapper_executable': os.access(wrapper, os.X_OK),
            'launcher_source': 'verified_ci_archive' if os.environ.get('CI_MAVEN_HOME') else 'wrapper',
            'isolated_dependency_repository': bool(os.environ.get('CI_MAVEN_REPOSITORY')),
            'wrapper_sha256': hashlib.sha256(data).hexdigest(), 'wrapper_crlf_lines': data.count(b'\r\n'),
            'properties_exists': properties.is_file(), 'configured_maven': version[1] if version else None,
            'java_home_set': bool(java_home), 'java_home_executable_exists': java.is_file() if java else False,
            'java_home_executable_runnable': os.access(java, os.X_OK) if java else False,
            'cached_distribution_exists': distribution.is_dir(), 'cached_launcher_exists': launcher.is_file(),
            'cached_launcher_runnable': os.access(launcher, os.X_OK),
            'cached_classworlds_jars': len(list((distribution/'boot').glob('plexus-classworlds-*.jar'))),
            'java_tool_options_present': bool(os.environ.get('JAVA_TOOL_OPTIONS')),
            'jdk_java_options_present': bool(os.environ.get('JDK_JAVA_OPTIONS')),
            'maven_args_present': bool(os.environ.get('MAVEN_ARGS')),
            'maven_opts_present': bool(os.environ.get('MAVEN_OPTS'))}


def prepare(root, out):
    report = {'schema': 1, 'status': 'PREPARED', 'reason': 'before_backend_command',
              'startup': startup(root), 'exit_code': None, 'seconds': None,
              'maven': {}, 'surefire': {'reports_found': 0},
              'privacy': 'fixed classifications and source-validated names/frames; no raw messages, properties or logs'}
    save(out, report)
    return report


def log_facts(data):
    text = data.decode(errors='replace') if isinstance(data, bytes) else data
    facts = {'markers': [name for name, pattern in MARKERS.items() if re.search(pattern, text, re.I)],
             'phases_seen': [], 'exception_types': sorted({name for name in EXCEPTIONS if name in text}),
             'http_status_codes': sorted({int(x) for x in re.findall(
                 r'(?:HTTP(?:/\d(?:\.\d)?)?\s+(?:Status:\s*)?|status code:\s*|error[:\s]+|awaiting response[.\s]*)([1-5]\d\d)\b', text, re.I)})[:20]}
    for plugin, phase in [('resources', 'resources'), ('compiler', 'compile'),
                          ('testResources', 'test_resources'), ('testCompile', 'test_compile'),
                          ('surefire', 'test'), ('jar', 'package'), ('repackage', 'repackage')]:
        if re.search(r'^\[INFO\].*---.*\b'+plugin+r'\b', text, re.M):
            facts['phases_seen'].append(phase)
    maven = re.search(r'Apache Maven (\d+\.\d+\.\d+)(?:\s|$)', text)
    java = re.search(r'Java version: ([0-9][0-9.+_-]{0,39})(?:,|\s|$)', text)
    facts['reported_maven'] = maven[1] if maven else None
    facts['reported_java'] = java[1] if java else None
    # Counts only: even hashes of low-entropy secret-bearing lines can disclose data.
    lines = [line for line in text.splitlines() if line.startswith('[ERROR]')]
    facts['error_lines_total'] = len(lines)
    return facts


def source_index(root):
    index = {}
    for directory in ('main', 'test'):
        for path in (root/'backend/src'/directory/'java').rglob('*.java'):
            text = path.read_text(errors='replace')
            package = re.search(r'^package\s+([\w.]+)\s*;', text, re.M)
            if package:
                # Every emitted name comes from public repository source.
                methods = set(re.findall(r'\b([A-Za-z_$][\w$]*)\s*\(', text))
                index[package[1]+'.'+path.stem] = {'file': path.name, 'methods': methods}
    return index


def safe_type(value, index):
    return value if value in EXCEPTIONS or value in index else 'unclassified_exception'


def frames(text, index):
    result = []
    for line in text.splitlines():
        match = re.fullmatch(r'\s*at ([\w.$]+)\.([\w$<>]+)\(([\w$]+\.java):(\d+)\)\s*', line)
        if not match:
            continue
        cls, method, file, number = match.groups()
        base = cls.split('$', 1)[0]
        known = index.get(base)
        if known and file == known['file'] and (method in known['methods'] or method == '<init>'):
            result.append({'class': base, 'method': method, 'file': file, 'line': int(number)})
    return result[:MAX_FRAMES], len(result)


def report_signatures(root):
    return {path: (path.stat().st_mtime_ns, hashlib.sha256(path.read_bytes()).hexdigest())
            for path in (root/'backend/target/surefire-reports').glob('TEST-*.xml')}


def surefire(root, tests=None, previous=None):
    index = source_index(root)
    counts = {k: 0 for k in COUNTS}
    suites, failed = [], []
    paths = list((root/'backend/target/surefire-reports').glob('TEST-*.xml'))
    selected = []
    for path in paths:
        if tests and path.stem.rsplit('.', 1)[-1] not in tests.split(','):
            continue
        if previous is not None and previous.get(path) == (
                path.stat().st_mtime_ns, hashlib.sha256(path.read_bytes()).hexdigest()):
            raise ValueError('Stale Surefire report')
        selected.append(path)
        suite = ET.parse(path).getroot()
        if suite.tag != 'testsuite' or any(key not in suite.attrib for key in COUNTS):
            raise ValueError('Invalid Surefire suite')
        row = {k: int(suite.get(k, '0')) for k in COUNTS}
        if any(n < 0 for n in row.values()):
            raise ValueError('Invalid Surefire counts')
        cases = suite.findall('testcase')
        actual = {'tests': len(cases), **{
            key: sum(case.find(element) is not None for case in cases)
            for key, element in (('failures', 'failure'), ('errors', 'error'), ('skipped', 'skipped'))}}
        if row != actual or sum(row[key] for key in ('failures', 'errors', 'skipped')) > row['tests']:
            raise ValueError('Inconsistent Surefire counts')
        for key in COUNTS:
            counts[key] += row[key]
        name = suite.get('name')
        suites.append({'class': name if name in index else 'unidentified_suite', **row})
        for case in suite.findall('testcase'):
            cls = case.get('classname')
            method = re.split(r'[\[(]', case.get('name', ''), maxsplit=1)[0]
            known = index.get(cls, {})
            for kind in ('failure', 'error'):
                error = case.find(kind)
                if error is None:
                    continue
                stack, total = frames(error.text or '', index)
                failed.append({'class': cls if cls in index else 'unidentified_test',
                               'method': method if method in known.get('methods', set()) else 'unidentified_method',
                               'kind': kind, 'exception_type': safe_type(error.get('type'), index),
                               'source_frames': stack, 'source_frames_total': total,
                               'source_frames_truncated': total > MAX_FRAMES})
    return counts, {'reports_found': len(selected), 'counts': counts,
                    'suites': suites[:MAX_SUITES], 'suites_total': len(suites),
                    'suites_truncated': len(suites) > MAX_SUITES,
                    'failed_tests': failed[:MAX_FAILURES], 'failed_tests_total': len(failed),
                    'failed_tests_truncated': len(failed) > MAX_FAILURES}


def execute(root, out, run, args, tests=None):
    report = prepare(root, out)
    previous = report_signatures(root)
    report.update(status='RUNNING', reason='maven_command_in_progress')
    save(out, report)
    try:
        # Exactly one verify invocation. Nonzero exits remain failures below.
        process, seconds = run(args, root/'backend', allowed=None)
    except (subprocess.TimeoutExpired, OSError, RuntimeError) as error:
        report.update(status='FAILED', reason='maven_timeout' if isinstance(error, subprocess.TimeoutExpired)
                      else 'maven_execution_error')
        if isinstance(error, subprocess.TimeoutExpired):
            report['maven'] = log_facts((error.stdout or b'')+(error.stderr or b''))
        save(out, report)
        raise
    report.update(exit_code=process.returncode, seconds=seconds, maven=log_facts(process.stdout+process.stderr))
    try:
        counts, report['surefire'] = surefire(root, tests, previous)
    except (OSError, ValueError, ET.ParseError):
        report.update(status='FAILED', reason='invalid_surefire_report')
        save(out, report)
        raise
    if process.returncode:
        report.update(status='FAILED', reason='maven_nonzero_exit')
    elif not counts['tests'] or any(counts[k] for k in ('failures', 'errors', 'skipped')):
        report.update(status='FAILED', reason='missing_skipped_or_failed_tests')
    else:
        report.update(status='SUCCESS', reason='backend_verified')
    save(out, report)
    if report['status'] != 'SUCCESS':
        raise RuntimeError('Backend failed; sanitized diagnostics retained')
    return counts, seconds


if __name__ == '__main__':
    root = Path(__file__).resolve().parent.parent
    prepare(root, root/'backend/logs/phase137/pipeline')

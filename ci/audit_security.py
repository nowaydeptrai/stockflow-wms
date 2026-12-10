"""Fail-closed vulnerability audit with allowlisted, non-secret diagnostics."""
import json
import re
import subprocess
import time

SEVERITIES = ('UNKNOWN', 'LOW', 'MEDIUM', 'HIGH', 'CRITICAL')
COMPONENTS = {'backend', 'frontend', 'migrator', 'postgres', 'build_backend', 'build_frontend', 'build_migrator'}
NPM_SEVERITIES = ('info', 'low', 'moderate', 'high', 'critical')
NETWORK = re.compile(r'ENOTFOUND|EAI_AGAIN|ECONNRESET|ECONNREFUSED|ETIMEDOUT|ESOCKETTIMEDOUT|'
                     r'no such host|connection reset|connection refused|TLS handshake timeout|'
                     r'i/o timeout|network is unreachable|TOOMANYREQUESTS|429 Too Many Requests', re.I)


class AuditFailure(RuntimeError):
    def __init__(self, reason):
        self.safe_reason = reason
        super().__init__('Security audit failed: ' + reason)


def counts(rows):
    return {s: sum(v['severity'] == s for v in rows) for s in SEVERITIES}


def token(value, optional=False):
    if optional and value in (None, ''):
        return value
    if not isinstance(value, str) or not re.fullmatch(r'[A-Za-z0-9@_.+:/,~^<>=|*()! -]{1,240}', value):
        raise ValueError('Invalid scanner metadata')
    return value


def execute(root, out, bundle, run, tool, write, only_database=False):
    rows, scans, npm_counts = [], [], {}
    status = {'status': 'ERROR', 'reason': 'configuration_error', 'component': 'configuration',
              'scans': scans, 'npm_counts': npm_counts,
              'gate': 'All High/Critical, including unfixed and build-only findings; no exceptions'}
    previous_status = {}
    if only_database:
        try:
            previous_status = json.loads((bundle/'audit-status.json').read_text())
        except (OSError, ValueError):
            pass
    # An interrupted or unexpected failure must never leave an earlier PASS usable.
    write('audit-status.json', dict(status, reason='audit_in_progress'))

    def finish(reason, state='ERROR'):
        status.update(status=state, reason=reason, counts=counts(rows))
        blockers = [v for v in rows if v['severity'] in ('HIGH', 'CRITICAL')]
        status['blocking_findings_total'] = len(blockers)
        status['blocking_findings_preview'] = [
            {k: v.get(k) for k in ('image', 'scope', 'id', 'package', 'installed', 'fixed', 'severity')}
            for v in sorted(blockers, key=lambda v: (v['image'], v['id'], v['package']))[:100]]
        status['blocking_findings_preview_truncated'] = len(blockers) > 100
        write('audit-status.json', status)
        # Only safe fixed labels/counts reach the console; no raw command output.
        print('audit diagnostics: ' + json.dumps(status, sort_keys=True))

    def fail(reason):
        finish(reason)
        raise AuditFailure(reason)

    def command(args, cwd, component, timeout=700):
        status['component'] = component
        try:
            result, duration = run(args, cwd, allowed=tuple(range(256)), timeout=timeout)
        except subprocess.TimeoutExpired:
            fail('scanner_timeout')
        except FileNotFoundError:
            fail('tool_unavailable')
        except (OSError, RuntimeError):
            fail('scanner_execution_failure')
        return result, duration

    try:
        if only_database:
            prior = json.loads((bundle/'container-audit.json').read_text())
            if prior.get('complete') is not True or previous_status.get('status') not in ('PASS', 'BLOCKED'):
                fail('prior_complete_audit_required')
            inventory = previous_status.get('scans', [])
            if (len(inventory) != len(COMPONENTS) or
                    {v.get('component') for v in inventory} != COMPONENTS or
                    any(v.get('status') != 'complete' for v in inventory)):
                fail('prior_complete_audit_required')
            if any(v.get('image') not in COMPONENTS or v.get('severity') not in SEVERITIES
                   for v in prior['vulnerabilities']):
                fail('prior_complete_audit_required')
            rows.extend(v for v in prior['vulnerabilities'] if v['image'] != 'postgres')
            scans.extend(v for v in previous_status['scans'] if v['component'] != 'postgres')
            received = json.loads((bundle/'npm-audit.json').read_text())['counts']
            if not isinstance(received, dict) or set(received) - set((*NPM_SEVERITIES, 'total')):
                fail('invalid_npm_report')
            if any(type(received.get(s)) is not int or received[s] < 0 for s in NPM_SEVERITIES) or (
                    'total' in received and (type(received['total']) is not int or received['total'] < 0)):
                fail('invalid_npm_report')
            npm_counts.update(received)
        else:
            result, duration = command([tool('pnpm'), 'audit', '--json', '--audit-level', 'high'],
                                       root/'frontend', 'npm', 1800)
            try:
                npm = json.loads(result.stdout)
            except (ValueError, UnicodeError):
                fail('network_failure' if NETWORK.search(result.stderr.decode(errors='replace')) else 'invalid_npm_report')
            if not isinstance(npm, dict):
                fail('invalid_npm_report')
            if npm.get('error'):
                code = str(npm['error'].get('code', '')) if isinstance(npm['error'], dict) else ''
                fail('network_failure' if NETWORK.search(code) else 'npm_audit_failure')
            received = npm.get('metadata', {}).get('vulnerabilities', {})
            if not isinstance(received, dict) or set(received) - set((*NPM_SEVERITIES, 'total')):
                fail('invalid_npm_report')
            if any(type(received.get(s)) is not int or received[s] < 0 for s in NPM_SEVERITIES):
                fail('invalid_npm_report')
            if 'total' in received and (type(received['total']) is not int or received['total'] < 0):
                fail('invalid_npm_report')
            npm_counts.update(received)
            if result.returncode not in (0, 1) or result.returncode == 1 and not (npm_counts['high'] or npm_counts['critical']):
                fail('npm_audit_failure')
            # pnpm 12 uses the advisory response shape; accept the existing npm
            # fixtures too. Preserve legacy artifact/reason names for consumers.
            if 'advisories' in npm:
                advisories = [{'package': token(v['module_name']), 'severity': token(v['severity']),
                               'range': token(v.get('vulnerable_versions'), True)}
                              for v in npm['advisories'].values()]
            elif isinstance(npm.get('vulnerabilities'), dict):
                advisories = [{'package': token(name), 'severity': token(v['severity']), 'range': token(v.get('range'), True)}
                              for name, v in npm['vulnerabilities'].items()]
            else:
                fail('invalid_npm_report')
            if any(v['severity'] not in NPM_SEVERITIES for v in advisories):
                fail('invalid_npm_report')
            if any(v['severity'] in ('high', 'critical') for v in advisories) and not (npm_counts['high'] or npm_counts['critical']):
                fail('invalid_npm_report')
            npm_blockers = [v for v in advisories if v['severity'] in ('high', 'critical')]
            status['npm_blocking_packages_preview'] = npm_blockers[:100]
            status['npm_blocking_packages_total'] = len(npm_blockers)
            write('npm-audit.json', {'seconds': duration, 'counts': npm_counts, 'advisories': advisories})

        if any(type(npm_counts.get(s)) is not int or npm_counts[s] < 0 for s in NPM_SEVERITIES):
            fail('invalid_npm_report')

        metadata = json.loads((out/'images.json').read_text())
        if only_database:
            metadata = {'postgres': metadata['postgres']}
        elif (out/'build-stages.json').is_file():
            metadata.update(json.loads((out/'build-stages.json').read_text()))
        else:
            fail('build_stage_inventory_missing')
        expected = {'postgres'} if only_database else COMPONENTS
        if set(metadata) != expected:
            fail('image_inventory_incomplete')

        for name, item in metadata.items():
            # Preserve old reports; failed invocations cannot reuse stale output.
            path = out/('trivy-'+name+'-'+str(time.time_ns())+'.json')
            result, seconds = command([tool('trivy'), 'image', '--scanners', 'vuln', '--severity',
                                       ','.join(SEVERITIES), '--format', 'json', '--output', path,
                                       '--timeout', '10m', item['tag']], root, name)
            if result.returncode:
                fail('network_failure' if NETWORK.search((result.stdout+result.stderr).decode(errors='replace')) else 'scanner_failure')
            try:
                scan = json.loads(path.read_text())
            except (OSError, ValueError, UnicodeError):
                fail('invalid_container_report')
            if not isinstance(scan, dict) or not isinstance(scan.get('Results'), list) or not scan['Results']:
                fail('empty_container_scan')
            component_rows = []
            for target in scan['Results']:
                for finding in target.get('Vulnerabilities', []):
                    severity = finding['Severity']
                    if severity not in SEVERITIES:
                        fail('invalid_container_report')
                    component_rows.append({'image': name, 'scope': 'build-only' if name.startswith('build_') else 'runtime',
                                           'type': token(target.get('Type')), 'id': token(finding['VulnerabilityID']),
                                           'package': token(finding['PkgName']), 'installed': token(finding['InstalledVersion']),
                                           'fixed': token(finding.get('FixedVersion'), True), 'severity': severity})
            if name == 'backend' and not any(v.get('Type') in ('jar', 'pom') for v in scan['Results']):
                fail('java_analysis_missing')
            if name == 'build_frontend' and not {'node-pkg', 'cargo'}.issubset(
                    {v.get('Type') for v in scan['Results']}):
                fail('frontend_toolchain_analysis_missing')
            rows.extend(component_rows)
            scans.append({'component': name, 'scope': 'build-only' if name.startswith('build_') else 'runtime',
                          'status': 'complete', 'seconds': seconds, 'counts': counts(component_rows)})
            write('container-audit.json', {'vulnerabilities': rows, 'complete': False, 'gate': status['gate']})

        write('container-audit.json', {'vulnerabilities': rows, 'complete': True, 'gate': status['gate']})
        blocked = npm_counts.get('high', 0) or npm_counts.get('critical', 0) or any(v['severity'] in ('HIGH', 'CRITICAL') for v in rows)
        status['component'] = 'gate'
        status['blocked_components'] = (['npm'] if npm_counts.get('high', 0) or npm_counts.get('critical', 0) else []) + [
            v['component'] for v in scans if v['counts']['HIGH'] or v['counts']['CRITICAL']]
        finish('vulnerability_findings' if blocked else 'clean', 'BLOCKED' if blocked else 'PASS')
        if blocked:
            raise AuditFailure('vulnerability_findings')
    except AuditFailure:
        raise
    except (KeyError, TypeError, ValueError, OSError, AttributeError):
        fail('invalid_audit_configuration_or_report')

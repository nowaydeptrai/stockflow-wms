"""Targeted audit/gate tests: no Docker, network, credentials or application writes."""
import contextlib
import importlib.util
import io
import json
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest
import runpy
from unittest.mock import patch

sys.path.insert(0, str(Path(__file__).resolve().parent))
import audit_security as audit


class AuditTests(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory(prefix='stockflow-audit-test-')
        self.addCleanup(self.temp.cleanup)
        self.root = Path(self.temp.name)
        self.out = self.root/'private'
        self.bundle = self.out/'bundle'
        self.bundle.mkdir(parents=True)
        (self.root/'frontend').mkdir()
        self.npm = {'metadata': {'vulnerabilities': {s: 0 for s in ('info', 'low', 'moderate', 'high', 'critical')}},
                    'vulnerabilities': {}}
        self.npm_code = 0
        self.reports = {n: {'Results': [{'Type': 'jar' if n == 'backend' else 'node-pkg', 'Vulnerabilities': []}]}
                        for n in audit.COMPONENTS}
        self.reports['build_frontend']['Results'].append({'Type': 'cargo', 'Vulnerabilities': []})
        runtime = {n: {'tag': n} for n in ('backend', 'frontend', 'migrator', 'postgres')}
        builds = {n: {'tag': n, 'scope': 'build-only'} for n in ('build_backend', 'build_frontend', 'build_migrator')}
        (self.out/'images.json').write_text(json.dumps(runtime))
        (self.out/'build-stages.json').write_text(json.dumps(builds))
        self.scanner_failure = None

    def write(self, name, data):
        (self.bundle/name).write_text(json.dumps(data))

    def command(self, args, cwd, **kwargs):
        if args[1] == 'audit':
            return subprocess.CompletedProcess(args, self.npm_code, json.dumps(self.npm).encode(), b''), 0.1
        if isinstance(self.scanner_failure, Exception):
            raise self.scanner_failure
        if self.scanner_failure:
            return subprocess.CompletedProcess(args, 2, b'', self.scanner_failure), 0.1
        destination = Path(args[args.index('--output')+1])
        report = self.reports[args[-1]]
        destination.write_text(json.dumps(report) if not isinstance(report, str) else report)
        return subprocess.CompletedProcess(args, 0, b'', b''), 0.1

    def execute(self, reason=None, database_only=False):
        output = io.StringIO()
        with contextlib.redirect_stdout(output):
            if reason:
                with self.assertRaises(audit.AuditFailure) as raised:
                    audit.execute(self.root, self.out, self.bundle, self.command, lambda _: 'trivy', self.write, database_only)
                self.assertEqual(raised.exception.safe_reason, reason)
            else:
                audit.execute(self.root, self.out, self.bundle, self.command, lambda _: 'trivy', self.write, database_only)
        return json.loads((self.bundle/'audit-status.json').read_text()), output.getvalue()

    def finding(self, severity='HIGH'):
        return {'VulnerabilityID': 'CVE-2026-140118', 'PkgName': 'tar', 'InstalledVersion': '7.5.24',
                'FixedVersion': '8.0.0', 'Severity': severity}

    def test_clean_all_components_pass(self):
        status, _ = self.execute()
        self.assertEqual(status['status'], 'PASS')
        self.assertEqual(len(status['scans']), 7)

    def test_build_only_and_unfixed_high_block(self):
        finding = self.finding()
        finding.pop('FixedVersion')
        self.reports['build_frontend']['Results'][0]['Vulnerabilities'] = [finding]
        status, output = self.execute('vulnerability_findings')
        self.assertEqual(status['status'], 'BLOCKED')
        self.assertEqual(status['blocked_components'], ['build_frontend'])
        self.assertIn('build-only', output)

    def test_empty_fixed_version_does_not_exempt_high(self):
        finding = dict(self.finding(), FixedVersion='')
        self.reports['build_frontend']['Results'][0]['Vulnerabilities'] = [finding]
        status, _ = self.execute('vulnerability_findings')
        self.assertEqual(status['counts']['HIGH'], 1)

    def test_bounded_preview_does_not_truncate_gate_input(self):
        self.reports['build_frontend']['Results'][0]['Vulnerabilities'] = [
            dict(self.finding(), VulnerabilityID='CVE-2026-'+str(100000+i)) for i in range(101)]
        status, _ = self.execute('vulnerability_findings')
        self.assertEqual(status['counts']['HIGH'], 101)
        self.assertEqual(len(status['blocking_findings_preview']), 100)
        self.assertTrue(status['blocking_findings_preview_truncated'])
        self.assertEqual(len(json.loads((self.bundle/'container-audit.json').read_text())['vulnerabilities']), 101)

    def test_runtime_critical_blocks(self):
        self.reports['postgres']['Results'][0]['Vulnerabilities'] = [self.finding('CRITICAL')]
        status, _ = self.execute('vulnerability_findings')
        self.assertEqual(status['counts']['CRITICAL'], 1)

    def test_medium_retained_without_lowering_gate(self):
        self.reports['build_frontend']['Results'][0]['Vulnerabilities'] = [self.finding('MEDIUM')]
        status, _ = self.execute()
        self.assertEqual(status['counts']['MEDIUM'], 1)

    def test_npm_high_blocks_even_with_zero_command_exit(self):
        self.npm['metadata']['vulnerabilities']['high'] = 1
        status, _ = self.execute('vulnerability_findings')
        self.assertIn('npm', status['blocked_components'])

    def test_npm_network_error_is_not_vulnerability(self):
        self.npm = {'error': {'code': 'ENOTFOUND', 'summary': 'sensitive-sentinel-do-not-print'}}
        self.npm_code = 1
        status, output = self.execute('network_failure')
        self.assertEqual(status['status'], 'ERROR')
        self.assertNotIn('sensitive-sentinel', output)

    def test_scanner_error_sanitized(self):
        self.scanner_failure = b'sensitive-sentinel-do-not-print: malformed scanner database'
        status, output = self.execute('scanner_failure')
        self.assertEqual(status['component'], 'backend')
        self.assertNotIn('sensitive-sentinel', output)

    def test_scanner_network_error_classified(self):
        self.scanner_failure = b'connection reset: sensitive-sentinel-do-not-print'
        status, output = self.execute('network_failure')
        self.assertEqual(status['status'], 'ERROR')
        self.assertNotIn('sensitive-sentinel', output)

    def test_timeout_fail_closed(self):
        self.scanner_failure = subprocess.TimeoutExpired('sensitive-sentinel', 10)
        status, output = self.execute('scanner_timeout')
        self.assertEqual(status['status'], 'ERROR')
        self.assertNotIn('sensitive-sentinel', output)

    def test_invalid_npm_report_fail_closed(self):
        self.npm = {'metadata': {}}
        self.execute('invalid_npm_report')

    def test_malformed_metadata_replaces_stale_pass(self):
        self.write('audit-status.json', {'status': 'PASS'})
        self.npm = {'metadata': []}
        status, _ = self.execute('invalid_audit_configuration_or_report')
        self.assertEqual(status['status'], 'ERROR')

    def test_unexpected_interruption_cannot_leave_old_pass(self):
        self.write('audit-status.json', {'status': 'PASS'})
        self.scanner_failure = ArithmeticError('sensitive-sentinel')
        with self.assertRaises(ArithmeticError), contextlib.redirect_stdout(io.StringIO()):
            audit.execute(self.root, self.out, self.bundle, self.command, lambda _: 'trivy', self.write)
        status = json.loads((self.bundle/'audit-status.json').read_text())
        self.assertEqual(status['status'], 'ERROR')

    def test_unknown_npm_metadata_not_echoed(self):
        self.npm['metadata']['vulnerabilities']['sensitive-sentinel'] = 'do-not-print'
        _, output = self.execute('invalid_npm_report')
        self.assertNotIn('sensitive-sentinel', output)
        self.assertNotIn('do-not-print', output)

    def test_advisory_high_cannot_hide_behind_zero_counts(self):
        self.npm['vulnerabilities'] = {'tar': {'severity': 'high', 'range': '<8.0.0'}}
        self.execute('invalid_npm_report')

    def test_missing_scanner_classified(self):
        self.scanner_failure = FileNotFoundError('sensitive-sentinel')
        _, output = self.execute('tool_unavailable')
        self.assertNotIn('sensitive-sentinel', output)

    def test_invalid_container_report_fail_closed(self):
        self.reports['backend'] = 'not-json-sensitive-sentinel'
        _, output = self.execute('invalid_container_report')
        self.assertNotIn('sensitive-sentinel', output)

    def test_java_analysis_required(self):
        self.reports['backend']['Results'][0]['Type'] = 'alpine'
        self.execute('java_analysis_missing')

    def test_native_toolchain_inventory_required(self):
        self.reports['build_frontend']['Results'] = self.reports['build_frontend']['Results'][:1]
        self.execute('frontend_toolchain_analysis_missing')

    def test_javascript_toolchain_analysis_required(self):
        self.reports['build_frontend']['Results'] = self.reports['build_frontend']['Results'][1:]
        self.execute('frontend_toolchain_analysis_missing')

    def test_pnpm_advisory_high_cannot_hide_behind_zero_counts(self):
        self.npm = {'metadata': self.npm['metadata'], 'advisories': {
            '123': {'module_name': 'tar', 'severity': 'high', 'vulnerable_versions': '<8'}}}
        self.execute('invalid_npm_report')

    def test_pnpm_advisory_high_blocks(self):
        self.npm = {'metadata': self.npm['metadata'], 'advisories': {
            '123': {'module_name': 'tar', 'severity': 'high', 'vulnerable_versions': '<8'}}}
        self.npm['metadata']['vulnerabilities']['high'] = 1
        self.npm_code = 1
        self.execute('vulnerability_findings')

    def test_build_inventory_required(self):
        (self.out/'build-stages.json').unlink()
        self.execute('build_stage_inventory_missing')

    def test_empty_scan_fail_closed(self):
        self.reports['backend'] = {'Results': []}
        self.execute('empty_container_scan')

    def test_rerun_uses_new_scan_output_paths(self):
        self.execute()
        originals = {p: p.read_bytes() for p in self.out.glob('trivy-*.json')}
        self.execute()
        self.assertEqual(len(list(self.out.glob('trivy-*.json'))), 14)
        self.assertTrue(all(p.read_bytes() == raw for p, raw in originals.items()))

    def test_database_followup_cannot_drop_build_findings(self):
        self.reports['build_frontend']['Results'][0]['Vulnerabilities'] = [self.finding()]
        self.execute('vulnerability_findings')
        status, _ = self.execute('vulnerability_findings', database_only=True)
        self.assertEqual(status['counts']['HIGH'], 1)
        self.assertIn('build_frontend', status['blocked_components'])

    def test_database_followup_requires_complete_prior_scan(self):
        self.write('container-audit.json', {'complete': False, 'vulnerabilities': []})
        self.write('audit-status.json', {'status': 'ERROR'})
        self.execute('prior_complete_audit_required', database_only=True)

    def test_database_followup_refuses_incomplete_inventory_marked_pass(self):
        self.execute()
        status = json.loads((self.bundle/'audit-status.json').read_text())
        status['scans'] = [v for v in status['scans'] if v['component'] != 'build_frontend']
        self.write('audit-status.json', status)
        self.execute('prior_complete_audit_required', database_only=True)

    def test_database_followup_refuses_unknown_prior_severity(self):
        self.execute()
        self.write('container-audit.json', {'complete': True, 'vulnerabilities': [
            {'image': 'build_frontend', 'severity': 'high'}]})
        self.execute('prior_complete_audit_required', database_only=True)

    def test_packaging_requires_pass_and_complete_audit(self):
        spec = importlib.util.spec_from_file_location('audit_pipeline_test', Path(__file__).with_name('pipeline.py'))
        pipeline = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(pipeline)
        pipeline.BUNDLE = self.bundle
        for name in ('backend', 'frontend', 'secrets', 'images', 'npm-audit', 'container-audit', 'smoke'):
            self.write(name+'.json', {})
        self.write('audit-status.json', {'status': 'ERROR'})
        with self.assertRaisesRegex(RuntimeError, 'security audit'):
            pipeline.package()

    def test_cli_exits_one_for_blocked_audit(self):
        output = io.StringIO()
        with patch('audit_security.execute', side_effect=audit.AuditFailure('vulnerability_findings')), \
                patch('sys.argv', ['pipeline.py', 'audit']), contextlib.redirect_stderr(output):
            with self.assertRaises(SystemExit) as raised:
                runpy.run_path(str(Path(__file__).with_name('pipeline.py')), run_name='__main__')
        self.assertEqual(raised.exception.code, 1)
        self.assertIn('audit: FAIL (vulnerability_findings)', output.getvalue())


if __name__ == '__main__':
    unittest.main()

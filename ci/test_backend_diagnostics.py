"""Offline privacy and fail-closed regression fixtures; no application changes."""
import json
import os
from pathlib import Path
import subprocess
import tempfile
import unittest
import xml.etree.ElementTree as ET

import backend_diagnostics as diagnostics


class DiagnosticsTests(unittest.TestCase):
    def setUp(self):
        self.temporary = tempfile.TemporaryDirectory(prefix='stockflow-diagnostics-')
        self.addCleanup(self.temporary.cleanup)
        self.root = Path(self.temporary.name)
        self.out = self.root/'out'
        source = self.root/'backend/src/test/java/example/Sample.java'
        source.parent.mkdir(parents=True)
        source.write_text('package example; class Sample { void verifies() {} }')
        self.xml = self.root/'backend/target/surefire-reports/TEST-example.Sample.xml'
        self.xml.parent.mkdir(parents=True)

    def report(self, failures=0, skipped=0):
        self.xml.write_text(f'<testsuite name="example.Sample" tests="1" failures="{failures}" '
                            f'errors="0" skipped="{skipped}"><properties><property '
                            'name="password" value="secret-sentinel"/></properties>'
                            '<testcase classname="example.Sample" name="verifies">'
                            + ('<skipped/>' if skipped else '')
                            + ('<failure type="java.lang.AssertionError" message="secret-sentinel">'
                               'secret-sentinel\n at example.Sample.verifies(Sample.java:1)\n'
                               ' at secret.Sentinel.token(Sentinel.java:2)</failure>' if failures else '')
                            + '</testcase></testsuite>')

    def run_command(self, code=0, update=True, failures=0, skipped=0):
        def run(*args, **kwargs):
            self.assertIsNone(kwargs['allowed'])
            if update:
                self.report(failures, skipped)
            return subprocess.CompletedProcess([], code, b'[ERROR] secret-sentinel', b''), 0.1
        return run

    def execute(self, run):
        return diagnostics.execute(self.root, self.out, run, ['mvnw', 'verify'])

    def saved(self):
        return json.loads(diagnostics.report_path(self.out).read_text())

    def test_fresh_success(self):
        counts, _ = self.execute(self.run_command())
        self.assertEqual(counts['tests'], 1)
        self.assertEqual(self.saved()['status'], 'SUCCESS')

    def test_stale_success_cannot_pass(self):
        self.report()
        with self.assertRaisesRegex(ValueError, 'Stale'):
            self.execute(self.run_command(update=False))
        self.assertEqual(self.saved()['status'], 'FAILED')

    def test_rewritten_existing_report_can_pass(self):
        self.report()
        os.utime(self.xml, (1, 1))
        self.execute(self.run_command())
        self.assertEqual(self.saved()['status'], 'SUCCESS')

    def test_nonzero_exit_remains_failure(self):
        with self.assertRaises(RuntimeError):
            self.execute(self.run_command(code=1))
        self.assertEqual(self.saved()['reason'], 'maven_nonzero_exit')

    def test_missing_reports_fail(self):
        with self.assertRaises(RuntimeError):
            self.execute(self.run_command(update=False))
        self.assertEqual(self.saved()['status'], 'FAILED')

    def test_skips_fail(self):
        with self.assertRaises(RuntimeError):
            self.execute(self.run_command(skipped=1))

    def test_failure_messages_properties_and_unknown_frames_withheld(self):
        with self.assertRaises(RuntimeError):
            self.execute(self.run_command(failures=1))
        payload = diagnostics.report_path(self.out).read_text()
        self.assertNotIn('secret-sentinel', payload)
        self.assertNotIn('secret.Sentinel', payload)
        self.assertNotIn('error_line_hashes', payload)
        failure = self.saved()['surefire']['failed_tests'][0]
        self.assertEqual(failure['source_frames'][0]['method'], 'verifies')

    def test_timeout_is_sanitized_and_failed(self):
        def timeout(*args, **kwargs):
            raise subprocess.TimeoutExpired('secret-sentinel', 1, output=b'secret-sentinel')
        with self.assertRaises(subprocess.TimeoutExpired):
            self.execute(timeout)
        self.assertEqual(self.saved()['reason'], 'maven_timeout')
        self.assertNotIn('secret-sentinel', diagnostics.report_path(self.out).read_text())

    def test_invalid_xml_fails(self):
        def malformed(*args, **kwargs):
            self.xml.write_text('<secret-sentinel')
            return subprocess.CompletedProcess([], 0, b'', b''), 0.1
        with self.assertRaises(ET.ParseError):
            self.execute(malformed)
        self.assertEqual(self.saved()['reason'], 'invalid_surefire_report')

    def reject_xml(self, xml):
        def command(*args, **kwargs):
            self.xml.write_text(xml)
            return subprocess.CompletedProcess([], 0, b'', b''), 0.1
        with self.assertRaises(ValueError):
            self.execute(command)
        self.assertEqual(self.saved()['reason'], 'invalid_surefire_report')

    def test_failure_element_cannot_hide_behind_zero_counter(self):
        self.reject_xml('<testsuite tests="1" failures="0" errors="0" skipped="0">'
                        '<testcase><failure/></testcase></testsuite>')

    def test_phantom_tests_cannot_pass(self):
        self.reject_xml('<testsuite tests="1" failures="0" errors="0" skipped="0"/>')

    def test_wrong_root_or_missing_counters_cannot_pass(self):
        for xml in ('<testsuites tests="1" failures="0" errors="0" skipped="0"/>',
                    '<testsuite tests="1"><testcase/></testsuite>'):
            with self.subTest(xml=xml):
                self.reject_xml(xml)


if __name__ == '__main__':
    unittest.main()

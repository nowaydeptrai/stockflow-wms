"""Windowless creation and unchanged job status/exit semantics; no live jobs."""
import io
import json
from types import SimpleNamespace
import unittest
from unittest.mock import patch

import windowless_jobs as launch


class WindowlessTests(unittest.TestCase):
    def test_all_subprocess_helpers_receive_no_window_and_preserve_flags(self):
        calls = []
        with patch.object(launch, 'WINDOWS', True), patch.object(launch.subprocess, 'Popen', side_effect=lambda *a, **k: calls.append(k)):
            launch.install_windowless_children()
            launch.subprocess.Popen(['powershell'], creationflags=0x200, stdout='capture')
            self.assertEqual(calls[0]['creationflags'], launch.CREATE_NO_WINDOW | 0x200)
            self.assertEqual(calls[0]['stdout'], 'capture')

    def test_new_console_and_detached_children_fail_closed(self):
        with patch.object(launch, 'WINDOWS', True), patch.object(launch.subprocess, 'Popen') as spawn:
            launch.install_windowless_children()
            for flags in (0x10, 0x08):
                with self.assertRaises(ValueError):
                    launch.subprocess.Popen(['cmd'], creationflags=flags)
            spawn.assert_not_called()

    def test_installation_is_idempotent(self):
        with patch.object(launch, 'WINDOWS', True), patch.object(launch.subprocess, 'Popen'):
            launch.install_windowless_children()
            first = launch.subprocess.Popen
            launch.install_windowless_children()
            self.assertIs(first, launch.subprocess.Popen)

    def test_non_windows_does_not_set_unsupported_flags(self):
        with patch.object(launch, 'WINDOWS', False), patch.object(launch.subprocess, 'Popen') as original:
            launch.install_windowless_children()
            self.assertIs(original, launch.subprocess.Popen)

    def test_missing_pythonw_streams_are_safe_and_restored(self):
        with patch.object(launch.sys, 'stdout', None), patch.object(launch.sys, 'stderr', None):
            with launch.absent_streams():
                print('safe status')
                self.assertIsNotNone(launch.sys.stderr)
            self.assertIsNone(launch.sys.stdout)
            self.assertIsNone(launch.sys.stderr)

    def test_existing_streams_are_preserved(self):
        stream = io.StringIO()
        with patch.object(launch.sys, 'stdout', stream):
            with launch.absent_streams():
                print('status')
            self.assertEqual(stream.getvalue(), 'status\n')

    def test_job_status_maps_to_same_scheduler_exit_codes(self):
        for status, expected in [('PASS', 0), ('FAIL', 2), ('ALERT', 2)]:
            calls = []
            jobs = SimpleNamespace(execute=lambda a, c: calls.append((a, c)) or {'status': status})
            with patch.object(launch, 'install_windowless_children'), patch.object(launch.importlib, 'import_module', return_value=jobs):
                self.assertEqual(launch.main(['monitor', '--config', 'private-config']), expected)
            self.assertEqual(calls, [('monitor', 'private-config')])

    def test_launch_failure_withholds_secret_exception_and_returns_two(self):
        with patch.object(launch, 'install_windowless_children'), patch.object(launch.importlib, 'import_module', side_effect=ValueError('private secret sentinel')), patch.object(launch, 'record_launcher_failure') as record:
            self.assertEqual(launch.main(['backup', '--config', 'private-config']), 2)
            self.assertEqual(record.call_args.args, ('backup', 'ValueError'))
            self.assertNotIn('sentinel', json.dumps(record.call_args.args))


if __name__ == '__main__':
    unittest.main()

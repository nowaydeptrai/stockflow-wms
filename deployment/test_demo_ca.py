"""Offline CA policy and explicit no-Windows-trust guards; crypto tested separately."""
import importlib.util
from pathlib import Path
import unittest
import tempfile
from unittest.mock import patch

import demo
import secretctl

spec = importlib.util.spec_from_file_location('demo_ca_rollover',Path(__file__).with_name('rotate-demo-ca.py'))
rollover = importlib.util.module_from_spec(spec)
spec.loader.exec_module(rollover)


class DemoCaTests(unittest.TestCase):
    def test_reviewed_validity_policy(self):
        rollover.certificate_policy(365,90)

    def test_excessive_ca_lifetime_rejected(self):
        with self.assertRaises(ValueError):
            rollover.certificate_policy(3650,90)

    def test_leaf_must_leave_ca_renewal_margin(self):
        with self.assertRaises(ValueError):
            rollover.certificate_policy(180,180)

    def test_short_legacy_leaf_not_selected_for_rollover(self):
        with self.assertRaises(ValueError):
            rollover.certificate_policy(365,3)

    def test_file_scoped_start_never_calls_windows_tools_or_writes_state(self):
        with patch.object(demo,'run',side_effect=AssertionError('No trust tool permitted')):
            demo.trust({}, {'trust_mode':'application-files'}, None, True)

    def test_file_scoped_stop_never_removes_windows_trust(self):
        with patch.object(demo,'run',side_effect=AssertionError('No trust tool permitted')):
            demo.trust({}, {'trust_mode':'application-files','trust_added_by_demo':True}, None, False)

    def test_unknown_trust_mode_fails_closed(self):
        with self.assertRaises(ValueError):
            demo.trust({}, {'trust_mode':'unknown'}, None, True)

    def test_legacy_signer_refuses_separate_issuer_before_any_stop_or_generation_write(self):
        with tempfile.TemporaryDirectory(prefix='stockflow-ca-policy-') as directory:
            values={'PROD_TLS_CA_FILE':str(Path(directory)/'runtime/ca.crt')}
            with patch.object(secretctl,'validate',return_value=([],{})), patch.object(secretctl,'load_configuration',return_value=values), patch.object(secretctl,'run',side_effect=AssertionError('No service command permitted')), patch.object(secretctl,'protected_directory',side_effect=AssertionError('No write permitted')):
                with self.assertRaises(ValueError):
                    secretctl.rotate('fixture','tls',str(Path(directory)/'generation'))


if __name__=='__main__':
    unittest.main()

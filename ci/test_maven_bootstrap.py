"""Adversarial bootstrap/cache fixtures. No real network or Maven/test retries."""
import hashlib
import io
import json
import os
from pathlib import Path
import socket
import ssl
import subprocess
import tempfile
import unittest
from unittest.mock import Mock, patch
import urllib.error
import zipfile

import maven_bootstrap as bootstrap
import backend_diagnostics
import pipeline


class BootstrapTests(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.root = Path(self.temp.name)
        buffer = io.BytesIO()
        with zipfile.ZipFile(buffer, 'w') as bundle:
            bundle.writestr('apache-maven-3.10.1/bin/mvn', 'fixture launcher')
            bundle.writestr('apache-maven-3.10.1/lib/core.jar', 'fixture library')
        self.bytes = buffer.getvalue()
        self.config = {'version': '3.10.1', 'sha256': hashlib.sha256(self.bytes).hexdigest(),
                       'url': 'https://repo.maven.apache.org/maven2/org/apache/maven/apache-maven/3.10.1/apache-maven-3.10.1-bin.zip'}
        self.cache, self.runtime = self.root/'cache', self.root/'runtime'
        self.report = {'attempts': []}

    def download(self, url, path):
        path.write_bytes(self.bytes)
        return 200

    def install(self, downloader=None, sleep=None, warm=False):
        return bootstrap.archive(self.config, self.cache, self.report, downloader or self.download, sleep or Mock(), warm)

    def configure(self):
        path = self.root/'backend/.mvn/wrapper/maven-wrapper.properties'
        path.parent.mkdir(parents=True)
        path.write_text('distributionUrl='+self.config['url']+'\ndistributionSha256Sum='+self.config['sha256']+'\n')
        (self.root/'backend/pom.xml').write_text('<project>pinned dependencies</project>')
        return path

    def test_cold_then_warm_rehashes_archive_without_network(self):
        first = self.install()
        self.assertFalse(self.report['cache_hit'])
        self.report = {'attempts': []}
        denied = Mock(side_effect=AssertionError('warm must not fetch'))
        self.assertEqual(first, self.install(denied, warm=True))
        self.assertTrue(self.report['cache_hit'])
        denied.assert_not_called()

    def test_warm_miss_never_downloads(self):
        denied = Mock()
        with self.assertRaisesRegex(bootstrap.BootstrapFailure, 'warm_cache_missing'):
            self.install(denied, warm=True)
        denied.assert_not_called()

    def test_transient_http_uses_exponential_backoff(self):
        attempts, delays = [], []
        def fetch(url, path):
            attempts.append(1)
            if len(attempts) < 4:
                raise urllib.error.HTTPError(url, 429, 'secret-sentinel', {}, None)
            return self.download(url, path)
        self.install(fetch, delays.append)
        self.assertEqual(delays, [1, 2, 4])
        self.assertEqual([r['http_status'] for r in self.report['attempts']], [429, 429, 429, 200])
        self.assertNotIn('secret-sentinel', json.dumps(self.report))

    def test_timeout_is_bounded_to_four_attempts(self):
        downloader = Mock(side_effect=TimeoutError('secret-sentinel'))
        delays = []
        with self.assertRaises(bootstrap.BootstrapFailure):
            self.install(downloader, delays.append)
        self.assertEqual(downloader.call_count, 4)
        self.assertEqual(delays, [1, 2, 4])

    def test_server_retry_after_is_honored_within_budget(self):
        attempts, delays = [], []
        def fetch(url, path):
            attempts.append(1)
            if len(attempts) == 1:
                raise urllib.error.HTTPError(url, 429, 'private', {'Retry-After': '10'}, None)
            return self.download(url, path)
        self.install(fetch, delays.append)
        self.assertEqual(delays, [10])

    def test_server_retry_after_beyond_budget_stops_without_retry(self):
        downloader = Mock(side_effect=urllib.error.HTTPError(self.config['url'], 429, 'private', {'Retry-After': '120'}, None))
        sleep = Mock()
        with self.assertRaisesRegex(bootstrap.BootstrapFailure, 'retry_after_exceeds_budget'):
            self.install(downloader, sleep)
        self.assertEqual(downloader.call_count, 1)
        sleep.assert_not_called()

    def test_permanent_http_and_tls_failures_are_not_retried(self):
        for error in (urllib.error.HTTPError(self.config['url'], 403, 'private', {}, None),
                      urllib.error.HTTPError(self.config['url'], 404, 'private', {}, None),
                      urllib.error.URLError(ssl.SSLCertVerificationError('private'))):
            with self.subTest(error=type(error).__name__):
                downloader, sleep = Mock(side_effect=error), Mock()
                with self.assertRaises(bootstrap.BootstrapFailure):
                    self.install(downloader, sleep)
                self.assertEqual(downloader.call_count, 1)
                sleep.assert_not_called()

    def test_download_checksum_mismatch_is_never_retried_or_cached(self):
        def corrupt(url, path):
            path.write_bytes(b'corrupt')
            return 200
        downloader, sleep = Mock(side_effect=corrupt), Mock()
        with self.assertRaisesRegex(bootstrap.BootstrapFailure, 'sha256_mismatch'):
            self.install(downloader, sleep)
        self.assertEqual(downloader.call_count, 1)
        self.assertFalse(list(self.cache.glob('*.zip')))
        sleep.assert_not_called()

    def test_corrupt_cache_is_rejected_without_redownload(self):
        path = self.install()
        path.write_bytes(b'corrupt-cache')
        denied = Mock()
        with self.assertRaisesRegex(bootstrap.BootstrapFailure, 'sha256_mismatch'):
            self.install(denied)
        denied.assert_not_called()

    def test_fresh_extractions_have_different_homes(self):
        archive = self.install()
        first = bootstrap.extract(archive, self.config, self.runtime)
        second = bootstrap.extract(archive, self.config, self.runtime)
        self.assertNotEqual(first, second)
        self.assertEqual((first/'lib/core.jar').read_bytes(), b'fixture library')

    def test_extracted_tree_tampering_and_extra_library_are_refused(self):
        self.configure()
        archive = self.install()
        for extra in (False, True):
            home = bootstrap.extract(archive, self.config, self.runtime)
            if extra:
                (home/'lib/unverified.jar').write_bytes(b'extra')
            else:
                if os.name != 'nt':
                    (home/'bin/mvn').chmod(0o644)
                (home/'bin/mvn').write_bytes(b'tamper')
            with patch.dict(os.environ, {'CI_MAVEN_HOME': str(home), 'CI_MAVEN_ARCHIVE': str(archive)}):
                with self.assertRaisesRegex(bootstrap.BootstrapFailure, 'extracted_distribution_changed'):
                    bootstrap.verified_launcher(self.root)

    def test_verified_archive_with_traversal_symlink_or_duplicate_is_refused(self):
        for name, symlink, duplicate in [('apache-maven-3.10.1/../escape', False, False),
                                          ('apache-maven-3.10.1/link', True, False),
                                          ('apache-maven-3.10.1/duplicate', False, True)]:
            path = self.root/'unsafe.zip'
            with zipfile.ZipFile(path, 'w') as bundle:
                item = zipfile.ZipInfo(name)
                if symlink:
                    item.external_attr = 0o120777 << 16
                bundle.writestr(item, 'target')
                if duplicate:
                    import warnings
                    with warnings.catch_warnings():
                        warnings.simplefilter('ignore', UserWarning)
                        bundle.writestr(item, 'second')
            with self.assertRaises(bootstrap.BootstrapFailure):
                bootstrap.extract(path, self.config, self.runtime)
        self.assertFalse((self.runtime/'escape').exists())

    def test_configuration_refuses_mirror_and_missing_checksum(self):
        path = self.configure()
        original = path.read_text()
        for invalid in (original.replace('https://repo.maven.apache.org', 'http://mirror.invalid'),
                        original.split('distributionSha256Sum')[0]):
            path.write_text(invalid)
            with self.assertRaises(bootstrap.BootstrapFailure):
                bootstrap.configuration(self.root)

    def test_cache_identity_includes_pom_version_and_checksum(self):
        self.configure()
        first = bootstrap.keys(self.root, self.config)
        (self.root/'backend/pom.xml').write_text('<changed/>')
        second = bootstrap.keys(self.root, self.config)
        self.assertEqual(first[0], second[0])
        self.assertNotEqual(first[1], second[1])
        third = bootstrap.keys(self.root, dict(self.config, sha256='f'*64))
        self.assertNotEqual(second[0], third[0])
        self.assertNotEqual(second[1], third[1])

    def test_dependency_cache_refuses_settings_credentials_and_partial_transfer_records(self):
        folder = self.root/'repository'
        folder.mkdir()
        (folder/'library.jar').write_bytes(b'public artifact')
        (folder/'library.jar.sha1').write_text('public checksum')
        self.assertTrue(bootstrap.safe_repository(folder))
        for name in ('settings.xml', 'password.credentials', 'library.jar.lastUpdated'):
            path = folder/name
            path.write_text('private-sentinel')
            self.assertFalse(bootstrap.safe_repository(folder))
            path.unlink()

    def test_dns_and_tls_classifications_remain_sanitized(self):
        self.assertTrue(bootstrap.classify(socket.gaierror(socket.EAI_AGAIN, 'private')).transient)
        self.assertFalse(bootstrap.classify(socket.gaierror(socket.EAI_NONAME, 'private')).transient)
        self.assertFalse(bootstrap.classify(ssl.SSLError('private')).transient)

    def test_original_wget_http_status_is_reported_without_messages(self):
        facts = backend_diagnostics.log_facts(b'HTTP request sent, awaiting response... 429 Too Many Requests\nERROR 429: private-sentinel\n')
        self.assertEqual(facts['http_status_codes'], [429])
        self.assertNotIn('private-sentinel', json.dumps(facts))

    def test_original_wrapper_permanent_failure_cannot_fall_through(self):
        process = subprocess.CompletedProcess([], 1, b'', b'ERROR 403: private-sentinel')
        with patch('maven_bootstrap.subprocess.run', return_value=process):
            with self.assertRaisesRegex(bootstrap.BootstrapFailure, 'permanent_http_status'):
                bootstrap.wrapper_probe(self.root, self.report)
        self.assertNotIn('private-sentinel', json.dumps(self.report))

    def test_pipeline_command_failure_is_labeled_and_never_retried(self):
        process = subprocess.CompletedProcess([], 1, b'private-sentinel', b'private-sentinel')
        with patch.object(pipeline, 'OUT', self.root/'logs'), patch('pipeline.subprocess.run', return_value=process) as run:
            with self.assertRaises(pipeline.StageFailure) as error:
                pipeline.run(['node'], stage='frontend_unit')
            self.assertEqual(error.exception.safe_reason, 'frontend_unit_nonzero_exit')
            self.assertEqual(run.call_count, 1)

    def test_github_backend_cannot_use_unverified_wrapper_fallback(self):
        with patch.dict(os.environ, {'GITHUB_ACTIONS': 'true'}):
            with patch.dict(os.environ, {}, clear=False):
                before = os.environ.pop('CI_MAVEN_HOME', None)
                try:
                    with self.assertRaises(pipeline.StageFailure) as error:
                        pipeline.backend()
                    self.assertEqual(error.exception.safe_reason, 'backend_verified_maven_bootstrap_missing')
                finally:
                    if before is not None:
                        os.environ['CI_MAVEN_HOME'] = before


if __name__ == '__main__':
    unittest.main()

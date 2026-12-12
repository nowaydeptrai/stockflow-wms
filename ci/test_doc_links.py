"""Navigation regression checks; private files never satisfy public repository links."""
import importlib.util
from pathlib import Path
import tempfile
import unittest

spec = importlib.util.spec_from_file_location('doc_links', Path(__file__).with_name('check-doc-links.py'))
links = importlib.util.module_from_spec(spec)
spec.loader.exec_module(links)


class DocumentationLinksTests(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.root = Path(self.temp.name)

    def write(self, path, text):
        destination = self.root/path
        destination.parent.mkdir(parents=True, exist_ok=True)
        destination.write_text(text, encoding='utf-8')

    def test_relative_directory_fragment_reference_and_image_links(self):
        self.write('README.md', '[Guide](docs/guide.md#setup)\n![Image](docs/image.svg)\n[Module](docs/)\n[Reference]: docs/guide.md#setup\n')
        self.write('docs/guide.md', '# Guide\n## Setup\n[Home](../README.md)\n')
        self.write('docs/image.svg', '<svg/>')
        checked, errors = links.check_links(self.root, ['README.md', 'docs/guide.md', 'docs/image.svg'])
        self.assertEqual(checked, 5)
        self.assertEqual(errors, [])

    def test_existing_private_evidence_cannot_satisfy_a_published_link(self):
        self.write('README.md', '[Evidence](backend/logs/private.json)')
        self.write('backend/logs/private.json', 'owner-only')
        _, errors = links.check_links(self.root, ['README.md'])
        self.assertEqual(errors[0][3], 'target is not published in Git')

    def test_missing_file_and_misspelled_anchor_are_refused(self):
        self.write('README.md', '[Missing](missing.md)\n[Heading](README.md#misspelled)\n# Present')
        _, errors = links.check_links(self.root, ['README.md'])
        self.assertEqual(len(errors), 2)

    def test_repository_escape_and_host_local_link_are_refused(self):
        self.write('README.md', '[Escape](../outside.md)\n[Host](file:///owner/private.md)')
        _, errors = links.check_links(self.root, ['README.md'])
        self.assertEqual(len(errors), 2)

    def test_code_examples_and_external_urls_do_not_trigger_file_or_network_checks(self):
        self.write('README.md', '```md\n[Example](uncreated.md)\n```\n`[Code](uncreated.md)`\n[External](https://example.invalid/unavailable)')
        checked, errors = links.check_links(self.root, ['README.md'])
        self.assertEqual((checked, errors), (0, []))


if __name__ == '__main__':
    unittest.main()

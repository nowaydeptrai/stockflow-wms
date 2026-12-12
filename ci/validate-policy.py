"""Additional policy checks; actionlint is the authoritative YAML/expression linter."""
from pathlib import Path
import json
import re

root=Path(__file__).resolve().parent.parent
for path in (root/'.github/workflows').glob('*.yml'):
    text=path.read_text()
    assert 'timeout-minutes:' in text and 'concurrency:' in text
    assert 'contents: read' in text and 'ubuntu-24.04' in text
    assert not any(word in text for word in ('pull_request_target:','secrets: inherit','packages: write','id-token: write','docker push','docker login','self-hosted'))
    assert not re.search(r'permissions:\s*write-all|:\s*write\s*$',text,re.M)
    for use in re.findall(r'\buses:\s*(\S+)',text):
        assert use.startswith('./.github/workflows/') or re.fullmatch(r'[\w.-]+/[\w.-]+@[a-f0-9]{40}',use),use
    assert 'persist-credentials: false' in text
ci=(root/'.github/workflows/ci.yml').read_text()
assert not re.search(r'\bnpm\s+(?:ci|install)\b',ci)
assert '"$CI_TOOLS_DIR/pnpm/pnpm" install --frozen-lockfile' in ci
manager=json.loads((root/'frontend/docker/pnpm-toolchain.json').read_text())
assert json.loads((root/'frontend/package.json').read_text())['packageManager']=='pnpm@'+manager['version']
assert ci.count('ci/pipeline.py backend')==ci.count('ci/pipeline.py frontend')==1
assert 'retention-days: 3' in ci and 'include-hidden-files: false' in ci
assert 'github.event.repository.visibility' in ci
assert 'python3 ci/check-doc-links.py' in ci
assert 'python3 -m unittest discover -s ci -p test_doc_links.py' in ci
for suite in ('test_operations_jobs.py','test_demo_ca.py','test_windowless_jobs.py'):
    assert 'python3 -m unittest discover -s deployment -p '+suite in ci
assert 'environment: local-delivery-review' in (root/'.github/workflows/release-review.yml').read_text()
print('Workflow security/resource policy: PASS')

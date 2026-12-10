"""Reviewed local image identities, not release approval or registry publication."""
import json
from pathlib import Path

ROOT=Path(__file__).resolve().parent.parent
LEGACY_PG='postgres:16@sha256:07abc3f43c9395b0bdbbab36bc25ddb0e8d83cd4fcafb5fb7d6abe14ff156dd8'


def locked():return json.loads((ROOT/'deployment/images.lock.json').read_text())['images']


def postgres_allowed(item):
    selected=locked()['postgres']
    if item['Config']['Image']==selected['image']:
        return item['Image']==selected['id']
    return item['Config']['Image']==LEGACY_PG

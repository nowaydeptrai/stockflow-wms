"""Read-only protected-environment check. Never publishes or deploys."""
import json
import os
import re
import urllib.request

repo=os.environ['GH_REPO'];sha=os.environ['CANDIDATE_SHA']
if not re.fullmatch(r'[\w.-]+/[\w.-]+',repo) or not re.fullmatch(r'[a-f0-9]{40}',sha):raise SystemExit('Invalid candidate identity')
request=urllib.request.Request('https://api.github.com/repos/'+repo+'/environments/local-delivery-review',
    headers={'Authorization':'Bearer '+os.environ['GH_TOKEN'],'Accept':'application/vnd.github+json','X-GitHub-Api-Version':'2022-11-28'})
try:
    with urllib.request.urlopen(request,timeout=30) as response:data=json.load(response)
    reviewers=[r for r in data.get('protection_rules',[]) if r.get('type')=='required_reviewers']
    if not reviewers or not reviewers[0].get('reviewers') or not reviewers[0].get('prevent_self_review') or data.get('can_admins_bypass',True):
        raise ValueError('Required environment approval protections absent')
except Exception:
    raise SystemExit('Manual gate refused: environment protection cannot be verified; no delivery authorized')
print('Reviewed validation candidate '+sha+'. Local delivery plan only; no publication or deployment executed.')

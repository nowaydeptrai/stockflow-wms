"""Explicit one-shot expired refresh-history retention; preview is the default.
Never deletes a row in a family with any unexpired member or the immutable audit.
"""
import argparse
import json
from pathlib import Path
import subprocess
from backup import guard,sql,source_database
from preflight import validate


def retain(container,days=30,apply=False,database='stockflow'):
    guard(container)
    source_database(database)
    if not 30<=days<=3650:raise ValueError('Keep at least30 days after complete family expiration')
    condition="family_id IN (SELECT family_id FROM refresh_tokens GROUP BY family_id HAVING max(expires_at) < clock_timestamp()-interval '"+str(days)+" days')"
    count=int(sql(container,'SELECT count(*) FROM refresh_tokens WHERE '+condition,database))
    if apply:
        result=sql(container,"BEGIN; SET LOCAL lock_timeout='3s'; SET LOCAL statement_timeout='15s'; SET LOCAL ROLE stockflow_owner; WITH removed AS (DELETE FROM refresh_tokens WHERE id IN (SELECT id FROM refresh_tokens WHERE "+condition+" ORDER BY id LIMIT 1000) RETURNING id) SELECT count(*) FROM removed; COMMIT;",database)
        count=int(result)
    return {'mode':'apply' if apply else 'preview','rows':count,'retention_after_family_expiry_days':days,'batch_limit':1000,'audit_records_deleted':False}


if __name__=='__main__':
    p=argparse.ArgumentParser(description=__doc__);p.add_argument('--env-file',required=True);p.add_argument('--days',type=int,default=30);p.add_argument('--apply',action='store_true');p.add_argument('--database',default='stockflow');a=p.parse_args()
    command,env=validate(a.env_file,runtime_inputs=False)
    item=subprocess.run(command+['ps','-q','postgres'],env=env,capture_output=True,check=True).stdout.decode().strip()
    print(json.dumps(retain(item,a.days,a.apply,a.database)))

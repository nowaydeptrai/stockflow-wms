import json,subprocess,sys,os
from pathlib import Path
r=Path(__file__).resolve().parents[2];o=r/'backend/logs/ui5r';sys.path.insert(0,str(r/'deployment'));from preflight import validate;from backup import sql,guard
s=json.loads((o/'instance.json').read_text());cmd,env=validate(Path(s['config']));mode='owner-review'
assert os.environ.get('STOCKFLOW_SYNTHETIC_REVIEW_RESET')=='1','Use owner-review.py --execute'
assert __import__('re').fullmatch(r'stockflow-prod-ui5r-[a-f0-9]{10}',s['project']);pg=s.get('pg')or subprocess.check_output(cmd+['ps','-q','postgres'],env=env).decode().strip();guard(pg)
assert guard(pg)['Config']['Labels']['com.docker.compose.project']==s['project']
p=subprocess.run(cmd+['-f',s['overlay'],'stop','backend'],env=env,capture_output=True);assert p.returncode==0
labels=json.loads(subprocess.check_output(['docker','inspect',pg]))[0]['Config']['Labels'];assert labels['com.docker.compose.project']==s['project']
tables=sql(pg,"SELECT string_agg(quote_ident(tablename),',') FROM pg_tables WHERE schemaname='public' AND tablename<>'flyway_schema_history'");sql(pg,'SET session_replication_role=replica; TRUNCATE '+tables+' CASCADE')
p=subprocess.run(['docker','exec','-i',pg,'psql','-X','-q','-v','ON_ERROR_STOP=1','-U','postgres','-d','stockflow'],input=(o/'fresh-root-data.sql').read_bytes(),capture_output=True);assert p.returncode==0
if mode!='catalog':
 qty='0'if mode=='purchasing'else'100'
 q=f"""BEGIN;
 SET LOCAL session_replication_role=replica;
 INSERT INTO warehouses(id,code,name) VALUES(9001,'FIX-WH','Fixture warehouse'),(9002,'FIX-OTHER','Other fixture warehouse');
 INSERT INTO locations(id,warehouse_id,code,name) VALUES(9001,9001,'FIX-BIN','Fixture bin'),(9002,9002,'FIX-DEST','Fixture destination'),(9003,9001,'FIX-INTRA','Fixture alternate bin');
 INSERT INTO units(id,code,name) VALUES(9001,'FIX-EA','Fixture each');
 INSERT INTO suppliers(id,code,name) VALUES(9001,'FIX-SUP','Fixture supplier');
 INSERT INTO customers(id,code,name) VALUES(9001,'FIX-CUSTOMER','Fixture customer');
 INSERT INTO products(id,sku,name,base_unit_id,track_batch) VALUES(9001,'FIX-STOCK','Stock fixture',9001,true),(9002,'FIX-RECEIVE','Receiving fixture',9001,false);
 INSERT INTO batches(id,product_id,batch_number,manufactured_on) VALUES(9001,9001,'000BATCH','2026-01-01');
 INSERT INTO stock_balances(id,warehouse_id,location_id,product_id,batch_id,quantity_on_hand,quantity_reserved,average_unit_cost) VALUES(9001,9001,9001,9001,9001,12.123456,2.000001,10),(9002,9001,9001,9002,null,{qty},0,10);
 INSERT INTO inventory_valuation_currency(currency) VALUES('VND') ON CONFLICT DO NOTHING;
 INSERT INTO inventory_valuations(warehouse_id,product_id,currency,physical_quantity,inventory_value) VALUES(9001,9001,'VND',12.123456,121.234560000000),(9001,9002,'VND',{qty},{qty}*10);
 INSERT INTO stock_movements(id,created_at,movement_type,product_id,warehouse_id,location_id,batch_id,quantity,unit_cost,ref_type,ref_id,ref_line_id,posting_key,created_by) VALUES(9001,'2026-01-01T00:00:00Z','ADJUSTMENT',9001,9001,9001,9001,12.123456,10,'STOCK_ADJUSTMENT',9001,9001,'ui5r-legacy-read-fixture',1);
 """
 if mode=='sales':q+="INSERT INTO products(id,sku,name,base_unit_id) VALUES(9003,'FIX-EXTRA','Extra outbound fixture',9001); INSERT INTO stock_balances(id,warehouse_id,location_id,product_id,quantity_on_hand,average_unit_cost) VALUES(9003,9001,9001,9003,5,10); INSERT INTO inventory_valuations(warehouse_id,product_id,currency,physical_quantity,inventory_value) VALUES(9001,9003,'VND',5,50);"
 q+='COMMIT;';sql(pg,q)
p=subprocess.run(cmd+['-f',s['overlay'],'up','-d','--no-build','--wait','--wait-timeout','180','backend'],env=env,capture_output=True);(o/('reset-'+mode+'.log')).write_bytes(p.stdout+p.stderr);assert p.returncode==0
print('Reset only isolated fixture:',mode)

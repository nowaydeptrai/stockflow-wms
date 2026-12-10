import argparse as _recovery_argparse
_recovery_parser=_recovery_argparse.ArgumentParser(description="Manual local recovery utility; private evidence/configuration stays ignored.")
_recovery_parser.add_argument("--execute",action="store_true",help="Execute the documented bounded operation")
_recovery_parser.add_argument("--verify-current",action="store_true",help="Reverify current runtime without creating new posting identities")
_recovery_options=_recovery_parser.parse_args()
if not _recovery_options.execute:_recovery_parser.error("Explicit --execute is required; read scripts/recovery/README.md first")
"""Targeted clean-generation workflows; credentials/tokens remain in memory/private files."""
import json,urllib.request,urllib.error,secrets,uuid,sys
from decimal import Decimal
from pathlib import Path
r=Path(__file__).resolve().parents[2];o=r/'backend/logs/rec3';s=json.loads((o/'instance.json').read_text());private=Path(s['private_directory']);state=json.loads((o/'workflow-checkpoint.json').read_text()) if (o/'workflow-checkpoint.json').exists() else {};checks=state.setdefault('checks',{});tokens=[]
def save():(o/'workflow-checkpoint.json').write_text(json.dumps(state,indent=2))
def api(path,body=None,token=None,status=200,method=None,key=None):
 method=method or ('GET' if body is None else 'POST');headers={'Content-Type':'application/json'}
 if token:headers['Authorization']='Bearer '+token
 if key:headers['Idempotency-Key']=key
 req=urllib.request.Request('http://127.0.0.1:8080/api/v1'+path,data=None if body is None else json.dumps(body).encode(),headers=headers,method=method)
 try:response=urllib.request.urlopen(req,timeout=30);code=response.status;raw=response.read()
 except urllib.error.HTTPError as e:code=e.code;raw=e.read()
 if code!=status:
  try:error=json.loads(raw).get('message','response withheld')
  except Exception:error='response withheld'
  failure=o/'workflow-failure.json'
  if failure.exists():
   n=1
   while (o/('workflow-failure-'+str(n)+'.json')).exists():n+=1
   failure.rename(o/('workflow-failure-'+str(n)+'.json'))
  failure.write_text(json.dumps({'path':path,'method':method,'expected':status,'actual':code,'message':error},indent=2));raise RuntimeError('Targeted request failed; sanitized workflow-failure.json recorded')
 return json.loads(raw,parse_float=Decimal).get('data') if raw and code in [200,201] else None
def login(name,pw):
 t=api('/auth/login',{'username':name,'password':pw})['accessToken'];tokens.append(t);return t
def once(name,fn):
 if name not in state:state[name]=fn();save()
 return state[name]
try:
 admin=login(s['admin_username'],Path(s['admin_password_file']).read_text().strip());checks['admin_authentication']=True
 api('/users',None,None,401);checks['anonymous_denied']=True
 roles=api('/roles',token=admin);roleids={x['code']:x['id'] for x in roles};assert len(roleids)==6
 otherfile=private/'verification-password'
 if not otherfile.exists():otherfile.write_text('REC3!'+secrets.token_hex(24),encoding='ascii')
 other=otherfile.read_text().strip()
 def user(name,role):
  existing=api('/users?search='+name,token=admin)['content']
  if existing:return next(x['id'] for x in existing if x['username']==name)
  return api('/users',{'username':name,'password':other,'status':'ACTIVE','roleIds':[roleids[role]],'warehouseIds':[]},admin,201)['account']['id']
 once('checker',lambda:user('rec3.synthetic.checker','ADMIN'))
 once('viewer',lambda:user('rec3.synthetic.viewer','VIEWER'))
 checker=login('rec3.synthetic.checker',other);viewer=login('rec3.synthetic.viewer',other);api('/users',token=viewer,status=403);api('/warehouses',{'code':'REC3-DENIED','name':'REC3 synthetic denied command'},viewer,403);checks['viewer_admin_and_mutation_denied']=True
 wh=once('warehouse',lambda:api('/warehouses',{'code':'REC3-SYNTHETIC','name':'REC3 synthetic verification warehouse'},admin,201)['id'])
 loc=once('location',lambda:api('/warehouses/'+str(wh)+'/locations',{'code':'REC3-BIN','name':'REC3 synthetic bin'},admin,201)['id'])
 unit=once('unit',lambda:api('/units',{'code':'REC3-EA','name':'REC3 synthetic each'},admin,201)['id'])
 product=once('product',lambda:api('/products',{'sku':'REC3-SYNTHETIC','name':'REC3 synthetic verification product','baseUnitId':unit,'trackBatch':False,'trackExpiry':False},admin,201)['id'])
 supplier=once('supplier',lambda:api('/suppliers',{'code':'REC3-SYNTHETIC','name':'REC3 synthetic supplier'},admin,201)['id'])
 po=once('purchase_order',lambda:api('/purchase-orders',{'warehouseId':wh,'supplierId':supplier,'note':'REC3 synthetic verification; no historical data','lines':[{'productId':product,'orderUnitId':unit,'quantity':'10.000001','unitPrice':'10.000000'}]},admin,201)['order']['id'])
 path='/purchase-orders/'+str(po);d=api(path,token=admin)
 if d['order']['status']=='DRAFT':
  api(path+'/submit',{'version':999999},admin,409);api(path+'/submit',{'version':d['order']['version']},admin);checks['stale_version_rejected']=True;save()
 d=api(path,token=admin)
 if d['order']['status']=='PENDING_APPROVAL':api(path+'/approve',{'version':d['order']['version']},admin)
 d=api(path,token=admin);line=d['lines'][0]['id']
 if 'receipt' not in state:assert d['order']['status']=='CONFIRMED'
 checks['purchase_order_lifecycle']=True
 receipt=once('receipt',lambda:api('/goods-receipts',{'purchaseOrderId':po,'note':'REC3 synthetic receipt','lines':[{'purchaseOrderLineId':line,'locationId':loc,'enteredUnitId':unit,'enteredQuantity':'10.000001'}]},admin,201)['receipt']['id'])
 rp='/goods-receipts/'+str(receipt);d=api(rp,token=admin)
 if d['receipt']['status']=='DRAFT':api(rp+'/submit',{'version':d['receipt']['version']},admin)
 d=api(rp,token=admin)
 if d['receipt']['status']=='PENDING_APPROVAL':api(rp+'/approve',{'version':d['receipt']['version']},admin)
 d=api(rp,token=admin);version=once('receipt_post_version',lambda:d['receipt']['version']);key=once('receipt_post_key',lambda:str(uuid.uuid4()))
 if not checks.get('receipt_post_replay') or '--verify-current' in sys.argv:
  api(rp+'/post',{'version':version},admin,key=key);api(rp+'/post',{'version':version},admin,key=key);checks['receipt_post_replay']=True;save()
 balances=api('/inventory/balances?warehouseId='+str(wh),token=admin);assert len(balances['content'])==1
 if 'adjustment' not in state:assert Decimal(str(balances['content'][0]['physicalQuantity']))==Decimal('10.000001')
 checks['exact_balance']=True
 moves=api('/inventory/movements?warehouseId='+str(wh)+'&sourceType=GOODS_RECEIPT&sourceId='+str(receipt),token=admin);assert moves['totalElements']==1;checks['no_duplicate_movement']=True
 checks['representative_receipt_complete']=True;save()
 adj=once('adjustment',lambda:api('/stock-adjustments',{'warehouseId':wh,'reason':'REC3 synthetic decrease verification','lines':[{'locationId':loc,'productId':product,'enteredUnitId':unit,'enteredQuantity':1,'direction':'DECREASE','evidenceReference':'REC3-SYNTHETIC'}]},admin,201)['document']['id'])
 ap='/stock-adjustments/'+str(adj);d=api(ap,token=admin)
 if d['document']['status']=='DRAFT':api(ap+'/submit',{'version':d['document']['version']},admin)
 d=api(ap,token=admin)
 if d['document']['status']=='PENDING_APPROVAL':
  api(ap+'/approve',{'version':d['document']['version']},admin,403);api(ap+'/approve',{'version':d['document']['version']},checker);checks['maker_denied_independent_checker_approved']=True;save()
 d=api(ap,token=admin);av=once('adjustment_post_version',lambda:d['document']['version']);ak=once('adjustment_post_key',lambda:str(uuid.uuid4()))
 if not checks.get('adjustment_posted') or '--verify-current' in sys.argv:
  api(ap+'/post',{'version':av},admin,key=ak);checks['adjustment_posted']=True;save()
 balance=api('/inventory/balances?warehouseId='+str(wh),token=admin)['content'][0];assert Decimal(str(balance['physicalQuantity']))==Decimal('9.000001');checks['adjusted_exact_balance']=True
 valuations=api('/inventory/valuations?warehouseId='+str(wh),token=admin);assert Decimal(str(valuations['content'][0]['inventoryValue']))==Decimal('90.000010000000');checks['valuation_consistent']=True
 if '--verify-current' in sys.argv:checks['current_runtime_replay_reads_auth_verified']=True
 save()
 print(json.dumps({'checks':checks,'fixture_ids':{k:v for k,v in state.items() if k in ['warehouse','product','purchase_order','receipt']}}))
finally:
 for token in tokens:
  try:api('/auth/logout',{},token)
  except Exception:pass
 save()

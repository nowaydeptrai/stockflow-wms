import {expect,test,chromium,type BrowserContext,type Page} from '@playwright/test'
import {mkdtemp,rm,mkdir} from 'node:fs/promises'
import {resolve,sep} from 'node:path'
import {createHash} from 'node:crypto'

test('isolated release security six roles live restart and guarded uncertainty',async({request},testInfo)=>{
 test.skip(process.env.STOCKFLOW_CATALOG_ISOLATED!=='1'||process.env.STOCKFLOW_DEV_API_PORT!=='18083'||process.env.STOCKFLOW_PRODUCTION_E2E!=='1','Production frontend and disposable V42 required')
 test.setTimeout(180000)
 const secret=process.env.APP_ADMIN_PASSWORD!,rootName=process.env.APP_ADMIN_USERNAME!,origin='https://localhost:5175'
 const tokens:string[]=[];let context:BrowserContext|undefined;let profile='';let page:Page|undefined
 async function api(path:string,token:string,method='GET',data?:unknown,status=200){const response=await request.fetch('/api/v1'+path,{method,headers:{Authorization:'Bearer '+token},...(data===undefined?{}:{data})});if(response.status()!==status)throw new Error(`Release probe ${method} ${path}: ${response.status()} expected ${status}`);return response}
 async function json(path:string,token:string,method='GET',data?:unknown,status=200){return(await api(path,token,method,data,status)).json().then(r=>r.data)}
 async function login(name:string){const response=await request.post('/api/v1/auth/login',{data:{username:name,password:secret}});if(!response.ok())throw new Error('Disposable role login failed');const data=(await response.json()).data;tokens.push(data.accessToken);return data.accessToken as string}
 async function browserLogin(target:Page,name:string){await target.goto(origin+'/login');await target.getByRole('heading',{name:'Sign in to StockFlow'}).waitFor();await target.evaluate(({username,password})=>{document.querySelector<HTMLInputElement>('[name=username]')!.value=username;document.querySelector<HTMLInputElement>('[name=password]')!.value=password},{username:name,password:secret});await target.getByRole('button',{name:'Sign in',exact:true}).click();await expect(target.getByRole('heading',{name:'Warehouse workspace'})).toBeVisible()}
 async function browserLogout(target:Page){const ok=await target.evaluate(async()=>{const csrf=await fetch('/api/v1/auth/browser/csrf').then(r=>r.json());return(await fetch('/api/v1/auth/browser/logout',{method:'POST',headers:{'X-StockFlow-CSRF':csrf.data.csrfToken}})).ok});if(!ok)throw new Error('Browser verification logout failed');await target.reload()}
 async function cleanupProfile(){if(!profile)return;const target=resolve(profile),root=resolve('test-results')+sep;if(!target.startsWith(root))throw new Error('Unexpected disposable profile path');await rm(target,{recursive:true,force:true,maxRetries:5,retryDelay:100})}
 const root=await login(rootName)
 try{
  const roles=await json('/roles',root) as {id:number;code:string}[],permissions=await json('/permissions',root) as {id:number;code:string}[]
  const me=await json('/auth/me',root)
  await api('/users/'+me.id+'/status',root,'PATCH',{status:'INACTIVE'},409)
  await api('/users/'+me.id+'/roles',root,'PUT',{roleIds:[]},409)
  const roleTokens:Record<string,string>={};const roleNames:Record<string,string>={};const matrix=[]
  for(const role of roles){const name='release-'+role.code.toLowerCase().replaceAll('_','-');roleNames[role.code]=name;await json('/users',root,'POST',{username:name,password:secret,status:'ACTIVE',roleIds:[role.id],warehouseIds:role.code==='ADMIN'?[]:[9001]},201);const token=await login(name);roleTokens[role.code]=token
   const report=['ADMIN','WAREHOUSE_MANAGER','ACCOUNTANT'].includes(role.code)?200:403
   await api('/reports/dashboard',token,'GET',undefined,report);await api('/users',token,'GET',undefined,role.code==='ADMIN'?200:403)
   await api('/reports/inventory/valuations?warehouseId=9001',token,'GET',undefined,['ADMIN','ACCOUNTANT'].includes(role.code)?200:403)
   matrix.push({role:role.code,dashboard:report,administration:role.code==='ADMIN'?200:403})
  }
  expect(matrix).toHaveLength(6)
  await api('/inventory/balances?warehouseId=9002',roleTokens.WAREHOUSE_MANAGER,'GET',undefined,403)
  const viewer=roles.find(r=>r.code==='VIEWER')!,viewerBefore=await json('/roles/'+viewer.id,root),base=(viewerBefore.permissions as {id:number;code:string}[]).map(p=>p.id)
  const codes=(...names:string[])=>names.map(name=>{const p=permissions.find(p=>p.code===name);if(!p)throw new Error('Missing accepted permission');return p.id})
  const replace=(ids:number[])=>json('/roles/'+viewer.id+'/permissions',root,'PUT',{permissionIds:[...new Set(ids)]})
  await replace([...base,...codes('REPORT_READ','INVENTORY_READ','STOCKTAKING_READ')]);await api('/reports/dashboard',roleTokens.VIEWER)
  await api('/reports/inventory/valuations?warehouseId=9001',roleTokens.VIEWER,'GET',undefined,403)
  await replace([...base.filter(id=>id!==permissions.find(p=>p.code==='WAREHOUSE_READ')!.id),...codes('REPORT_READ','INVENTORY_READ')]);await api('/reports/inventory/quantities',roleTokens.VIEWER);await api('/reports/inventory/quantities?warehouseId=9001',roleTokens.VIEWER,'GET',undefined,403)
  const order=await json('/sales-orders',root,'POST',{warehouseId:9001,customerId:9001,lines:[{productId:9002,orderUnitId:9001,quantity:2,unitPrice:99}]},201)
  await json('/sales-orders/'+order.order.id+'/submit',root,'POST',{version:0});await json('/sales-orders/'+order.order.id+'/approve',root,'POST',{version:1})
  await replace([...base,...codes('REPORT_READ','SALES_ORDER_READ','SALES_PRICE_READ')]);const commercial=await json('/reports/sales?includeFinancial=true',roleTokens.VIEWER)
  if(!commercial.rows.length||!commercial.rows[0].commercial||commercial.rows.some((r:Record<string,unknown>)=>r.postingValue))throw new Error('Commercial-only projection is not isolated')
  await replace([...base,...codes('REPORT_READ','SALES_ORDER_READ','INVENTORY_READ','INVENTORY_COST_READ','GOODS_ISSUE_READ')]);const ledger=await json('/reports/sales?includeFinancial=true',roleTokens.VIEWER)
  if(!ledger.rows.length||!ledger.rows[0].postingValue||ledger.rows.some((r:Record<string,unknown>)=>r.commercial))throw new Error('Ledger-only projection is not isolated')
  await replace(base);await api('/reports/dashboard',roleTokens.VIEWER,'GET',undefined,403)
  profile=await mkdtemp(testInfo.outputPath('release-profile-'))
  async function start(){const c=await chromium.launchPersistentContext(profile,{channel:'msedge',headless:true,ignoreHTTPSErrors:true});return c}
  context=await start();page=context.pages()[0];page.on('dialog',d=>void d.accept());await browserLogin(page,rootName)
  const cookies=await context.cookies();const refresh=cookies.find(c=>c.name==='__Secure-StockFlowRefresh');if(!refresh||!refresh.httpOnly||!refresh.secure||refresh.sameSite!=='Strict')throw new Error('Refresh cookie protections missing')
  const oldCookie=createHash('sha256').update(refresh.value).digest('hex')
  const csrfDenied=await page.evaluate(async()=>({missing:(await fetch('/api/v1/auth/browser/logout',{method:'POST'})).status,bad:(await fetch('/api/v1/auth/browser/logout',{method:'POST',headers:{'X-StockFlow-CSRF':'invalid-proof'}})).status}));expect(csrfDenied).toEqual({missing:403,bad:403})
  await page.reload();await expect(page.getByRole('heading',{name:'Warehouse workspace'})).toBeVisible();const rotated=(await context.cookies()).find(c=>c.name==='__Secure-StockFlowRefresh');if(!rotated||createHash('sha256').update(rotated.value).digest('hex')===oldCookie)throw new Error('Live refresh cookie failed to rotate')
  const peer=await context.newPage();await Promise.all([page.reload(),peer.goto(origin+'/workspace')]);await expect(page.getByRole('heading',{name:'Warehouse workspace'})).toBeVisible();await expect(peer.getByRole('heading',{name:'Warehouse workspace'})).toBeVisible();await peer.close()
  const adjustment=await json('/stock-adjustments',root,'POST',{warehouseId:9001,reason:'Release recovery verification',lines:[{locationId:9001,productId:9002,enteredUnitId:9001,enteredQuantity:1,direction:'DECREASE',evidenceReference:'Disposable release recovery'}]},201)
  const adjustmentId=adjustment.document.id
  await json('/stock-adjustments/'+adjustmentId+'/submit',root,'POST',{version:0});await json('/stock-adjustments/'+adjustmentId+'/approve',roleTokens.ADMIN,'POST',{version:1})
  const posts:{key:string|undefined;version:number}[]=[]
  async function intercept(c:BrowserContext){await c.route('**/api/v1/stock-adjustments/'+adjustmentId+'/post',async route=>{posts.push({key:route.request().headers()['idempotency-key'],version:route.request().postDataJSON().version});if(posts.length===1){const reply=await route.fetch();if(!reply.ok())throw new Error('Disposable posting rejected');await route.abort('failed')}else await route.continue()})}
  await intercept(context);await page.goto(origin+'/workspace/stock-adjustments?id='+adjustmentId);await page.getByLabel('Warehouse scope').selectOption('9001');await page.getByRole('button',{name:'Post document',exact:true}).click();await page.getByRole('dialog').getByRole('button',{name:'Confirm',exact:true}).click();await expect(page.getByRole('alert')).toContainText('Posting is unconfirmed');expect(posts).toHaveLength(1)
  await browserLogout(page);await browserLogin(page,roleNames.ADMIN);await page.goto(origin+'/workspace/stock-adjustments?id='+adjustmentId);await page.getByLabel('Warehouse scope').selectOption('9001');await expect(page.getByRole('button',{name:'Recover exact posting result'})).toHaveCount(0);expect(posts).toHaveLength(1)
  await browserLogout(page);await browserLogin(page,rootName);await page.goto(origin+'/workspace/stock-adjustments?id='+adjustmentId);await page.getByLabel('Warehouse scope').selectOption('9001');await expect(page.getByRole('button',{name:'Recover exact posting result'})).toBeVisible()
  await page.close({runBeforeUnload:false});await context.close();context=await start();await intercept(context);page=context.pages()[0];page.on('dialog',d=>void d.accept());await page.goto(origin+'/workspace/stock-adjustments?id='+adjustmentId);await page.getByLabel('Warehouse scope').selectOption('9001');await expect(page.getByRole('button',{name:'Recover exact posting result'})).toBeVisible();expect(posts).toHaveLength(1)
  await page.getByRole('button',{name:'Recover exact posting result'}).click();await page.getByRole('dialog').getByRole('button',{name:'Confirm',exact:true}).click();await expect(page.getByRole('heading',{name:'Authoritative posting result'})).toBeVisible();expect(posts).toHaveLength(2);expect(posts[1]).toEqual(posts[0])
  const pools=await json('/inventory/valuations?warehouseId=9001&productId=9002',root);if(String(pools.content[0].physicalQuantity)!=='99'||String(pools.content[0].inventoryValue)!=='990')throw new Error('Replay duplicated or altered economic effects')
  const reconciliation=await json('/stock-adjustments/'+adjustmentId+'/reconciliation',root);if(reconciliation.reconciliationStatus!=='VERIFIED')throw new Error('Recovery reconciliation not verified')
  await page.goto(origin+'/workspace/sales-orders?id='+order.order.id);await page.getByLabel('Warehouse scope').selectOption('9001');let reservationPosts=0
  await context.route('**/api/v1/sales-orders/'+order.order.id+'/reservations',async route=>{if(route.request().method()!=='POST'){await route.continue();return}reservationPosts++;const response=await route.fetch();if(!response.ok())throw new Error('Disposable reservation rejected');await route.abort('failed')})
  await page.getByLabel('Sales order line ID',{exact:true}).selectOption(String(order.lines[0].id));await page.getByLabel('Inventory balance ID',{exact:true}).selectOption('9002');await page.getByLabel('Base quantity',{exact:true}).fill('0.123456');await page.getByRole('button',{name:'Reserve quantity'}).click();await expect(page.getByRole('button',{name:'Recover original reservation operation'})).toBeVisible();await page.reload();await page.getByLabel('Warehouse scope').selectOption('9001');await expect(page.getByText(/Unresolved reservation identity/)).toBeVisible();await expect(page.getByRole('button',{name:'Reserve quantity'})).toBeDisabled();expect(reservationPosts).toBe(1)
  const reservations=await json('/sales-orders/'+order.order.id+'/reservations',root);if(reservations.content.length!==1||String(reservations.content[0].baseQuantity)!=='0.123456')throw new Error('Unknown reservation not authoritatively reconciled: '+JSON.stringify(reservations))
  const count=await json('/stocktaking-sessions',root,'POST',{warehouseId:9001,mode:'TARGETED',coordinates:[{locationId:9001,productId:9002,batchId:null}]},201),countPath='/stocktaking-sessions/'+count.id
  const detail=await json(countPath,root),coordinate=detail.coordinates[0].id
  await json(countPath+'/coordinates/'+coordinate+'/open',root,'POST',{version:0});await json(countPath+'/coordinates/'+coordinate+'/observe',root,'POST',{version:1,quantity:98.5,evidence:'Disposable observed 98.5'});await json(countPath+'/coordinates/'+coordinate+'/review',roleTokens.ADMIN,'POST',{version:2})
  await page.goto(origin+'/workspace/stocktaking?id='+count.id);await page.getByLabel('Warehouse scope').selectOption('9001');await page.getByLabel('Show expected quantities and variances').check();let correctionPosts=0
  await context.route('**/api/v1'+countPath+'/coordinates/'+coordinate+'/correction',async route=>{correctionPosts++;const response=await route.fetch();if(!response.ok())throw new Error('Disposable correction rejected');await route.abort('failed')})
  await page.getByRole('button',{name:'Create correction draft',exact:true}).click();await page.getByRole('dialog').getByRole('button',{name:'Confirm',exact:true}).click();await expect(page.getByRole('button',{name:'Recover exact correction'})).toBeVisible();await page.reload();await page.getByLabel('Warehouse scope').selectOption('9001');await expect(page.getByText(/Unresolved correction identity/)).toBeVisible();await expect(page.getByRole('button',{name:'Create stocktake'})).toBeDisabled();await expect(page.getByRole('button',{name:'Create correction draft',exact:true})).toHaveCount(0);expect(correctionPosts).toBe(1)
  const investigation=await json(countPath+'/investigation?showExpected=true',root);if(investigation.corrections.events.length!==1)throw new Error('Correction reconciliation does not show exactly one linked draft')
  const guards=await page.evaluate(()=>Object.entries(localStorage).filter(([key])=>key.startsWith('stockflow.review.')).map(([key,value])=>({key,uuidOnly:/^[0-9a-f-]{36}$/i.test(value)})));if(guards.length!==2||guards.some(g=>!g.uuidOnly))throw new Error('Guard storage includes a prohibited payload')
  const blind=await json('/reports/stocktaking?warehouseId=9001&groupBy=COORDINATE',roleTokens.WAREHOUSE_MANAGER);if(JSON.stringify(blind).match(/expectedQuantity|reviewedVariance|varianceStatus|corrections/))throw new Error('Blind report leaked review evidence')
  const balance=await json('/inventory/balances?warehouseId=9001&productId=9002',root);if(String(balance.content[0].physicalQuantity)!=='99'||String(balance.content[0].reservedQuantity)!=='0.123456'||String(balance.content[0].availableQuantity)!=='98.876544')throw new Error('Independent final stock or reservation arithmetic differs')
  await page.goto(origin+'/workspace/audit');await page.getByLabel('Warehouse scope').selectOption('9001');await page.getByLabel('Entity type',{exact:true}).selectOption('LOCATION');await page.getByLabel('Entity ID',{exact:true}).selectOption('9001');await page.getByRole('button',{name:'Filter audit'}).click();await expect(page.getByRole('alert')).toHaveCount(0)
  await mkdir('../backend/logs/phase1212/screenshots',{recursive:true});await page.goto(origin+'/workspace/inventory-balances');await page.getByLabel('Warehouse scope').selectOption('9001');await expect(page.getByRole('table').first()).toContainText('98.876544');await page.screenshot({path:'../backend/logs/phase1212/screenshots/disposable-inventory.png',fullPage:true})
  await browserLogout(page)
  testInfo.annotations.push({type:'live-release-security',description:JSON.stringify({roles:matrix,partialGrants:'commercial/ledger/selector/revocation',csrfRejected:true,refreshRotated:true,crossTab:true,browserRestart:true,accountIsolation:true,exactPostingRequests:posts.length,independentFinal:{physical:'99',reserved:'0.123456',available:'98.876544',value:'990.000000000000'},reservationGuard:true,correctionGuard:true,locationLookup:true})})
 }finally{
  for(const token of tokens){const response=await request.post('/api/v1/auth/logout-all',{headers:{Authorization:'Bearer '+token}});expect([200,401].includes(response.status()),'Disposable logout-all').toBe(true);await api('/auth/me',token,'GET',undefined,401)}
  await context?.close();await cleanupProfile()
 }
})

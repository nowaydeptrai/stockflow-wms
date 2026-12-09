import {expect,test} from '@playwright/test'
test('isolated stocktaking recount corrections audit and valuation',async({page})=>{
 test.skip(process.env.STOCKFLOW_CATALOG_ISOLATED!=='1'||process.env.STOCKFLOW_DEV_API_PORT!=='18083','Disposable V42 required')
 test.setTimeout(120000);page.setDefaultTimeout(10000)
 await page.goto('/login');await page.getByRole('heading',{name:'Sign in to StockFlow'}).waitFor()
 await page.evaluate(({username,password})=>{document.querySelector<HTMLInputElement>('[name=username]')!.value=username;document.querySelector<HTMLInputElement>('[name=password]')!.value=password},{username:process.env.APP_ADMIN_USERNAME!,password:process.env.APP_ADMIN_PASSWORD!})
 await page.getByRole('button',{name:'Sign in',exact:true}).click();await expect(page.getByRole('heading',{name:'Warehouse workspace'})).toBeVisible()
 try{
  await page.goto('/workspace/stocktaking');await page.getByLabel('Warehouse scope').selectOption('9001')
  await page.getByRole('button',{name:'Create stocktake',exact:true}).click();await page.getByRole('dialog').getByRole('button',{name:'Confirm',exact:true}).click()
  await expect(page.getByRole('heading',{name:/Count sheet.*OPEN/})).toBeVisible()
  await page.getByRole('button',{name:'Cancel stocktake',exact:true}).click();await page.getByRole('dialog').getByLabel('Reason',{exact:true}).fill('Disposable FULL scope verification');await page.getByRole('dialog').getByRole('button',{name:'Confirm',exact:true}).click()
  await expect(page.getByRole('heading',{name:/Count sheet.*CANCELLED/})).toBeVisible()
  const prepared=await page.evaluate(async({username,password})=>{
   const tokens:string[]=[]
   async function login(name:string){const r=await fetch('/api/v1/auth/login',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({username:name,password})}).then(r=>r.json());if(!r.data?.accessToken)throw new Error('Verification sign-in failed');tokens.push(r.data.accessToken);return r.data.accessToken as string}
   const root=await login(username)
   async function call(path:string,token=root,body?:unknown,key?:string,expected=200,method=body===undefined?'GET':'POST'){
    const response=await fetch('/api/v1'+path,{method,headers:{Authorization:'Bearer '+token,'Content-Type':'application/json',...(key?{'Idempotency-Key':key}:{})},...(body===undefined?{}:{body:JSON.stringify(body)})})
    if(response.status!==expected)throw new Error('Verification '+method+' '+path+' returned '+response.status+' expected '+expected)
    return response.status===200||response.status===201?(await response.json()).data:null
   }
   try{
    const roles=await call('/roles') as Array<{id:number;code:string}>
    for(const [name,role] of [['count-checker','ADMIN'],['blind-counter','WAREHOUSE_STAFF'],['count-manager','WAREHOUSE_MANAGER']])await call('/users',root,{username:name,password,status:'ACTIVE',roleIds:[roles.find(r=>r.code===role)!.id],warehouseIds:role==='ADMIN'?[]:[9001]},undefined,201)
    const managerRole=roles.find(r=>r.code==='WAREHOUSE_MANAGER')!
    const managerGrants=await call('/roles/'+managerRole.id)
    const registry=await call('/permissions') as Array<{id:number;code:string}>
    await call('/roles/'+managerRole.id+'/permissions',root,{permissionIds:[...managerGrants.permissions.map((p:{id:number})=>p.id),registry.find(p=>p.code==='AUDIT_READ')!.id]},undefined,200,'PUT')
    const checker=await login('count-checker');const blind=await login('blind-counter');const manager=await login('count-manager')
    const created=await call('/stocktaking-sessions',root,{warehouseId:9001,mode:'TARGETED',coordinates:[{locationId:9001,productId:9002,batchId:null}]},undefined,201)
    const id=created.id;const path='/stocktaking-sessions/'+id
    async function detail(){return call(path+'?showExpected=true')}
    async function step(suffix:string,token=root,extra:Record<string,unknown>={}){const d=await detail();return call(path+suffix,token,{version:d.session.version,...extra})}
    let d=await detail();let coordinate=d.coordinates[0].id
    await step('/coordinates',root,{coordinate:{locationId:9003,productId:9002,batchId:null},reason:'Newly discovered eligible coordinate'})
    await step('/complete',root,{}).then(()=>{throw new Error('Uncounted scope completed')},()=>undefined)
    let zero=(await detail()).coordinates.find((line:{locationId:number})=>line.locationId===9003).id
    await step('/coordinates/'+zero+'/open',blind)
    for(const [from,to] of [[9001,9003],[9003,9001]]){
     const transfer=await call('/stock-transfers',root,{sourceWarehouseId:9001,destinationWarehouseId:9001,lines:[{sourceLocationId:from,destinationLocationId:to,productId:9002,enteredUnitId:9001,enteredQuantity:1}]},undefined,201)
     const p='/stock-transfers/'+transfer.document.id
     await call(p+'/submit',root,{version:0});await call(p+'/approve',checker,{version:1});await call(p+'/post',root,{version:2},crypto.randomUUID())
    }
    d=await detail();await call(path+'/coordinates/'+zero+'/observe',blind,{version:d.session.version,quantity:0,evidence:'Stale newly created balance'},undefined,409)
    await step('/coordinates/'+zero+'/recount',root,{reason:'Balance identity was created after opening'})
    zero=(await detail()).coordinates.find((line:{locationId:number})=>line.locationId===9003).id
    await step('/coordinates/'+zero+'/open',blind);await step('/coordinates/'+zero+'/observe',blind,{quantity:0,evidence:'Explicit zero observed'})
    await step('/coordinates/'+zero+'/review',checker)
    await step('/coordinates/'+coordinate+'/open',blind);await step('/coordinates/'+coordinate+'/observe',blind,{quantity:95,evidence:'Physical count 95'})
    const projection=await call(path,blind)
    if(JSON.stringify(projection).includes('expectedQuantity')||JSON.stringify(projection).includes('reviewedVariance'))throw new Error('Blind projection leaked')
    await call(path+'?showExpected=true',blind,undefined,undefined,403)
    d=await detail();await call(path+'/coordinates/'+coordinate+'/review',root,{version:d.session.version},undefined,403)
    async function adjustment(direction:string){
     const adj=await call('/stock-adjustments',root,{warehouseId:9001,reason:'Net-zero freshness verification',lines:[{locationId:9001,productId:9002,enteredUnitId:9001,enteredQuantity:1,direction,evidenceReference:'Disposable net-zero',...(direction==='INCREASE'?{positiveUnitCost:10}:{})}]},undefined,201)
     const p='/stock-adjustments/'+adj.document.id
     await call(p+'/submit',root,{version:0});await call(p+'/approve',checker,{version:1});await call(p+'/post',root,{version:2},crypto.randomUUID())
    }
    await adjustment('INCREASE');await adjustment('DECREASE')
    d=await detail();if(d.coordinates.find((line:{id:number})=>line.id===coordinate).status!=='STALE')throw new Error('Net-zero movement freshness lost')
    await call(path+'/coordinates/'+coordinate+'/review',checker,{version:d.session.version},undefined,409)
    await step('/coordinates/'+coordinate+'/recount',root,{reason:'Net-zero movement requires recount'})
    coordinate=(await detail()).coordinates.find((line:{locationId:number})=>line.locationId===9001).id
    await step('/coordinates/'+coordinate+'/open',blind);await step('/coordinates/'+coordinate+'/observe',blind,{quantity:95,evidence:'Fresh recount 95'});await step('/coordinates/'+coordinate+'/review',checker)
    d=await detail();const key=crypto.randomUUID();const body={version:d.session.version}
    const correction=await call(path+'/coordinates/'+coordinate+'/correction',root,body,key)
    const replay=await call(path+'/coordinates/'+coordinate+'/correction',root,body,key)
    if(JSON.stringify(correction)!==JSON.stringify(replay))throw new Error('Correction replay differs')
    await call(path+'/coordinates/'+coordinate+'/correction',root,{version:body.version+1},key,409)
    await call('/stock-adjustments/'+correction.adjustmentId,root,{version:0,lines:[{id:correction.adjustmentLineId,locationId:9001,productId:9002,enteredUnitId:9001,enteredQuantity:4,direction:'DECREASE',evidenceReference:'tamper'}]},undefined,409,'PATCH')
    await call('/stock-adjustments/'+correction.adjustmentId+'/cancel',root,{version:0,reason:'Test replacement lineage'})
    d=await detail();const replacement=await call(path+'/coordinates/'+coordinate+'/replace-correction',root,{version:d.session.version},crypto.randomUUID())
    await call('/stock-adjustments/'+replacement.adjustmentId+'/submit',root,{version:0});await call('/stock-adjustments/'+replacement.adjustmentId+'/approve',checker,{version:1})
    await adjustment('INCREASE');await adjustment('DECREASE')
    await call('/stock-adjustments/'+replacement.adjustmentId+'/post',root,{version:2},crypto.randomUUID(),409)
    await call('/stock-adjustments/'+replacement.adjustmentId+'/cancel',root,{version:2,reason:'Stale correction must be recounted'})
    await step('/coordinates/'+coordinate+'/recount',root,{reason:'Stale correction recount'})
    coordinate=(await detail()).coordinates.find((line:{locationId:number})=>line.locationId===9001).id
    await step('/coordinates/'+coordinate+'/open',blind);await step('/coordinates/'+coordinate+'/observe',blind,{quantity:95,evidence:'Current physical 95'});await step('/coordinates/'+coordinate+'/review',checker)
    const hidden=await call('/stocktaking-sessions',root,{warehouseId:9002,mode:'FULL',coordinates:[]},undefined,201)
    await call('/stocktaking-sessions/'+hidden.id,blind,undefined,undefined,404)
    await call('/operational-audit?warehouseId=9002',manager,undefined,undefined,403)
    const audit=await call('/operational-audit?warehouseId=9001&entityType=STOCKTAKING_SESSION&entityId='+id+'&limit=2',manager)
    if(audit.events.length!==2||!audit.nextBeforeId||JSON.stringify(audit).match(/payload|password|financial|email/i))throw new Error('Audit metadata or pagination failed')
    const next=await call('/operational-audit?warehouseId=9001&entityType=STOCKTAKING_SESSION&entityId='+id+'&limit=2&beforeId='+audit.nextBeforeId,manager)
    if(next.events.some((row:{id:number})=>row.id>=audit.nextBeforeId))throw new Error('Audit cursor overlap')
    const filtered=await call('/operational-audit?warehouseId=9001&entityType=STOCKTAKING_SESSION&entityId='+id+'&actorId='+created.createdBy+'&action=STOCKTAKING_RECOUNT_REQUESTED&from=2000-01-01T00:00:00Z&to=2100-01-01T00:00:00Z',manager)
    if(!filtered.events.length||filtered.events.some((row:{actorId:number;action:string})=>row.actorId!==created.createdBy||row.action!=='STOCKTAKING_RECOUNT_REQUESTED'))throw new Error('Audit actor/action/date filters failed')
    return {id,coordinate}
   }finally{await Promise.all(tokens.map(async token=>{const headers={Authorization:'Bearer '+token};const revoked=await fetch('/api/v1/auth/logout',{method:'POST',headers});if(!revoked.ok)throw new Error('Verification logout failed');const rejected=await fetch('/api/v1/auth/me',{headers});if(rejected.status!==401)throw new Error('Revoked verification bearer remains active')}))}
  },{username:process.env.APP_ADMIN_USERNAME!,password:process.env.APP_ADMIN_PASSWORD!})
  await page.goto('/workspace/stocktaking?id='+prepared.id);await page.getByLabel('Warehouse scope').selectOption('9001');await expect(page.getByRole('heading',{name:/Count sheet.*OPEN/})).toBeVisible()
  await expect(page.locator('th').filter({hasText:'Expected'})).toHaveCount(0)
  await page.getByLabel('Show expected quantities and variances').check()
  await expect(page.getByRole('button',{name:'Create correction draft',exact:true})).toBeVisible()
  let first=true;const intents:Array<{key:string;body:unknown}>=[]
  await page.route(/\/stocktaking-sessions\/\d+\/coordinates\/\d+\/correction$/,async route=>{intents.push({key:route.request().headers()['idempotency-key'],body:route.request().postDataJSON()});if(first){first=false;await route.fetch();await route.abort('failed')}else await route.continue()})
  await page.getByRole('button',{name:'Create correction draft',exact:true}).click();await page.getByRole('dialog').getByRole('button',{name:'Confirm',exact:true}).click()
  await expect(page.getByRole('button',{name:'Recover exact correction',exact:true})).toBeVisible();await page.getByRole('dialog').getByRole('button',{name:'Confirm',exact:true}).click()
  await expect(page.getByRole('heading',{name:'Linked adjustment draft'})).toBeVisible();expect(intents[0]).toEqual(intents[1]);await page.unroute(/\/stocktaking-sessions\/\d+\/coordinates\/\d+\/correction$/)
  await page.getByRole('link',{name:'Open linked adjustment',exact:true}).click()
  const adjustmentId=new URL(page.url()).searchParams.get('id')!
  await page.getByRole('button',{name:'Submit',exact:true}).click();await page.getByRole('dialog').getByRole('button',{name:'Confirm',exact:true}).click()
  await expect(page.getByRole('button',{name:'Approve independently',exact:true})).toBeDisabled()
  await page.evaluate(async({password,id})=>{const login=await fetch('/api/v1/auth/login',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({username:'count-checker',password})}).then(r=>r.json());const headers={Authorization:'Bearer '+login.data.accessToken,'Content-Type':'application/json'};try{const result=await fetch('/api/v1/stock-adjustments/'+id+'/approve',{method:'POST',headers,body:JSON.stringify({version:1})});if(!result.ok)throw new Error('Independent adjustment approval failed')}finally{await fetch('/api/v1/auth/logout',{method:'POST',headers})}},{password:process.env.APP_ADMIN_PASSWORD!,id:adjustmentId})
  await page.getByRole('button',{name:'Reload current document'}).click();await page.getByRole('button',{name:'Post document',exact:true}).click();await page.getByRole('dialog').getByRole('button',{name:'Confirm',exact:true}).click();await expect(page.getByRole('heading',{name:'Authoritative posting result'})).toBeVisible()
  await expect(page.getByRole('heading',{name:'Posting reconciliation'}).locator('..')).toContainText('VERIFIED')
  await page.goto('/workspace/stocktaking?id='+prepared.id);await page.getByLabel('Warehouse scope').selectOption('9001');await page.getByRole('button',{name:'Complete stocktake',exact:true}).click();await page.getByRole('dialog').getByRole('button',{name:'Confirm',exact:true}).click();await expect(page.getByRole('heading',{name:/Count sheet.*COMPLETED/})).toBeVisible()
  const final=await page.evaluate(async({username,password,id})=>{
   const login=await fetch('/api/v1/auth/login',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({username,password})}).then(r=>r.json());const headers={Authorization:'Bearer '+login.data.accessToken}
   try{const pool=await fetch('/api/v1/inventory/valuations?productId=9002',{headers}).then(r=>r.json());const value=pool.data.content.find((r:{warehouseId:number})=>r.warehouseId===9001)
    const evidence=await fetch('/api/v1/stocktaking-sessions/'+id+'/investigation?showExpected=true',{headers}).then(r=>r.json())
    const audit=await fetch('/api/v1/operational-audit?entityType=STOCKTAKING_SESSION&entityId='+id+'&action=STOCKTAKING_COMPLETED',{headers}).then(r=>r.json())
    return String(value.physicalQuantity)==='95'&&String(value.inventoryValue)==='950'&&evidence.data.observationOutcome==='VERIFIED'&&evidence.data.corrections.outcome==='VERIFIED'&&evidence.data.corrections.events.length===3&&audit.data.events.length===1
   }finally{await fetch('/api/v1/auth/logout',{method:'POST',headers})}
  },{username:process.env.APP_ADMIN_USERNAME!,password:process.env.APP_ADMIN_PASSWORD!,id:prepared.id})
  expect(final,'Final 95 units / 950 VND and verified provenance, replacement lineage and completion audit').toBe(true)
  await page.goto('/workspace/audit');await page.getByLabel('Entity type',{exact:true}).selectOption('STOCKTAKING_SESSION');await page.getByLabel('Entity ID',{exact:true}).fill(String(prepared.id));await page.getByRole('button',{name:'Filter audit',exact:true}).click();await expect(page.getByRole('link',{name:'STOCKTAKING_SESSION '+prepared.id}).first()).toBeVisible()
 }finally{const revoked=await page.evaluate(async()=>{const csrf=await fetch('/api/v1/auth/browser/csrf').then(r=>r.json());return(await fetch('/api/v1/auth/browser/logout',{method:'POST',headers:{'X-StockFlow-CSRF':csrf.data.csrfToken}})).ok});expect(revoked).toBe(true)}
})





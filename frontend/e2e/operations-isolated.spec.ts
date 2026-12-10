import {expect,test,type Page} from '@playwright/test'
async function approveIndependently(page:Page,kind:string,id:string){
 const result=await page.evaluate(async({username,password,kind,id})=>{
  const login=await fetch('/api/v1/auth/login',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({username,password})}).then(r=>r.json())
  const headers={Authorization:'Bearer '+login.data.accessToken,'Content-Type':'application/json'}
  let checker=''
  try{
   const detail=await fetch('/api/v1/'+kind+'/'+id,{headers}).then(r=>r.json())
   const maker=await fetch('/api/v1/'+kind+'/'+id+'/approve',{method:'POST',headers,body:JSON.stringify({version:detail.data.document.version})})
   const other=await fetch('/api/v1/auth/login',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({username:'ops-checker',password})}).then(r=>r.json())
   checker=other.data.accessToken
   const checked=await fetch('/api/v1/'+kind+'/'+id+'/approve',{method:'POST',headers:{Authorization:'Bearer '+checker,'Content-Type':'application/json'},body:JSON.stringify({version:detail.data.document.version})})
   return maker.status===403&&checked.ok
  }finally{
   if(checker)await fetch('/api/v1/auth/logout',{method:'POST',headers:{Authorization:'Bearer '+checker}})
   await fetch('/api/v1/auth/logout',{method:'POST',headers})
  }
 },{username:process.env.APP_ADMIN_USERNAME!,password:process.env.APP_ADMIN_PASSWORD!,kind,id})
 expect(result,'Maker denied and independent administrator approved').toBe(true)
 await page.getByRole('button',{name:'Reload current document'}).click()
 await expect(page.locator('.document-heading .status-label')).toHaveText('CONFIRMED')
}
test('isolated operations transfers adjustments reconciliation and replay',async({page})=>{
 test.skip(process.env.STOCKFLOW_CATALOG_ISOLATED!=='1'||process.env.STOCKFLOW_DEV_API_PORT!=='18083','Disposable V42 required')
 test.setTimeout(120000);page.setDefaultTimeout(10000)
 await page.goto('/login')
 await page.getByRole('heading',{name:'Sign in to StockFlow'}).waitFor()
 await page.evaluate(({username,password})=>{
  document.querySelector<HTMLInputElement>('[name=username]')!.value=username
  document.querySelector<HTMLInputElement>('[name=password]')!.value=password
 },{username:process.env.APP_ADMIN_USERNAME!,password:process.env.APP_ADMIN_PASSWORD!})
 await page.getByRole('button',{name:'Sign in',exact:true}).click()
 await expect(page.getByRole('heading',{name:'Warehouse workspace'})).toBeVisible()
 const checker=await page.evaluate(async({username,password})=>{
  const login=await fetch('/api/v1/auth/login',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({username,password})}).then(r=>r.json())
  const headers={Authorization:'Bearer '+login.data.accessToken,'Content-Type':'application/json'}
  try{
   const roles=await fetch('/api/v1/roles',{headers}).then(r=>r.json()) as {data:Array<{id:number;code:string}>}
   const created=await fetch('/api/v1/users',{method:'POST',headers,body:JSON.stringify({username:'ops-checker',password,status:'ACTIVE',warehouseIds:[],roleIds:[roles.data.find(role=>role.code==='ADMIN')!.id]})})
   return created.ok
  }finally{await fetch('/api/v1/auth/logout',{method:'POST',headers})}
 },{username:process.env.APP_ADMIN_USERNAME!,password:process.env.APP_ADMIN_PASSWORD!})
 expect(checker).toBe(true)
 const operations:Array<{kind:string;id:string;key:string;version:number}>=[]
 await page.route(/\/api\/v1\/stock-(transfers|adjustments)\/\d+\/post$/,async route=>{
  const request=route.request()
  const path=new URL(request.url()).pathname.split('/')
  operations.push({kind:path[3],id:path[4],key:request.headers()['idempotency-key'],version:request.postDataJSON().version})
  if(operations.length===1){await route.fetch();await route.abort('failed')}else await route.continue()
 })
 try{
  for(const scenario of [
   {kind:'stock-transfers',destination:'9002',location:'9002',quantity:'20'},
   {kind:'stock-transfers',destination:'9001',location:'9003',quantity:'10'},
   {kind:'stock-adjustments',direction:'INCREASE',quantity:'5',cost:'20'},
   {kind:'stock-adjustments',direction:'DECREASE',quantity:'5'},
  ]){
   const transfer=scenario.kind==='stock-transfers'
   await page.goto('/workspace/'+scenario.kind)
   await page.getByLabel('Warehouse scope').selectOption('9001')
   await page.getByRole('button',{name:'Create draft',exact:true}).click()
   const dialog=page.getByRole('dialog')
   if(transfer)await dialog.getByLabel('Destination warehouse',{exact:true}).selectOption(scenario.destination!)
   else await dialog.getByLabel('Adjustment reason',{exact:true}).fill('Isolated stock verification')
   await dialog.getByRole('button',{name:'Add line',exact:true}).click()
   await dialog.getByLabel('Product',{exact:true}).selectOption({label:'FIX-RECEIVE · Receiving fixture'})
   if(transfer){
    await dialog.getByLabel('Source location',{exact:true}).selectOption('9001')
    await dialog.getByLabel('Destination location',{exact:true}).selectOption(scenario.location!)
   }else{
    await dialog.getByLabel('Location',{exact:true}).selectOption('9001')
    await dialog.getByLabel('Direction',{exact:true}).selectOption(scenario.direction!)
    await dialog.getByLabel('Evidence reference',{exact:true}).fill('Isolated evidence')
    if(scenario.cost)await dialog.getByLabel('Approved base-unit acquisition cost (VND)',{exact:true}).fill(scenario.cost)
   }
   await dialog.getByLabel('Entered unit',{exact:true}).selectOption({label:'FIX-EA · Fixture each'})
   await dialog.getByLabel('Positive quantity magnitude',{exact:true}).fill(scenario.quantity)
   await dialog.getByRole('button',{name:'Save draft',exact:true}).click()
   await expect(dialog).toHaveCount(0)
   const id=new URL(page.url()).searchParams.get('id')!
   await page.getByRole('button',{name:'Submit',exact:true}).click()
   await page.getByRole('dialog').getByRole('button',{name:'Confirm',exact:true}).click()
   await expect(page.getByRole('button',{name:'Approve independently',exact:true})).toBeDisabled()
   await approveIndependently(page,scenario.kind,id)
   await page.getByRole('button',{name:'Post document',exact:true}).click()
   await page.getByRole('dialog').getByRole('button',{name:'Confirm',exact:true}).click()
   await expect.poll(()=>operations.length).toBeGreaterThan(0)
   if(operations.length===1){
    await expect(page.getByRole('alert')).toContainText('Posting is unconfirmed')
    await page.getByRole('button',{name:'Recover exact posting result',exact:true}).click()
    await page.getByRole('dialog').getByRole('button',{name:'Confirm',exact:true}).click()
    await expect.poll(()=>operations.length).toBeGreaterThanOrEqual(2);expect(operations[1]).toEqual(operations[0])
   }
   await expect(page.getByRole('heading',{name:'Authoritative posting result'})).toBeVisible()
   await expect(page.getByRole('heading',{name:'Posting reconciliation'}).locator('..')).toContainText('VERIFIED')
   if(transfer){
    const conserved=await page.evaluate(async({username,password})=>{
     const login=await fetch('/api/v1/auth/login',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({username,password})}).then(r=>r.json())
     const headers={Authorization:'Bearer '+login.data.accessToken}
     try{
      const pools=await fetch('/api/v1/inventory/valuations?productId=9002',{headers}).then(r=>r.json())
      const source=pools.data.content.find((row:{warehouseId:number})=>row.warehouseId===9001)
      const target=pools.data.content.find((row:{warehouseId:number})=>row.warehouseId===9002)
      return String(source.physicalQuantity)==='80'&&String(source.inventoryValue)==='800'&&String(target.physicalQuantity)==='20'&&String(target.inventoryValue)==='200'
     }finally{await fetch('/api/v1/auth/logout',{method:'POST',headers})}
    },{username:process.env.APP_ADMIN_USERNAME!,password:process.env.APP_ADMIN_PASSWORD!})
    expect(conserved,'Company value stays 1000; intra transfer leaves both warehouse valuation pools unchanged').toBe(true)
   }
  }
  await page.unroute(/\/api\/v1\/stock-(transfers|adjustments)\/\d+\/post$/)
  const checked=await page.evaluate(async({username,password,operations})=>{
   const login=await fetch('/api/v1/auth/login',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({username,password})}).then(r=>r.json())
   const headers={Authorization:'Bearer '+login.data.accessToken,'Content-Type':'application/json'}
   try{
    for(const operation of operations){
     const path='/api/v1/'+operation.kind+'/'+operation.id+'/post'
     const reply=await fetch(path,{method:'POST',headers:{...headers,'Idempotency-Key':operation.key},body:JSON.stringify({version:operation.version})})
     if(!reply.ok)return false
     const invalid=await fetch(path,{method:'POST',headers:{...headers,'Idempotency-Key':operation.key},body:JSON.stringify({version:operation.version+1})})
     if(invalid.status!==409)return false
    }
    async function command(path:string,body:unknown){
     const reply=await fetch('/api/v1'+path,{method:'POST',headers,body:JSON.stringify(body)})
     if(!reply.ok)throw new Error('Supporting operations command rejected '+path+' '+reply.status)
     return(await reply.json()).data
    }
    for(const kind of ['stock-transfers','stock-adjustments']){
     const created=await command('/'+kind,kind==='stock-transfers'?{sourceWarehouseId:9001,destinationWarehouseId:9002,lines:[]}:{warehouseId:9001,reason:'Disposable lifecycle',lines:[]})
     const path='/api/v1/'+kind+'/'+created.document.id
     const patched=await fetch(path,{method:'PATCH',headers,body:JSON.stringify({version:0,note:'Edited disposable draft'})})
     if(!patched.ok)throw new Error('Draft patch failed '+kind)
     const stale=await fetch(path,{method:'PATCH',headers,body:JSON.stringify({version:0,note:'Stale edit'})})
     if(stale.status!==409)throw new Error('Stale draft edit accepted '+kind)
     await command('/'+kind+'/'+created.document.id+'/cancel',{version:1,reason:'Disposable lifecycle complete'})
     const detail=await fetch(path,{headers}).then(r=>r.json())
     const list=await fetch('/api/v1/'+kind+'?status=CANCELLED&page=0&size=20',{headers}).then(r=>r.json())
     if(detail.data.document.status!=='CANCELLED'||!list.data.content.some((row:{id:number})=>row.id===created.document.id))throw new Error('Cancelled detail/filter mismatch '+kind)
    }
    const checkerLogin=await fetch('/api/v1/auth/login',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({username:'ops-checker',password})}).then(r=>r.json())
    const checkerHeaders={Authorization:'Bearer '+checkerLogin.data.accessToken,'Content-Type':'application/json'}
    try{
     const gross=await command('/stock-transfers',{sourceWarehouseId:9001,destinationWarehouseId:9001,lines:[
      {sourceLocationId:9003,destinationLocationId:9001,productId:9002,enteredUnitId:9001,enteredQuantity:10},
      {sourceLocationId:9001,destinationLocationId:9003,productId:9002,enteredUnitId:9001,enteredQuantity:75}]})
     await command('/stock-transfers/'+gross.document.id+'/submit',{version:0})
     const approved=await fetch('/api/v1/stock-transfers/'+gross.document.id+'/approve',{method:'POST',headers:checkerHeaders,body:JSON.stringify({version:1})})
     if(!approved.ok)throw new Error('Gross availability fixture approval failed')
     const rejected=await fetch('/api/v1/stock-transfers/'+gross.document.id+'/post',{method:'POST',headers:{...headers,'Idempotency-Key':crypto.randomUUID()},body:JSON.stringify({version:2})})
     if(rejected.status!==422)throw new Error('Incoming transfer offset gross source availability')
     const order=await command('/sales-orders',{warehouseId:9001,customerId:9001,lines:[{productId:9002,orderUnitId:9001,quantity:10,unitPrice:1}]})
     await command('/sales-orders/'+order.order.id+'/submit',{version:0})
     await command('/sales-orders/'+order.order.id+'/approve',{version:1})
     const reserved=await fetch('/api/v1/sales-orders/'+order.order.id+'/reservations',{method:'POST',headers:{...headers,'Idempotency-Key':crypto.randomUUID()},body:JSON.stringify({salesOrderLineId:order.lines[0].id,balanceId:9002,baseQuantity:10})})
     if(!reserved.ok)throw new Error('Reservation fixture failed')
     const decrease=await command('/stock-adjustments',{warehouseId:9001,reason:'Reservation protection verification',lines:[
      {locationId:9001,productId:9002,enteredUnitId:9001,enteredQuantity:61,direction:'DECREASE',evidenceReference:'Isolated evidence'}]})
     await command('/stock-adjustments/'+decrease.document.id+'/submit',{version:0})
     const checked=await fetch('/api/v1/stock-adjustments/'+decrease.document.id+'/approve',{method:'POST',headers:checkerHeaders,body:JSON.stringify({version:1})})
     if(!checked.ok)throw new Error('Decrease fixture approval failed')
     const protectedStock=await fetch('/api/v1/stock-adjustments/'+decrease.document.id+'/post',{method:'POST',headers:{...headers,'Idempotency-Key':crypto.randomUUID()},body:JSON.stringify({version:2})})
     if(protectedStock.status!==422)throw new Error('Adjustment consumed reserved stock')
     const roles=await fetch('/api/v1/roles',{headers}).then(r=>r.json()) as {data:Array<{id:number;code:string}>}
     const secret=crypto.randomUUID()+'Qa7!'
     await command('/users',{username:'ops-restricted',password:secret,status:'ACTIVE',roleIds:[roles.data.find(role=>role.code==='WAREHOUSE_MANAGER')!.id],warehouseIds:[9001]})
     const restricted=await fetch('/api/v1/auth/login',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({username:'ops-restricted',password:secret})}).then(r=>r.json())
     const restrictedHeaders={Authorization:'Bearer '+restricted.data.accessToken,'Content-Type':'application/json'}
     try{
      const inter=operations.find(row=>row.kind==='stock-transfers')!
      const hidden=await fetch('/api/v1/stock-transfers/'+inter.id,{headers:restrictedHeaders})
      if(hidden.status!==404)throw new Error('One-sided transfer visibility bypassed')
      const adjustment=operations.find(row=>row.kind==='stock-adjustments')!
      const redacted=await fetch('/api/v1/stock-adjustments/'+adjustment.id+'/reconciliation',{headers:restrictedHeaders})
      if(!redacted.ok||/"financial"\s*:/.test(await redacted.text()))throw new Error('Adjustment financial projection leaked')
      const priced=await fetch('/api/v1/stock-adjustments',{method:'POST',headers:restrictedHeaders,body:JSON.stringify({warehouseId:9001,reason:'Denied priced increase',lines:[{locationId:9001,productId:9002,enteredUnitId:9001,enteredQuantity:1,direction:'INCREASE',evidenceReference:'Denied',positiveUnitCost:1}]})})
      if(priced.status!==403)throw new Error('Unauthorized adjustment acquisition cost')
     }finally{await fetch('/api/v1/auth/logout',{method:'POST',headers:restrictedHeaders})}
    }finally{await fetch('/api/v1/auth/logout',{method:'POST',headers:checkerHeaders})}
    const pool=await fetch('/api/v1/inventory/valuations?productId=9002',{headers}).then(r=>r.json())
    const source=pool.data.content.find((row:{warehouseId:number})=>row.warehouseId===9001)
    const target=pool.data.content.find((row:{warehouseId:number})=>row.warehouseId===9002)
    // 1000 opening value, transfer 200, intra unchanged, increase 100, decrease round(900*5/85,12).
    const numerator=900n*5n*1000000000000n
    const removed=(numerator+85n/2n)/85n
    const expected=900n*1000000000000n-removed
    const expectedText=expected.toString().slice(0,-12)+'.'+expected.toString().slice(-12)
    return Number(source.physicalQuantity)===80&&String(source.inventoryValue)===expectedText&&Number(target.physicalQuantity)===20&&Number(target.inventoryValue)===200
   }finally{await fetch('/api/v1/auth/logout',{method:'POST',headers})}
  },{username:process.env.APP_ADMIN_USERNAME!,password:process.env.APP_ADMIN_PASSWORD!,operations})
  expect(checked,'Exact operation replay and authoritative transfer/adjustment quantities and values').toBe(true)
 }finally{
  const revoked=await page.evaluate(async()=>{
   const csrf=await fetch('/api/v1/auth/browser/csrf').then(r=>r.json())
   return(await fetch('/api/v1/auth/browser/logout',{method:'POST',headers:{'X-StockFlow-CSRF':csrf.data.csrfToken}})).ok
  })
  expect(revoked).toBe(true)
 }
})

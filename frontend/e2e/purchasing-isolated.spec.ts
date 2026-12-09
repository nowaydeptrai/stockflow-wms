import {expect,test} from '@playwright/test'
test('isolated purchasing partial receipts and exact posting replay',async({page})=>{
 test.skip(process.env.STOCKFLOW_CATALOG_ISOLATED!=='1'||process.env.STOCKFLOW_DEV_API_PORT!=='18083','Disposable V42 required')
 test.setTimeout(90000)
 page.setDefaultTimeout(10000);page.on('dialog',dialog=>void dialog.accept())
 await page.goto('/login')
 await page.getByRole('heading',{name:'Sign in to StockFlow'}).waitFor()
 await page.evaluate(({username,password})=>{
  document.querySelector<HTMLInputElement>('[name=username]')!.value=username
  document.querySelector<HTMLInputElement>('[name=password]')!.value=password
 },{username:process.env.APP_ADMIN_USERNAME!,password:process.env.APP_ADMIN_PASSWORD!})
 await page.getByRole('button',{name:'Sign in',exact:true}).click()
 await expect(page.getByRole('heading',{name:'Warehouse workspace'})).toBeVisible()
 try{
  await page.goto('/workspace/purchase-orders')
  await page.getByLabel('Warehouse scope').selectOption('9001')
  await page.getByRole('button',{name:'Create draft',exact:true}).click()
  let dialog=page.getByRole('dialog')
  await dialog.getByLabel('Supplier',{exact:true}).selectOption({label:'FIX-SUP · Fixture supplier'})
  await dialog.getByRole('button',{name:'Add line',exact:true}).click()
  await dialog.getByLabel('Product',{exact:true}).selectOption({label:'FIX-RECEIVE · Receiving fixture'})
  await dialog.getByLabel('Order unit ID',{exact:true}).selectOption('9001')
  await dialog.getByLabel('Quantity',{exact:true}).fill('100')
  await dialog.getByLabel('Purchase unit price (VND)',{exact:true}).fill('10')
  await dialog.getByRole('button',{name:'Save draft',exact:true}).click()
  await expect(dialog).toHaveCount(0)
  const orderId=new URL(page.url()).searchParams.get('id')!
  for(const action of ['Submit','Approve']){
   await page.getByRole('button',{name:action,exact:true}).click()
   await page.getByRole('dialog').getByRole('button',{name:'Confirm',exact:true}).click()
   await expect(page.getByRole('button',{name:action,exact:true})).toHaveCount(0)
  }
  const operations:Array<{id:string;version:string;key:string}>=[]
  await page.context().route('**/api/v1/goods-receipts/*/post',async route=>{
   const request=route.request()
   operations.push({id:new URL(request.url()).pathname.split('/')[4],version:String(request.postDataJSON().version),key:request.headers()['idempotency-key']})
   if(operations.length===1){
     await route.fetch()
     await route.abort('failed')
   }else await route.continue()
  })
  for(const quantity of ['60','40']){
   await page.getByRole('link',{name:'Receive this purchase order',exact:true}).click()
   dialog=page.getByRole('dialog')
   await dialog.getByRole('button',{name:'Add line',exact:true}).click()
   const sourceSelect=dialog.getByLabel('Source purchase order line',{exact:true})
   await expect(sourceSelect.locator('option')).toHaveCount(2)
   const sourceLine=await sourceSelect.locator('option').nth(1).getAttribute('value')
   await sourceSelect.selectOption(sourceLine!)
   await dialog.getByLabel('Owned location ID',{exact:true}).selectOption('9001')
   await dialog.getByLabel('Entered unit ID',{exact:true}).selectOption('9001')
   await dialog.getByLabel('Quantity',{exact:true}).fill(quantity)
   await dialog.getByRole('button',{name:'Save draft',exact:true}).click()
   await expect(dialog).toHaveCount(0)
   for(const action of ['Submit','Approve']){
    await page.getByRole('button',{name:action,exact:true}).click()
    await page.getByRole('dialog').getByRole('button',{name:'Confirm',exact:true}).click()
    await expect(page.getByRole('button',{name:action,exact:true})).toHaveCount(0)
   }
   await page.getByRole('button',{name:'Post receipt',exact:true}).click()
   await page.getByRole('dialog').getByRole('button',{name:'Confirm',exact:true}).click()
   if(quantity==='60'){
     await expect(page.getByRole('alert')).toContainText('Posting is unconfirmed')
     const pendingUrl=page.url();await page.reload();await page.getByLabel('Warehouse scope').selectOption('9001');await expect(page.getByRole('button',{name:'Recover exact posting result',exact:true})).toBeVisible()
     const context=page.context();await page.close({runBeforeUnload:false});page=await context.newPage();await page.goto(pendingUrl);await page.getByLabel('Warehouse scope').selectOption('9001');await expect(page.getByRole('button',{name:'Recover exact posting result',exact:true})).toBeVisible()
     await page.getByRole('button',{name:'Recover exact posting result',exact:true}).click()
     await page.getByRole('dialog').getByRole('button',{name:'Confirm',exact:true}).click()
     await expect.poll(()=>operations.length).toBeGreaterThanOrEqual(2);expect(operations[1]).toEqual(operations[0])
   }
   await expect(page.getByRole('heading',{name:'Authoritative posting result'})).toBeVisible()
   await page.getByRole('link',{name:'Source purchase order and fulfillment'}).click()
   await expect(page.getByRole('heading',{name:'Purchase fulfillment'})).toBeVisible()
  }
  await page.context().unroute('**/api/v1/goods-receipts/*/post')
  const result=await page.evaluate(async({username,password,operations,orderId})=>{
   const login=await fetch('/api/v1/auth/login',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({username,password})}).then(r=>r.json()) as {data:{accessToken:string}}
   const headers={Authorization:'Bearer '+login.data.accessToken}
   try{
    const batch=await fetch('/api/v1/inventory/batches',{method:'POST',headers:{...headers,'Content-Type':'application/json'},body:JSON.stringify({warehouseId:9001,productId:9001,batchNumber:'000BATCH',manufacturedOn:'2026-01-01'})})
    if(!batch.ok)throw new Error('Existing batch registration resolution failed')
    const conflictingBatch=await fetch('/api/v1/inventory/batches',{method:'POST',headers:{...headers,'Content-Type':'application/json'},body:JSON.stringify({warehouseId:9001,productId:9001,batchNumber:'000BATCH',manufacturedOn:'2026-01-02'})})
    if(conflictingBatch.status!==409)throw new Error('Conflicting immutable batch dates were admitted')
    const roles=await fetch('/api/v1/roles',{headers}).then(r=>r.json()) as {data:Array<{id:number;code:string}>}
    const role=roles.data.find(row=>row.code==='WAREHOUSE_MANAGER')!
    const secret=crypto.randomUUID()+'Qa7!'
    const created=await fetch('/api/v1/users',{method:'POST',headers:{...headers,'Content-Type':'application/json'},body:JSON.stringify({username:'po-nonfinancial-fixture',password:secret,status:'ACTIVE',roleIds:[role.id],warehouseIds:[9001]})})
    if(!created.ok)throw new Error('Scoped reader initialization failed')
    const reader=await fetch('/api/v1/auth/login',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({username:'po-nonfinancial-fixture',password:secret})}).then(r=>r.json()) as {data:{accessToken:string}}
    try{
      const readerHeaders={Authorization:'Bearer '+reader.data.accessToken}
      const scoped=await fetch('/api/v1/purchase-orders/'+orderId,{headers:readerHeaders})
      const redacted=await scoped.text()
      if(!scoped.ok||/"(unitPrice|currency|baseUnitCost|financial)"\s*:/.test(redacted))throw new Error('Purchasing financial redaction failed')
      const denied=await fetch('/api/v1/purchase-orders?warehouseId=9002',{headers:readerHeaders})
      if(denied.status!==403)throw new Error('Warehouse isolation failed')
    }finally{await fetch('/api/v1/auth/logout',{method:'POST',headers:{Authorization:'Bearer '+reader.data.accessToken}})}
    const replies=[]
    for(const operation of operations){
     const reply=await fetch('/api/v1/goods-receipts/'+operation.id+'/post',{method:'POST',headers:{...headers,'Content-Type':'application/json','Idempotency-Key':operation.key},body:JSON.stringify({version:Number(operation.version)})})
     replies.push(reply.status)
     const stale=await fetch('/api/v1/goods-receipts/'+operation.id+'/post',{method:'POST',headers:{...headers,'Content-Type':'application/json','Idempotency-Key':operation.key},body:JSON.stringify({version:Number(operation.version)+1})})
     if(stale.status!==409)throw new Error('Changed posting intent was accepted')
    }
    const order=await fetch('/api/v1/purchase-orders/'+orderId,{headers}).then(r=>r.json())
    const extra=await fetch('/api/v1/goods-receipts',{method:'POST',headers:{...headers,'Content-Type':'application/json'},body:JSON.stringify({purchaseOrderId:Number(orderId),lines:[{purchaseOrderLineId:order.data.lines[0].id,locationId:9001,enteredUnitId:9001,enteredQuantity:50}]})})
    if(extra.status!==409)throw new Error('Receipt beyond fully fulfilled order was admitted')
    const balance=await fetch('/api/v1/inventory/availability?warehouseId=9001&productId=9002',{headers}).then(r=>r.json())
    const valuation=await fetch('/api/v1/inventory/valuations?warehouseId=9001&productId=9002',{headers}).then(r=>r.json())
    const fulfillment=await fetch('/api/v1/purchase-orders/'+orderId+'/fulfillment',{headers}).then(r=>r.json())
    return {replies,quantity:String(Number(balance.data.content[0].physicalQuantity)),value:String(Number(valuation.data.content[0].inventoryValue)),evidence:fulfillment.data.evidenceStatus,outstanding:String(Number(fulfillment.data.lines[0].outstandingBaseQuantity))}
   }finally{await fetch('/api/v1/auth/logout',{method:'POST',headers})}
  },{username:process.env.APP_ADMIN_USERNAME!,password:process.env.APP_ADMIN_PASSWORD!,operations,orderId})
  expect(result).toEqual({replies:[200,200,200],quantity:'100',value:'1000',evidence:'VERIFIED',outstanding:'0'})
 }finally{
  const revoked=await page.evaluate(async()=>{
   const csrf=await fetch('/api/v1/auth/browser/csrf').then(r=>r.json()) as {data:{csrfToken:string}}
   return (await fetch('/api/v1/auth/browser/logout',{method:'POST',headers:{'X-StockFlow-CSRF':csrf.data.csrfToken}})).ok
  })
  expect(revoked).toBe(true)
 }
})

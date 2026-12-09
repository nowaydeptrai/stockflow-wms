import {expect,test} from '@playwright/test'
test('isolated sales reservations partial issues valuation and replay',async({page})=>{
 test.skip(process.env.STOCKFLOW_CATALOG_ISOLATED!=='1'||process.env.STOCKFLOW_DEV_API_PORT!=='18083','Disposable V42 required')
 test.setTimeout(90000);page.setDefaultTimeout(10000)
 await page.goto('/login')
 await page.getByRole('heading',{name:'Sign in to StockFlow'}).waitFor()
 await page.evaluate(({username,password})=>{
  document.querySelector<HTMLInputElement>('[name=username]')!.value=username
  document.querySelector<HTMLInputElement>('[name=password]')!.value=password
 },{username:process.env.APP_ADMIN_USERNAME!,password:process.env.APP_ADMIN_PASSWORD!})
 await page.getByRole('button',{name:'Sign in',exact:true}).click()
 await expect(page.getByRole('heading',{name:'Warehouse workspace'})).toBeVisible()
 const operations:Array<{id:string;key:string;version:number}>=[]
 try{
  await page.goto('/workspace/sales-orders')
  await page.getByLabel('Warehouse scope').selectOption('9001')
  await page.getByRole('button',{name:'Create draft',exact:true}).click()
  let dialog=page.getByRole('dialog')
  await dialog.getByLabel('Customer',{exact:true}).selectOption({label:'FIX-CUSTOMER · Fixture customer'})
  await dialog.getByRole('button',{name:'Add line',exact:true}).click()
  await dialog.getByLabel('Product',{exact:true}).selectOption({label:'FIX-RECEIVE · Receiving fixture'})
  await dialog.getByLabel('Order unit ID',{exact:true}).selectOption('9001')
  await dialog.getByLabel('Quantity',{exact:true}).fill('100')
  await dialog.getByLabel('Sales unit price (VND)',{exact:true}).fill('99')
  await dialog.getByRole('button',{name:'Save draft',exact:true}).click()
  await expect(dialog).toHaveCount(0)
  const orderId=new URL(page.url()).searchParams.get('id')!
  for(const action of ['Submit','Approve']){
   await page.getByRole('button',{name:action,exact:true}).click()
   await page.getByRole('dialog').getByRole('button',{name:'Confirm',exact:true}).click()
   await expect(page.getByRole('dialog')).toHaveCount(0)
  }
  const lineId=await page.evaluate(async({username,password,orderId})=>{
   const login=await fetch('/api/v1/auth/login',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({username,password})}).then(r=>r.json())
   const headers={Authorization:'Bearer '+login.data.accessToken}
   try{return String((await fetch('/api/v1/sales-orders/'+orderId,{headers}).then(r=>r.json())).data.lines[0].id)}
   finally{await fetch('/api/v1/auth/logout',{method:'POST',headers})}
  },{username:process.env.APP_ADMIN_USERNAME!,password:process.env.APP_ADMIN_PASSWORD!,orderId})
  await page.route('**/api/v1/goods-issues/*/post',async route=>{
   const request=route.request()
   operations.push({id:new URL(request.url()).pathname.split('/')[4],key:request.headers()['idempotency-key'],version:request.postDataJSON().version})
   if(operations.length===1){await route.fetch();await route.abort('failed')}else await route.continue()
  })
  for(const quantity of ['60','40']){
   await page.getByLabel('Sales order line ID',{exact:true}).selectOption(lineId)
   await page.getByLabel('Inventory balance ID',{exact:true}).selectOption('9002')
   await page.getByLabel('Base quantity',{exact:true}).fill(quantity)
   await page.getByRole('button',{name:'Reserve quantity',exact:true}).click()
   const preselect=page.getByRole('button',{name:/^Preselect reservation/}).last()
   await expect(preselect).toBeVisible()
   await preselect.click()
   const token=await page.getByLabel('Preselection credential',{exact:true}).inputValue()
   await page.getByRole('link',{name:'Prepare goods issue',exact:true}).click()
   dialog=page.getByRole('dialog')
   await dialog.getByRole('button',{name:'Add preselected allocation'}).click()
   await page.evaluate(credential=>{
    const input=document.querySelector<HTMLInputElement>('input[type=password]')!
    Object.getOwnPropertyDescriptor(HTMLInputElement.prototype,'value')!.set!.call(input,credential)
    input.dispatchEvent(new Event('input',{bubbles:true}))
   },token)
   await dialog.getByLabel('Entered unit ID',{exact:true}).selectOption('9001')
   await dialog.getByLabel('Whole-reservation entered quantity',{exact:true}).fill(quantity)
   await dialog.getByRole('button',{name:'Save draft',exact:true}).click()
   await expect(dialog).toHaveCount(0)
   for(const action of ['Submit','Approve']){
    await page.getByRole('button',{name:action,exact:true}).click()
    await page.getByRole('dialog').getByRole('button',{name:'Confirm',exact:true}).click()
    await expect(page.getByRole('dialog')).toHaveCount(0)
   }
   await page.getByRole('button',{name:'Post goods issue',exact:true}).click()
   await page.getByRole('dialog').getByRole('button',{name:'Confirm',exact:true}).click()
   if(quantity==='60'){
    await expect(page.getByRole('alert')).toContainText('Posting is unconfirmed')
    await page.getByRole('button',{name:'Recover exact posting result'}).click()
    await page.getByRole('dialog').getByRole('button',{name:'Confirm',exact:true}).click()
    await expect.poll(()=>operations.length).toBeGreaterThanOrEqual(2);expect(operations[1]).toEqual(operations[0])
   }
   await expect(page.getByRole('heading',{name:'Authoritative posting result'})).toBeVisible()
   await page.getByRole('link',{name:'Source sales order',exact:true}).click()
   await expect(page.getByRole('heading',{name:'Sales fulfillment'})).toBeVisible()
  }
  await page.unroute('**/api/v1/goods-issues/*/post')
  const checked=await page.evaluate(async({username,password,orderId,operations})=>{
   const login=await fetch('/api/v1/auth/login',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({username,password})}).then(r=>r.json())
   const headers={Authorization:'Bearer '+login.data.accessToken}
   try{
    for(const operation of operations){
     const reply=await fetch('/api/v1/goods-issues/'+operation.id+'/post',{method:'POST',headers:{...headers,'Content-Type':'application/json','Idempotency-Key':operation.key},body:JSON.stringify({version:operation.version})})
     if(!reply.ok)return false
    }
    const jsonHeaders={...headers,'Content-Type':'application/json'}
    async function command(path:string,body:unknown,extra:Record<string,string>={}){
     const reply=await fetch('/api/v1'+path,{method:'POST',headers:{...jsonHeaders,...extra},body:JSON.stringify(body)})
     if(!reply.ok)throw new Error('Isolated command '+path+' returned '+reply.status)
     return (await reply.json()).data
    }
    const extraOrder=await command('/sales-orders',{warehouseId:9001,customerId:9001,lines:[{productId:9003,orderUnitId:9001,quantity:5,unitPrice:999}]})
    const extraId=extraOrder.order.id
    await command('/sales-orders/'+extraId+'/submit',{version:0})
    await command('/sales-orders/'+extraId+'/approve',{version:1})
    const allocation=await command('/sales-orders/'+extraId+'/reservations',{salesOrderLineId:extraOrder.lines[0].id,balanceId:9003,baseQuantity:5},{'Idempotency-Key':crypto.randomUUID()})
    const roleReply=await fetch('/api/v1/roles',{headers}).then(r=>r.json()) as {data:Array<{id:number;code:string}>}
    const staffRole=roleReply.data.find(role=>role.code==='WAREHOUSE_STAFF')!
    const staffSecret=crypto.randomUUID()+'Qa7!'
    const staff=await command('/users',{username:'outbound-staff-fixture',password:staffSecret,status:'ACTIVE',roleIds:[staffRole.id],warehouseIds:[9001]})
    const staffLogin=await fetch('/api/v1/auth/login',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({username:'outbound-staff-fixture',password:staffSecret})}).then(r=>r.json())
    const staffHeaders={Authorization:'Bearer '+staffLogin.data.accessToken,'Content-Type':'application/json'}
    try{
     const discovery=await fetch('/api/v1/sales-orders/'+extraId+'/reservations',{headers:staffHeaders})
     if(discovery.status!==403)throw new Error('Staff gained reservation discovery')
     const selection=await command('/sales-orders/'+extraId+'/reservations/'+allocation.reservation.id+'/preselection',{recipientUserId:staff.account.id})
     const issueBody={salesOrderId:extraId,lines:[{credential:selection.credential,enteredUnitId:9001,enteredQuantity:5}]}
     const wrong=await fetch('/api/v1/goods-issues',{method:'POST',headers:jsonHeaders,body:JSON.stringify(issueBody)})
     if(wrong.status!==404)throw new Error('Recipient binding failed')
     const admitted=await fetch('/api/v1/goods-issues',{method:'POST',headers:staffHeaders,body:JSON.stringify(issueBody)})
     if(!admitted.ok)throw new Error('Authorized staff preselection failed')
     const issue=(await admitted.json()).data.issue
     const reused=await fetch('/api/v1/goods-issues',{method:'POST',headers:staffHeaders,body:JSON.stringify(issueBody)})
     if(reused.status!==409)throw new Error('Single-use handoff failed')
     const cancelled=await fetch('/api/v1/goods-issues/'+issue.id+'/cancel',{method:'POST',headers:staffHeaders,body:JSON.stringify({version:issue.version,reason:'Isolated cancellation check'})})
     if(!cancelled.ok)throw new Error('Staff draft cancellation failed')
     const reservations=await fetch('/api/v1/sales-orders/'+extraId+'/reservations',{headers}).then(r=>r.json())
     if(reservations.data.content[0].status!=='ACTIVE')throw new Error('Issue cancellation incorrectly released stock')
     const releaseKey=crypto.randomUUID()
     for(let replay=0;replay<2;replay++){
      const released=await fetch('/api/v1/sales-orders/'+extraId+'/reservations/'+allocation.reservation.id+'/release',{method:'POST',headers:{...headers,'Idempotency-Key':releaseKey}})
      if(!released.ok)throw new Error('Whole reservation release or replay failed')
     }
     const deniedOrder=await fetch('/api/v1/sales-orders/'+extraId,{headers:staffHeaders})
     if(deniedOrder.status!==403)throw new Error('Staff gained sales order read')
    }finally{await fetch('/api/v1/auth/logout',{method:'POST',headers:staffHeaders})}
    const managerRole=roleReply.data.find(role=>role.code==='WAREHOUSE_MANAGER')!
    const managerSecret=crypto.randomUUID()+'Qa7!'
    await command('/users',{username:'outbound-manager-fixture',password:managerSecret,status:'ACTIVE',roleIds:[managerRole.id],warehouseIds:[9001]})
    const managerLogin=await fetch('/api/v1/auth/login',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({username:'outbound-manager-fixture',password:managerSecret})}).then(r=>r.json())
    const managerHeaders={Authorization:'Bearer '+managerLogin.data.accessToken}
    try{
     const redacted=await fetch('/api/v1/sales-orders/'+orderId+'/fulfillment',{headers:managerHeaders}).then(r=>r.text())
     if(/"(commercial|issueCost|unitPrice)"\s*:/.test(redacted))throw new Error('Nonfinancial sales projection leaked')
     const denied=await fetch('/api/v1/sales-orders?warehouseId=9002',{headers:managerHeaders})
     if(denied.status!==403)throw new Error('Sales warehouse scope bypassed')
    }finally{await fetch('/api/v1/auth/logout',{method:'POST',headers:managerHeaders})}
    const fulfillment=await fetch('/api/v1/sales-orders/'+orderId+'/fulfillment',{headers}).then(r=>r.json())
    const pool=await fetch('/api/v1/inventory/valuations?warehouseId=9001&productId=9002',{headers}).then(r=>r.json())
    return fulfillment.data.fulfillmentState==='FULFILLED'&&Number(fulfillment.data.lines[0].issuedBaseQuantity)===100&&Number(fulfillment.data.lines[0].issueCost.historicalIssuedValue)===1000&&Number(pool.data.content[0].inventoryValue)===0&&Number(pool.data.content[0].physicalQuantity)===0
   }finally{await fetch('/api/v1/auth/logout',{method:'POST',headers})}
  },{username:process.env.APP_ADMIN_USERNAME!,password:process.env.APP_ADMIN_PASSWORD!,orderId,operations})
  expect(checked,'100 units at inventory cost 10, independent from sales price 99').toBe(true)
 }finally{
  const revoked=await page.evaluate(async()=>{
   const csrf=await fetch('/api/v1/auth/browser/csrf').then(r=>r.json())
   return(await fetch('/api/v1/auth/browser/logout',{method:'POST',headers:{'X-StockFlow-CSRF':csrf.data.csrfToken}})).ok
  })
  expect(revoked).toBe(true)
 }
})

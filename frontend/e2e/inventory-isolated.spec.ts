import {expect,test} from '@playwright/test'
test('isolated inventory workflow',async({page})=>{
 test.skip(process.env.STOCKFLOW_CATALOG_ISOLATED!=='1'||process.env.STOCKFLOW_DEV_API_PORT!=='18083','Disposable stack required')
 await page.goto('/login')
 await page.getByRole('heading',{name:'Sign in to StockFlow'}).waitFor()
 await page.evaluate(({user,password})=>{
  document.querySelector<HTMLInputElement>('[name=username]')!.value=user
  document.querySelector<HTMLInputElement>('[name=password]')!.value=password
 },{user:process.env.APP_ADMIN_USERNAME!,password:process.env.APP_ADMIN_PASSWORD!})
 await page.getByRole('button',{name:'Sign in',exact:true}).click()
 await expect(page.getByRole('heading',{name:'Warehouse workspace'})).toBeVisible()
 try{
  await page.goto('/workspace/inventory-balances')
  await page.getByLabel('Warehouse scope').selectOption('9001')
  await expect(page.getByRole('table')).toContainText('10.123455')
  await page.getByRole('link',{name:'Valuation',exact:true}).click()
  await expect(page.getByRole('table')).toContainText('121.234560000000')
  await page.getByRole('navigation',{name:'Modules'}).getByRole('link',{name:'Batches',exact:true}).click()
  await expect(page.getByRole('table')).toContainText('000BATCH')
  await expect(page.getByRole('table')).toContainText('No expiry date recorded')
  await page.getByRole('link',{name:'Inventory movements',exact:true}).click()
  await expect(page.getByRole('table')).toContainText('12.123456')
  await expect(page.getByRole('table')).toContainText('Historical conversion evidence unavailable')
  await page.goto('/workspace/locations?warehouse=9001')
  await page.getByRole('button',{name:'FIX-BIN',exact:true}).click()
  await page.getByRole('button',{name:'Change status',exact:true}).click()
  await page.getByRole('dialog').getByRole('button',{name:'Confirm',exact:true}).click()
  await expect(page.getByRole('alert')).toContainText('dependency')
  await page.goto('/workspace/warehouses?id=9001')
  await page.getByRole('button',{name:'Edit record'}).click()
  await page.getByRole('dialog').getByLabel('Name',{exact:true}).fill('Updated fixture warehouse')
  await page.getByRole('dialog').getByRole('button',{name:'Save',exact:true}).click()
  await expect(page.getByRole('heading',{name:/Updated fixture warehouse/})).toBeVisible()
  const checked=await page.evaluate(async({username,password})=>{
    const login=await fetch('/api/v1/auth/login',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({username,password})}).then(r=>r.json()) as {data:{accessToken:string}}
    const adminHeaders={Authorization:'Bearer '+login.data.accessToken,'Content-Type':'application/json'}
    let readerToken=''
    try{
      const roles=await fetch('/api/v1/roles',{headers:adminHeaders}).then(r=>r.json()) as {data:Array<{id:number;code:string}>}
      const role=roles.data.find(row=>row.code==='VIEWER')!
      const secret=crypto.randomUUID()+'Qa7!'
      const created=await fetch('/api/v1/users',{method:'POST',headers:adminHeaders,body:JSON.stringify({username:'isolated-inventory-reader',password:secret,status:'ACTIVE',roleIds:[role.id],warehouseIds:[9001]})})
      if(!created.ok)return false
      const identity=await fetch('/api/v1/auth/login',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({username:'isolated-inventory-reader',password:secret})}).then(r=>r.json()) as {data:{accessToken:string}}
      readerToken=identity.data.accessToken
      const headers={Authorization:'Bearer '+readerToken}
      const balances=await fetch('/api/v1/inventory/balances?warehouseId=9001',{headers})
      const valuation=await fetch('/api/v1/inventory/valuations?warehouseId=9001',{headers})
      const denied=await fetch('/api/v1/inventory/balances?warehouseId=9002',{headers})
      return balances.ok&&valuation.status===403&&denied.status===403
    }finally{
      if(readerToken)await fetch('/api/v1/auth/logout',{method:'POST',headers:{Authorization:'Bearer '+readerToken}})
      await fetch('/api/v1/auth/logout',{method:'POST',headers:adminHeaders})
    }
  },{username:process.env.APP_ADMIN_USERNAME!,password:process.env.APP_ADMIN_PASSWORD!})
  expect(checked,'Scoped nonfinancial bearer admits quantities and denies costs and other warehouses').toBe(true)
 }finally{
  const revoked=await page.evaluate(async()=>{
   const csrf=await fetch('/api/v1/auth/browser/csrf').then(r=>r.json()) as {data:{csrfToken:string}}
   return (await fetch('/api/v1/auth/browser/logout',{method:'POST',headers:{'X-StockFlow-CSRF':csrf.data.csrfToken}})).ok
  })
  expect(revoked).toBe(true)
 }
})

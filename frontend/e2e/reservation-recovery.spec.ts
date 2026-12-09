import {expect,test} from '@playwright/test'
test('unknown reservation blocks new UUIDs after reload without storing quantity or credentials',async({page})=>{
 let posts=0;page.on('dialog',d=>void d.accept())
 const permissions=['SALES_ORDER_READ','INVENTORY_RESERVE','INVENTORY_READ','WAREHOUSE_READ','PRODUCT_READ','UNIT_READ']
 const user={id:1,username:'allocator',roles:[],permissions,warehouseScope:{globalAccess:true,warehouseIds:[11]}}
 await page.route('**/api/v1/**',async route=>{const path=new URL(route.request().url()).pathname;let data:unknown
  if(path.endsWith('/csrf'))data={csrfToken:'a'.repeat(43)}
  else if(path.endsWith('/refresh'))data={user,accessToken:'synthetic-memory-token',tokenType:'Bearer',accessTokenExpiresAt:new Date(Date.now()+600000).toISOString()}
  else if(path.endsWith('/me'))data=user
  else if(path.endsWith('/warehouses'))data={content:[{id:11,code:'WH',name:'Warehouse',status:'ACTIVE'}],totalElements:1}
  else if(path.endsWith('/inventory/balances'))data={content:[{id:9002,productId:9,locationId:12,availableQuantity:'100'}],totalElements:1}
  else if(path.endsWith('/reservations')&&route.request().method()==='POST'){posts++;await route.abort('failed');return}
  else if(path.endsWith('/reservations'))data={content:posts?[{id:77,status:'ACTIVE',salesOrderLineId:7,baseQuantity:'0.123456'}]:[],totalElements:posts?1:0}
  else if(path.endsWith('/fulfillment'))data={status:'VERIFIED'}
  else data={order:{id:55,code:'SO-55',warehouseId:11,status:'CONFIRMED',version:2},lines:[{id:7,productId:9,baseQuantity:'1'}]}
  await route.fulfill({json:{success:true,data}})
 })
 await page.goto('/workspace/sales-orders?id=55');await page.getByLabel('Warehouse scope').selectOption('11');await page.getByLabel('Sales order line ID',{exact:true}).selectOption('7');await page.getByLabel('Inventory balance ID',{exact:true}).selectOption('9002');await page.getByLabel('Base quantity',{exact:true}).fill('0.123456');await page.getByRole('button',{name:'Reserve quantity'}).click();await expect(page.getByRole('button',{name:'Recover original reservation operation'})).toBeVisible();expect(posts).toBe(1)
 const saved=await page.evaluate(()=>Object.entries(localStorage).filter(([key])=>key.startsWith('stockflow.review.')));expect(saved).toHaveLength(1);expect(saved[0][1]).toMatch(/^[0-9a-f-]{36}$/i);expect(JSON.stringify(saved)).not.toContain('0.123456')
 await page.reload();await page.getByLabel('Warehouse scope').selectOption('11');await expect(page.getByText(/Unresolved reservation identity/)).toBeVisible();await expect(page.getByRole('button',{name:'Reserve quantity'})).toBeDisabled();await expect(page.getByRole('button',{name:'Release whole reservation 77'})).toBeDisabled();expect(posts).toBe(1)
})

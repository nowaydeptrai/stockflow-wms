import { expect,test } from '@playwright/test'
test('scoped inventory retains exact quantities and denies valuation without cost access',async({page})=>{
 let permissions=['WAREHOUSE_READ','INVENTORY_READ','BATCH_READ']
 await page.route('**/api/v1/**',async route=>{
  const url=new URL(route.request().url())
  const data=url.pathname.endsWith('/csrf')?{csrfToken:'a'.repeat(43)}:
   url.pathname.endsWith('/refresh')?{user:{id:1,username:'inventory-reader',roles:[],permissions,warehouseScope:{globalAccess:false,warehouseIds:[11]}},accessToken:'mock-memory-token',tokenType:'Bearer',accessTokenExpiresAt:new Date(Date.now()+600000).toISOString()}:
   url.pathname.endsWith('/me')?{id:1,username:'inventory-reader',roles:[],permissions,warehouseScope:{globalAccess:false,warehouseIds:[11]}}:
   url.pathname.endsWith('/warehouses')?{content:[{id:11,code:'WH',name:'Warehouse',status:'ACTIVE'}],totalElements:1}:
   {content:[{id:42,productId:5,baseUnitId:7,warehouseId:11,locationId:3,batchId:null,physicalQuantity:'12345678901234.123456',reservedQuantity:'0.000001',availableQuantity:'12345678901234.123455'}],totalElements:1}
  await route.fulfill({json:{success:true,data}})
 })
 await page.goto('/workspace/inventory-balances')
 await expect(page.getByText('Select an active authorized warehouse to view inventory.')).toBeVisible()
 await page.getByLabel('Warehouse scope').selectOption('11')
 await expect(page.getByRole('table')).toContainText('12345678901234.123455')
 await expect(page.getByRole('link',{name:'Valuation',exact:true})).toHaveCount(0)
 await page.goto('/workspace/inventory-balances?view=valuations')
 await expect(page.getByRole('heading',{name:'Access denied'})).toBeVisible()
 permissions=[]
 await page.evaluate(()=>window.dispatchEvent(new Event('focus')))
 await expect(page.getByRole('link',{name:'Inventory balances',exact:true})).toHaveCount(0)
})

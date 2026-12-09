import {expect,test} from '@playwright/test'
test('blind count sheet drops protected fields and clears revoked access',async({page})=>{
 let grants=['WAREHOUSE_READ','STOCKTAKING_READ','STOCKTAKING_ENTRY'];let status='UNCOUNTED';let observed:number|null=null;let version=0
 const user=()=>({id:2,username:'blind-counter',roles:['WAREHOUSE_STAFF'],permissions:grants,warehouseScope:{globalAccess:false,warehouseIds:[11]}})
 await page.route('**/api/v1/**',async route=>{
  const url=new URL(route.request().url());const path=url.pathname;let data:unknown
  if(path.endsWith('/csrf'))data={csrfToken:'a'.repeat(43)}
  else if(path.endsWith('/refresh'))data={user:user(),accessToken:'mock-memory-token',tokenType:'Bearer',accessTokenExpiresAt:new Date(Date.now()+600000).toISOString()}
  else if(path.endsWith('/me'))data=user()
  else if(path.endsWith('/warehouses'))data={content:[{id:11,code:'COUNT',name:'Count warehouse',status:'ACTIVE'}],totalElements:1}
  else if(path.endsWith('/open')){expect(route.request().postDataJSON()).toEqual({version:0});status='OPEN';version++;data={id:1,version}}
  else if(path.endsWith('/observe')){expect(route.request().postDataJSON()).toEqual({version:1,quantity:0,evidence:'Confirmed empty'});status='OBSERVED';observed=0;version++;data={id:1,version}}
  else if(path.endsWith('/investigation')){expect(url.searchParams.get('showExpected')).toBe('false');data={session:{id:1},observationOutcome:'INSUFFICIENT_EVIDENCE',attempts:{events:[{id:1,expectedQuantity:777777,variance:777777}],nextAfterId:null}}}
  else if(path.endsWith('/stocktaking-sessions/1')){expect(url.searchParams.get('showExpected')).toBe('false');data={session:{id:1,warehouseId:11,createdBy:1,status:'OPEN',version},coordinates:[{id:1,locationId:9,productId:10,batchId:null,baseUnitId:3,status,observedQuantity:observed,expectedQuantity:777777,reviewedVariance:777777}]}}
  await route.fulfill({json:{success:true,data}})
 })
 await page.goto('/workspace/stocktaking?id=1');await page.getByLabel('Warehouse scope').selectOption('11')
 await expect(page.getByText('Uncounted',{exact:true})).toBeVisible();await expect(page.getByText('777777',{exact:true})).toHaveCount(0)
 await expect(page.getByLabel('Show expected quantities and variances')).toHaveCount(0)
 await page.getByRole('button',{name:'Open window',exact:true}).click();await page.getByRole('dialog').getByRole('button',{name:'Confirm',exact:true}).click()
 await page.getByRole('button',{name:'Observe',exact:true}).click();await page.getByRole('dialog').getByLabel('Observed base quantity').fill('0');await page.getByRole('dialog').getByLabel('Observation evidence').fill('Confirmed empty');await page.getByRole('dialog').getByRole('button',{name:'Confirm',exact:true}).click()
 await expect(page.getByText('Explicit zero (0)',{exact:true})).toBeVisible()
 grants=['WAREHOUSE_READ'];await page.evaluate(()=>window.dispatchEvent(new Event('focus')))
 await expect(page.getByRole('heading',{name:'Access denied'})).toBeVisible();await expect(page.getByText('Explicit zero (0)',{exact:true})).toHaveCount(0)
})

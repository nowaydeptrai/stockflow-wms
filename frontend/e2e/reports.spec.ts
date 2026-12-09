import {expect,test} from '@playwright/test'

test('report cursors preserve exact facts, export filters and revoked visibility',async({page})=>{
 let permissions=['REPORT_READ','WAREHOUSE_READ','INVENTORY_READ','INVENTORY_COST_READ']
 const user=()=>({id:1,username:'report-reader',roles:[],permissions,warehouseScope:{globalAccess:false,warehouseIds:[11]}})
 let exportQuery=''
 await page.route('**/api/v1/**',async route=>{
  const url=new URL(route.request().url());const path=url.pathname
  let data:unknown
  if(path.endsWith('/csrf'))data={csrfToken:'a'.repeat(43)}
  else if(path.endsWith('/refresh'))data={user:user(),accessToken:'mock-memory-token',tokenType:'Bearer',accessTokenExpiresAt:new Date(Date.now()+600000).toISOString()}
  else if(path.endsWith('/me'))data=user()
  else if(path.endsWith('/warehouses'))data={content:[{id:11,code:'WH',name:'Warehouse',status:'ACTIVE'}],totalElements:1}
  else if(path.includes('/exports/')){exportQuery=url.search;await route.fulfill({status:413,json:{success:false}});return}
  else if(path.endsWith('/inventory/quantities'))data={generatedAt:'2026-12-09T08:00:00Z',rows:[{warehouseId:'11',productId:url.searchParams.has('cursor')?'9007199254740994':'9007199254740993',physical:'12345678901234.123456',reserved:'0',available:'12345678901234.123456'}],nextCursor:url.searchParams.has('cursor')?null:'opaque-cursor'}
  else data={}
  await route.fulfill({json:{success:true,data}})
 })
 await page.goto('/workspace/reports?report=inventory-quantities')
 await page.getByLabel('Warehouse scope').selectOption('11')
 const table=page.getByRole('table')
 await expect(table).toContainText('9007199254740993');await expect(table).toContainText('12345678901234.123456')
 await page.getByRole('button',{name:'Next report page',exact:true}).click()
 await expect(table).toContainText('9007199254740994');await expect(table).not.toContainText('9007199254740993')
 await page.getByRole('button',{name:'Export CSV',exact:true}).click()
 await expect(page.getByText(/Export exceeds 10,000 rows/)).toBeVisible()
 expect(new URLSearchParams(exportQuery).get('warehouseId')).toBe('11')
 expect(new URLSearchParams(exportQuery).has('cursor')).toBe(false);expect(new URLSearchParams(exportQuery).has('limit')).toBe(false)
 await page.getByRole('button',{name:'First report page',exact:true}).click();await expect(table).toContainText('9007199254740993')
 permissions=[];await page.evaluate(()=>window.dispatchEvent(new Event('focus')))
 await expect(page.getByRole('heading',{name:'Access denied'})).toBeVisible();await expect(page.getByText('12345678901234.123456')).toHaveCount(0)
})

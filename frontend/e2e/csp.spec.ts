import {expect,test} from '@playwright/test'
test('production CSP permits lazy modules and solid chart legends without inline styles',async({page})=>{
 const violations:string[]=[]
 await page.exposeFunction('recordCspViolation',(directive:string)=>{violations.push(directive)})
 await page.addInitScript(()=>document.addEventListener('securitypolicyviolation',event=>{void (window as unknown as {recordCspViolation:(value:string)=>Promise<void>}).recordCspViolation(event.violatedDirective)}))
 await page.route('**/*',async route=>{if(!route.request().isNavigationRequest()){await route.fallback();return}const response=await route.fetch();await route.fulfill({response,headers:{...response.headers(),'Content-Security-Policy':"default-src 'self'; script-src 'self'; style-src 'self'; img-src 'self'; connect-src 'self'; object-src 'none'; base-uri 'none'; form-action 'self'"}})})
 await page.route('**/api/v1/**',async route=>{const path=new URL(route.request().url()).pathname;const user={id:1,username:'chart-reader',roles:[],permissions:['REPORT_READ','INVENTORY_READ','WAREHOUSE_READ','GOODS_RECEIPT_READ','GOODS_ISSUE_READ'],warehouseScope:{globalAccess:true,warehouseIds:[11]}};let data:unknown
 if(path.endsWith('/csrf'))data={csrfToken:'a'.repeat(43)}
 else if(path.endsWith('/refresh'))data={user,accessToken:'synthetic-memory-token',tokenType:'Bearer',accessTokenExpiresAt:new Date(Date.now()+600000).toISOString()}
 else if(path.endsWith('/me'))data=user
 else if(path.endsWith('/warehouses'))data={content:[{id:11,code:'WH',name:'Warehouse',status:'ACTIVE'}],totalElements:1}
 else if(path.endsWith('/dashboard'))data={generatedAt:'2026-12-09T00:00:00Z',trends:{from:'2026-12-08',to:'2026-12-09',bucket:'DAY',buckets:[{from:'2026-12-08',to:'2026-12-09',goodsReceipts:1,goodsIssues:0}]}}
 else data={rows:[],nextCursor:null}
 await route.fulfill({json:{success:true,data}})
 })
 await page.goto('/workspace/dashboard');await expect(page.getByRole('img',{name:/Operational document flow/})).toBeVisible()
 await expect.poll(()=>page.locator('.chart-series-0').first().evaluate(el=>getComputedStyle(el).backgroundColor)).toBe('rgb(75, 80, 85)')
 await page.getByText('Exact chart data',{exact:true}).click();await expect(page.getByRole('table')).toContainText('Verified receipts')
 expect(violations).toEqual([])
 await page.goto('/workspace/reports?report=__proto__');await expect(page.getByRole('heading',{name:'Reporting center',exact:true})).toBeVisible();expect(violations).toEqual([])
})

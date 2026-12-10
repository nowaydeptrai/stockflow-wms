import {expect,test} from '@playwright/test'
import {modules} from '../src/app/navigation.js'

test('container proxy supports browser login, refresh, scoped Secure cookies and logout',async({page,context})=>{
 const violations:string[]=[]
 await page.exposeFunction('containerCspViolation',(value:string)=>violations.push(value))
 await page.addInitScript(()=>document.addEventListener('securitypolicyviolation',event=>void (window as unknown as {containerCspViolation:(v:string)=>void}).containerCspViolation(event.violatedDirective)))
 // These requests traverse Nginx and the disposable API fixture; no route mocks.
 await page.goto('/login')
 await page.getByLabel('Username').fill('container.operator')
 await page.getByLabel('Password',{exact:true}).fill('synthetic-container-password')
 await page.getByRole('button',{name:'Sign in',exact:true}).click()
 await expect(page.getByRole('heading',{name:'Warehouse workspace'})).toBeVisible()
 const cookies=await context.cookies()
 for(const name of ['__Secure-StockFlowRefresh','__Secure-StockFlowCSRF']){
  const cookie=cookies.find(c=>c.name===name)
  expect(cookie).toMatchObject({secure:true,httpOnly:true,sameSite:'Strict',path:'/api/v1/auth/browser'})
 }
 await page.reload()
 await expect(page.getByRole('heading',{name:'Warehouse workspace'})).toBeVisible()
 expect(await page.evaluate(()=>document.cookie)).toBe('')
 expect(await page.evaluate(()=>JSON.stringify([localStorage,sessionStorage]))).not.toContain('phase132-synthetic-memory-access')
 await page.locator('summary').click()
 await page.getByRole('button',{name:'Sign out',exact:true}).click()
 await expect(page.getByRole('heading',{name:'Sign in to StockFlow'})).toBeVisible()
 expect((await context.cookies()).some(c=>c.name==='__Secure-StockFlowRefresh')).toBe(false)
 expect(violations).toEqual([])
})

test('container serves every accepted module directly and after refresh under actual CSP',async({page})=>{
 test.setTimeout(120000)
 const violations:string[]=[]
 await page.exposeFunction('containerCspViolation',(value:string)=>violations.push(value))
 await page.addInitScript(()=>document.addEventListener('securitypolicyviolation',event=>void (window as unknown as {containerCspViolation:(v:string)=>void}).containerCspViolation(event.violatedDirective)))
 const permissions=[...new Set([...modules.map(m=>m.permission),'INVENTORY_COST_READ','PERMISSION_READ','PRODUCT_READ','CATEGORY_READ','UNIT_READ','BATCH_READ','SUPPLIER_READ','CUSTOMER_READ'])]
 const user={id:1,username:'synthetic-route-reader',roles:['ADMIN'],permissions,warehouseScope:{globalAccess:true,warehouseIds:[11]}}
 await page.route('**/api/v1/**',async route=>{
  const path=new URL(route.request().url()).pathname
  const data=path.endsWith('/csrf')?{csrfToken:'a'.repeat(43)}:
   path.endsWith('/refresh')?{user,accessToken:'synthetic-route-token',tokenType:'Bearer',accessTokenExpiresAt:new Date(Date.now()+600000).toISOString()}:
   path.endsWith('/me')?user:
   path.endsWith('/dashboard')?{generatedAt:'2026-12-09T00:00:00Z',inventory:{stockedSkus:2,activeWarehouses:1,availableSkus:2,zeroAvailableSkus:0}}:
   path.endsWith('/operational-audit')?{events:[],nextBeforeId:null}:
   path.endsWith('/roles')?[{id:1,code:'ADMIN',name:'Administrator'}]:
   path.endsWith('/permissions')?[{id:1,code:'USER_READ',name:'Read users'}]:
   path.endsWith('/warehouses')?{content:[{id:11,code:'WH',name:'Synthetic warehouse',status:'ACTIVE'}],totalElements:1}:
   path.includes('/reports/')?{rows:[],nextCursor:null,generatedAt:'2026-12-09T00:00:00Z'}:{content:[],totalElements:0}
  await route.fulfill({json:{success:true,data}})
 })
 for(const viewport of [{width:1440,height:900},{width:375,height:812}]){
  await page.setViewportSize(viewport)
  for(const module of modules){
   const response=await page.goto('/workspace/'+module.id)
   expect(response?.headers()['content-security-policy']).toContain("script-src 'self'")
   if(module.scope==='one')await page.getByLabel('Warehouse scope').selectOption('11')
   await expect(page.locator('main h1')).toHaveCount(1)
   await expect(page.getByRole('alert')).toHaveCount(0)
   await page.reload()
   if(module.scope==='one')await page.getByLabel('Warehouse scope').selectOption('11')
   await expect(page.locator('main h1')).toHaveCount(1)
   expect(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth)).toBe(true)
  }
 }
 expect(violations).toEqual([])
})

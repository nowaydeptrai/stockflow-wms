import {expect,test} from '@playwright/test'
import {readFile} from 'node:fs/promises'
import {createHash} from 'node:crypto'
const passwordFile=process.env.STOCKFLOW_HTTPS_PASSWORD_FILE
if(!passwordFile)throw new Error('Disposable bootstrap password file required')
const digest=(text:string)=>createHash('sha256').update(text).digest('hex')

test('trusted HTTPS real-backend browser authentication, recovery and revocation',async({page,context})=>{
 const password=(await readFile(passwordFile,'utf8')).trim()
 const violations:string[]=[]
 await page.exposeFunction('tlsCspViolation',(value:string)=>violations.push(value))
 await page.addInitScript(()=>document.addEventListener('securitypolicyviolation',event=>void (window as unknown as {tlsCspViolation:(v:string)=>void}).tlsCspViolation(event.violatedDirective)))
 const navigation=await page.goto('/login')
 expect(navigation?.status()).toBe(200)
 const security=await navigation?.securityDetails()
 expect(security?.protocol).toMatch(/^TLS 1\.[23]$/)
 const csrfMissing=await page.evaluate(async()=>{
  const response=await fetch('/api/v1/auth/browser/login',{method:'POST',credentials:'same-origin',headers:{'Content-Type':'application/json'},body:JSON.stringify({username:'tls.verification.admin',password:'not-a-real-credential'})})
  return response.status
 })
 expect(csrfMissing).toBe(403)
 await page.getByLabel('Username').fill('tls.verification.admin')
 await page.getByLabel('Password',{exact:true}).fill(password)
 const admitted=page.waitForResponse(response=>response.url().endsWith('/api/v1/auth/browser/login')&&response.status()===200)
 await page.getByRole('button',{name:'Sign in',exact:true}).click()
 const loginResponse=await admitted
 const session=(await loginResponse.json()).data
 const cookieHeaders=(await loginResponse.headersArray()).filter(header=>header.name.toLowerCase()==='set-cookie')
 expect(cookieHeaders.length>0).toBe(true)
 expect(cookieHeaders.every(header=>!/(?:^|;)\s*Domain=/i.test(header.value))).toBe(true)
 const originalBearer:string=session.accessToken
 expect(typeof originalBearer==='string'&&originalBearer.length>100).toBe(true)
 await expect(page.getByRole('heading',{name:'Warehouse workspace'})).toBeVisible()
 const safeCookies=(await context.cookies()).filter(c=>c.name.startsWith('__Secure-StockFlow')).map(c=>({name:c.name,secure:c.secure,httpOnly:c.httpOnly,sameSite:c.sameSite,path:c.path,domain:c.domain}))
 expect(safeCookies).toHaveLength(2)
 for(const cookie of safeCookies)expect(cookie).toMatchObject({secure:true,httpOnly:true,sameSite:'Strict',path:'/api/v1/auth/browser',domain:'localhost'})
 expect(await page.evaluate(()=>document.cookie)).toBe('')
 const before=digest((await context.cookies()).find(c=>c.name==='__Secure-StockFlowRefresh')?.value??'')
 for(const path of ['/workspace/products','/workspace/users','/workspace/dashboard']){
  await page.goto(path)
  await expect(page.locator('main h1')).toHaveCount(1)
  await expect(page.getByRole('alert')).toHaveCount(0)
 }
 const restored=page.waitForResponse(response=>response.url().endsWith('/api/v1/auth/browser/refresh')&&response.status()===200)
 await page.reload()
 await restored
 await expect(page.locator('main h1')).toHaveCount(1)
 const after=digest((await context.cookies()).find(c=>c.name==='__Secure-StockFlowRefresh')?.value??'')
 expect(before!==after).toBe(true)
 // Successful direct navigation above also restores sessions. Cross-tab restore
 // must serialize rotation through the accepted coordinator.
 const other=await context.newPage()
 await Promise.all([page.reload(),other.goto('/workspace/products')])
 await expect(page.locator('main h1')).toHaveCount(1)
 await expect(other.locator('main h1')).toHaveCount(1)
 const rejected=await page.evaluate(async()=>{
  const response=await fetch('/api/v1/auth/browser/refresh',{method:'POST',credentials:'same-origin',headers:{'X-StockFlow-CSRF':'a'.repeat(43)}})
  return response.status
 })
 expect(rejected).toBe(403)
 const proof=await page.evaluate(async()=>{const response=await fetch('/api/v1/auth/browser/csrf',{credentials:'same-origin'});return (await response.json()).data.csrfToken as string})
 const crossOrigin=await context.request.post('/api/v1/auth/browser/refresh',{headers:{Origin:'https://wrong.invalid','Sec-Fetch-Site':'same-origin','X-StockFlow-CSRF':proof}})
 expect(crossOrigin.status()).toBe(403)
 const timings:number[]=[]
 for(let index=0;index<5;index++){
  const started=performance.now()
  const response=await context.request.get('/api/v1/products?page=0&size=5',{headers:{Authorization:`Bearer ${originalBearer}`}})
  expect(response.status()).toBe(200)
  timings.push(performance.now()-started)
 }
 test.info().annotations.push({type:'authenticated-products-https-ms',description:JSON.stringify(timings)})
 expect(await page.evaluate(()=>JSON.stringify([localStorage,sessionStorage]).includes('eyJ'))).toBe(false)
 await page.locator('summary').click()
 await page.getByRole('button',{name:'Sign out',exact:true}).click()
 await expect(page.getByRole('heading',{name:'Sign in to StockFlow'})).toBeVisible()
 await expect(other).toHaveURL(/\/login$/)
 const revoked=await context.request.get('/api/v1/auth/me',{headers:{Authorization:`Bearer ${originalBearer}`}})
 expect(revoked.status()).toBe(401)
 expect((await context.cookies()).some(c=>c.name==='__Secure-StockFlowRefresh')).toBe(false)
 await page.reload()
 await expect(page.getByRole('heading',{name:'Sign in to StockFlow'})).toBeVisible()
 expect(violations).toEqual([])
})

test('HTTPS anonymous, malformed bearer and CSRF protections remain authoritative',async({page,request})=>{
 expect((await request.get('/api/v1/products')).status()).toBe(401)
 expect((await request.get('/api/v1/auth/me',{headers:{Authorization:'Bearer synthetic-invalid'}})).status()).toBe(401)
 expect((await request.get('/actuator/health')).status()).toBe(404)
 await page.goto('/login')
 const rejection=await page.evaluate(async()=>{
  const response=await fetch('/api/v1/auth/browser/logout',{method:'POST',credentials:'same-origin'})
  return response.status
 })
 expect(rejection).toBe(403)
})

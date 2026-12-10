import {expect,test} from '@playwright/test'
test('administration requires confirmation, hides credentials and clears revoked access',async({page})=>{
 let permissions=['USER_READ','USER_PASSWORD_RESET','USER_UPDATE','ROLE_READ','ROLE_MANAGE','PERMISSION_READ'];let resets=0
 const user=()=>({id:1,username:'operator',roles:['ADMIN'],permissions,warehouseScope:{globalAccess:false,warehouseIds:[]}})
 await page.route('**/api/v1/**',async route=>{
  const path=new URL(route.request().url()).pathname;let data:unknown
  if(path.endsWith('/csrf'))data={csrfToken:'a'.repeat(43)}
  else if(path.endsWith('/refresh'))data={user:user(),accessToken:'mock-memory-token',tokenType:'Bearer',accessTokenExpiresAt:new Date(Date.now()+600000).toISOString()}
  else if(path.endsWith('/me'))data=user()
  else if(path.endsWith('/reset-password')){resets++;await route.fulfill({status:403,json:{success:false}});return}
  else if(path.endsWith('/users/9007199254740993'))data={account:{id:'9007199254740993',username:'target',status:'ACTIVE',lockedUntil:null,passwordHash:'must-never-render'},roles:[],refreshToken:'must-never-render'}
  else if(path.endsWith('/roles/1'))data={role:{id:1,code:'ADMIN',name:'Administrator'},permissions:[{id:1,code:'USER_READ',name:'Read users'}]}
  else if(path.endsWith('/roles'))data=[{id:1,code:'ADMIN',name:'Administrator'}]
  else if(path.endsWith('/permissions'))data=[{id:1,code:'USER_READ',name:'Read users'}]
  else data={content:[],totalElements:0}
  await route.fulfill({contentType:'application/json',body:JSON.stringify({success:true,data}).replace('"id":"9007199254740993"','"id":9007199254740993')})
 })
 await page.goto('/workspace/users?id=9007199254740993')
 await expect(page.getByRole('heading',{name:'Account target',exact:true})).toBeVisible();await expect(page.getByText('must-never-render')).toHaveCount(0)
 await page.getByLabel('New reset password',{exact:true}).fill('Ephemeral-test-credential')
 await page.getByRole('button',{name:'Review password reset'}).click();expect(resets).toBe(0)
 await expect(page.getByRole('dialog')).not.toContainText('Ephemeral-test-credential')
 await page.getByRole('button',{name:'Cancel',exact:true}).click();expect(resets).toBe(0)
 await expect(page.getByLabel('New reset password',{exact:true})).toHaveValue('')
 await page.getByLabel('New reset password',{exact:true}).fill('Ephemeral-test-credential');await page.getByRole('button',{name:'Review password reset'}).click();await page.getByRole('button',{name:'Confirm administrative change'}).click()
 await expect(page.getByText(/Authority was denied/)).toBeVisible();expect(resets).toBe(1)
 await page.goto('/workspace/roles?id=1');await expect(page.getByText(/ADMIN permissions and roles held/)).toBeVisible();await expect(page.getByRole('button',{name:'Save role permissions'})).toHaveCount(0)
 permissions=[];await page.evaluate(()=>window.dispatchEvent(new Event('focus')));await expect(page.getByRole('heading',{name:'Access denied'})).toBeVisible();await expect(page.getByText('Read users',{exact:true})).toHaveCount(0)
 await page.goto('/workspace/users');await expect(page.getByRole('heading',{name:'Access denied'})).toBeVisible()
 permissions=['PERMISSION_READ'];await page.goto('/workspace/roles');await page.getByText('Permission registry',{exact:true}).first().click();await expect(page.getByRole('heading',{name:'Permission registry',exact:true})).toBeVisible();await expect(page.getByRole('link',{name:/Inspect role/})).toHaveCount(0)
 expect(await page.evaluate(()=>Object.values(localStorage).some(v=>v.includes('Ephemeral-test-credential')))).toBe(false)
})

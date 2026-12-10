import {expect,test} from '@playwright/test'

test('isolated administration fourteen endpoints live revocation and session invalidation',async({page,request})=>{
 test.skip(process.env.STOCKFLOW_CATALOG_ISOLATED!=='1'||process.env.STOCKFLOW_DEV_API_PORT!=='18083','Disposable V42 required')
 test.setTimeout(120000)
 const secret=process.env.APP_ADMIN_PASSWORD!;const changedSecret=secret+'Z';const sessions:string[]=[]
 async function call(path:string,token:string,method='GET',data?:unknown,status=200){const response=await request.fetch('/api/v1'+path,{method,headers:{Authorization:'Bearer '+token},...(data===undefined?{}:{data})});if(response.status()!==status)throw new Error(`Administration probe ${method} ${path}: ${response.status()} expected ${status}`);return response}
 async function login(username:string,credential=secret){const response=await request.post('/api/v1/auth/login',{data:{username,password:credential}});if(!response.ok())throw new Error('Disposable login failed');const data=(await response.json()).data;sessions.push(data.accessToken);return data}
 async function confirm(){await page.getByRole('button',{name:'Confirm administrative change',exact:true}).click();await expect(page.getByRole('dialog')).toHaveCount(0);await expect(page.getByText('Administrative change confirmed. Authoritative details refreshed.',{exact:true})).toBeVisible()}
 async function secretField(name:string,value:string){await page.locator('[name='+name+']').waitFor();await page.evaluate(({name,value})=>{const input=document.querySelector<HTMLInputElement>('[name='+name+']');if(!input)throw new Error('Credential input unavailable');input.value=value},{name,value})}
 const root=await login(process.env.APP_ADMIN_USERNAME!)
 const roleList=(await(await call('/roles',root.accessToken)).json()).data as {id:number;code:string}[]
 const admin=roleList.find(r=>r.code==='ADMIN')!;const viewer=roleList.find(r=>r.code==='VIEWER')!
 const permissionList=(await(await call('/permissions',root.accessToken)).json()).data as {id:number;code:string}[]
 const me=(await(await call('/auth/me',root.accessToken)).json()).data
 const roleURL='/workspace/roles?id='+viewer.id

 await page.goto('/login');await page.getByLabel('Username',{exact:true}).fill(process.env.APP_ADMIN_USERNAME!);await secretField('password',secret);await page.getByRole('button',{name:'Sign in',exact:true}).click();await expect(page.getByRole('heading',{name:'Warehouse workspace'})).toBeVisible()
 try{
  await call('/users/'+me.id+'/status',root.accessToken,'PATCH',{status:'INACTIVE'},409)
  await call('/users/'+me.id+'/roles',root.accessToken,'PUT',{roleIds:[]},409)
  await call('/roles/'+admin.id+'/permissions',root.accessToken,'PUT',{permissionIds:[]},409)
  await call('/users/'+me.id+'/warehouses',root.accessToken,'PUT',{warehouseIds:[9001]},403)
  await call('/users/'+me.id+'/reset-password',root.accessToken,'POST',{newPassword:changedSecret},403)
  await call('/roles/'+viewer.id+'/permissions',root.accessToken,'PUT',{permissionIds:[permissionList.find(p=>p.code==='WAREHOUSE_ACCESS_GLOBAL')!.id]},403)
  await page.goto('/workspace/users');await page.locator('summary').filter({hasText:/^Create account$/}).click();await page.getByLabel('New username',{exact:true}).fill('admin-subject');await secretField('password',secret);await page.getByRole('button',{name:'Review account creation'}).click();if(await page.getByRole('dialog').evaluate((el,value)=>el.textContent?.includes(value),secret))throw new Error('Credential in confirmation');await confirm()
  const found=(await(await call('/users?search=admin-subject&status=ACTIVE&page=0&size=1',root.accessToken)).json()).data;const subjectId=found.content[0].id
  await page.getByLabel('Search username',{exact:true}).fill('admin-subject');await page.getByRole('button',{name:'Filter accounts'}).click();await page.getByRole('link',{name:'Open account admin-subject',exact:true}).click()
  await page.getByLabel('Username',{exact:true}).fill('admin-subject-renamed');await page.getByRole('button',{name:'Review username change'}).click();await confirm();await expect(page.getByRole('heading',{name:'Account admin-subject-renamed',exact:true})).toBeVisible()
  await page.getByRole('checkbox',{name:/^VIEWER\b/}).check();await page.getByRole('button',{name:'Save assigned roles'}).click();await confirm()
  await page.getByLabel('Find assignment warehouse',{exact:true}).fill('FIX-WH');await page.getByLabel('Assignment warehouse',{exact:true}).selectOption('9001');await page.getByRole('button',{name:'Add warehouse',exact:true}).click();await page.getByRole('button',{name:'Save warehouse assignments'}).click();await confirm()
  const initialAssignments=(await(await call('/users/'+subjectId+'/warehouses',root.accessToken)).json()).data
  if(initialAssignments[0]?.warehouseId!==9001)throw new Error('Assignment replacement failed')
  const subject=await login('admin-subject-renamed')
  await call('/users',subject.accessToken,'GET',undefined,403);await call('/warehouses/9001',subject.accessToken)
  await page.goto(roleURL);await expect(page.getByRole('heading',{name:'Role VIEWER',exact:true})).toBeVisible()
  await page.getByRole('searchbox',{name:'Find permissions'}).fill('USER_READ');await page.getByRole('checkbox',{name:/^USER_READ\b/}).check();await page.getByRole('button',{name:'Save role permissions'}).click();await confirm();await call('/users',subject.accessToken)
  await page.getByRole('searchbox',{name:'Find permissions'}).fill('USER_READ');await page.getByRole('checkbox',{name:/^USER_READ\b/}).uncheck();await page.getByRole('button',{name:'Save role permissions'}).click();await confirm();await call('/users',subject.accessToken,'GET',undefined,403)
  await page.goto('/workspace/users?id='+subjectId);await expect(page.getByRole('heading',{name:'Account admin-subject-renamed',exact:true})).toBeVisible()
  await page.getByRole('checkbox',{name:/^VIEWER\b/}).uncheck();await page.getByRole('button',{name:'Save assigned roles'}).click();await confirm();await call('/warehouses/9001',subject.accessToken,'GET',undefined,403)
  await page.getByRole('checkbox',{name:/^VIEWER\b/}).check();await page.getByRole('button',{name:'Save assigned roles'}).click();await confirm();await call('/warehouses/9001',subject.accessToken)
  await page.getByRole('button',{name:'Remove warehouse 9001',exact:true}).click();await page.getByRole('button',{name:'Save warehouse assignments'}).click();await confirm();await call('/warehouses/9001',subject.accessToken,'GET',undefined,404)
  await page.getByLabel('Find assignment warehouse',{exact:true}).fill('FIX-WH');await page.getByLabel('Assignment warehouse',{exact:true}).selectOption('9001');await page.getByRole('button',{name:'Add warehouse',exact:true}).click();await page.getByRole('button',{name:'Save warehouse assignments'}).click();await confirm();await call('/warehouses/9001',subject.accessToken)
  const retained=(await(await call('/warehouses',root.accessToken,'POST',{code:'ADMIN-RETAINED',name:'Retained inactive assignment'},201)).json()).data
  const withRetained=(await(await call('/users/'+subjectId+'/warehouses',root.accessToken,'PUT',{warehouseIds:[9001,retained.id]})).json()).data
  const originalAssignment=withRetained.find((a:{warehouseId:number})=>a.warehouseId===retained.id)
  await call('/warehouses/'+retained.id+'/status',root.accessToken,'PATCH',{status:'INACTIVE',version:retained.version})
  const retainedScope=(await(await call('/auth/me',subject.accessToken)).json()).data.warehouseScope.warehouseIds as number[]
  if(retainedScope.includes(retained.id))throw new Error('Inactive warehouse retained operational scope')
  await page.reload();await page.getByRole('button',{name:'Save warehouse assignments'}).waitFor();await page.getByRole('button',{name:'Save warehouse assignments'}).click();await confirm()
  const unchanged=(await(await call('/users/'+subjectId+'/warehouses',root.accessToken)).json()).data.find((a:{warehouseId:number})=>a.warehouseId===retained.id)
  if(unchanged?.assignedAt!==originalAssignment.assignedAt)throw new Error('Retained inactive assignment evidence changed')
  await page.getByRole('button',{name:'Remove warehouse '+retained.id,exact:true}).click();await page.getByRole('button',{name:'Save warehouse assignments'}).click();await confirm()
  await call('/users/'+subjectId+'/warehouses',root.accessToken,'PUT',{warehouseIds:[9001,retained.id]},404)
  await page.getByRole('button',{name:'Unlock account',exact:true}).click();await confirm()
  await secretField('newPassword',changedSecret);await page.getByRole('button',{name:'Review password reset'}).click();await confirm();await call('/auth/me',subject.accessToken,'GET',undefined,401)
  const refresh=await request.post('/api/v1/auth/refresh',{data:{refreshToken:subject.refreshToken}});if(refresh.status()!==401)throw new Error('Reset failed to invalidate refresh family')
  const oldLogin=await request.post('/api/v1/auth/login',{data:{username:'admin-subject-renamed',password:secret}});if(oldLogin.status()!==401)throw new Error('Old credential survived reset')
  const fresh=await login('admin-subject-renamed',changedSecret)
  await page.getByRole('button',{name:'Deactivate account',exact:true}).click();await confirm();await call('/auth/me',fresh.accessToken,'GET',undefined,401)
  await page.getByRole('button',{name:'Activate account',exact:true}).click();await confirm()
  const final=await login('admin-subject-renamed',changedSecret);await call('/users/'+subjectId,final.accessToken,'GET',undefined,403)
  await call('/users/'+subjectId+'/unlock',final.accessToken,'POST',undefined,403)
  await page.goto('/workspace/roles?id='+admin.id);await expect(page.getByText(/ADMIN permissions and roles held/)).toBeVisible();await expect(page.getByRole('button',{name:'Save role permissions'})).toHaveCount(0)
  const detail=(await(await call('/users/'+subjectId,root.accessToken)).json()).data
  if(JSON.stringify(detail).match(/password|refreshToken|securityVersion/i))throw new Error('Administrative DTO exposed credentials')
  await page.goto('/workspace/users?id='+me.id);await expect(page.getByText(/Self role\/warehouse changes/)).toBeVisible();await expect(page.getByRole('button',{name:'Save assigned roles'})).toBeDisabled()
 }finally{
  for(const token of sessions){const logout=await request.post('/api/v1/auth/logout',{headers:{Authorization:'Bearer '+token}});expect([200,401].includes(logout.status()),'Verification logout').toBe(true);await call('/auth/me',token,'GET',undefined,401)}
  const revoked=await page.evaluate(async()=>{const csrf=await fetch('/api/v1/auth/browser/csrf').then(r=>r.json());return(await fetch('/api/v1/auth/browser/logout',{method:'POST',headers:{'X-StockFlow-CSRF':csrf.data.csrfToken}})).ok});expect(revoked,'Browser verification logout').toBe(true)
 }
})

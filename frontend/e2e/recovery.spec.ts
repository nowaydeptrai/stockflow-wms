import {expect,test,chromium,type BrowserContext} from '@playwright/test'
import {mkdtemp,rm} from 'node:fs/promises'
import {resolve,sep} from 'node:path'
const all=['WAREHOUSE_READ','UNIT_READ','PRODUCT_READ','INVENTORY_READ','INVENTORY_RESERVE','SALES_ORDER_READ','GOODS_RECEIPT_READ','GOODS_RECEIPT_COMPLETE','GOODS_ISSUE_READ','GOODS_ISSUE_COMPLETE','STOCK_TRANSFER_READ','STOCK_TRANSFER_COMPLETE','STOCK_ADJUSTMENT_READ','STOCK_ADJUSTMENT_COMPLETE']
function fixture(){let status='CONFIRMED',version=2,account=1,grants=all;const posts:{key:string|null;version:string}[]=[];let hold:(()=>void)|null=null;let wait=false
 return {posts,advanceVersion:()=>{version=3},setAccount:(id:number)=>{account=id},setGrants:(p:string[])=>{grants=p},pause:()=>{wait=true},release:()=>hold?.(),install:async(context:BrowserContext)=>context.route('**/api/v1/**',async route=>{
  const path=new URL(route.request().url()).pathname;const user={id:account,username:'recovery-operator',roles:['ADMIN'],permissions:grants,warehouseScope:{globalAccess:true,warehouseIds:[11]}};let data:unknown
  if(path.endsWith('/csrf'))data={csrfToken:'a'.repeat(43)}
  else if(path.endsWith('/refresh'))data={user,accessToken:'synthetic-memory-token',tokenType:'Bearer',accessTokenExpiresAt:new Date(Date.now()+600000).toISOString()}
  else if(path.endsWith('/me'))data=user
  else if(path.endsWith('/warehouses'))data={content:[{id:11,code:'WH-01',name:'Recovery warehouse',status:'ACTIVE'}],totalElements:1}
  else if(path.endsWith('/post')){const payload=route.request().postDataJSON();posts.push({key:route.request().headers()['idempotency-key'],version:String(payload.version)});status='COMPLETED';version=3;if(posts.length===1){await route.abort('failed');return}if(wait)await new Promise<void>(r=>{hold=r});data={operationId:posts[0].key,status:'COMPLETED',receiptStatus:'COMPLETED',goodsIssueStatus:'COMPLETED'}}
  else if(path.endsWith('/reconciliation'))data={status:'VERIFIED',movements:[],nextAfterId:null}
  else {const header={id:55,code:'DOC-0055',version,status,warehouseId:11,sourceWarehouseId:11,destinationWarehouseId:11,trustedClaims:true,salesOrderId:99,purchaseOrderId:99};data={receipt:header,issue:header,document:header,lines:[],packagingReviewRequired:[]}}
  await route.fulfill({json:{success:true,data}})
 })}
}
for(const kind of ['goods-receipts','goods-issues','stock-transfers','stock-adjustments'])test(`durable ${kind} exact replay after reload`,async({page,context})=>{
 const server=fixture();await server.install(context);page.on('dialog',dialog=>void dialog.accept())
 await page.goto('/workspace/'+kind+'?id=55');await page.getByLabel('Warehouse scope').selectOption('11');const button=page.getByRole('region',{name:'Posting and recovery'})
 await button.getByRole('button').first().click();await page.getByRole('dialog').getByRole('button',{name:'Confirm',exact:true}).click();await expect(page.getByRole('alert')).toContainText('Posting is unconfirmed')
 expect(server.posts).toHaveLength(1);await page.reload();await page.getByLabel('Warehouse scope').selectOption('11');await expect(page.getByRole('button',{name:'Recover exact posting result',exact:true})).toBeVisible();expect(server.posts).toHaveLength(1)
 await page.getByRole('button',{name:'Recover exact posting result',exact:true}).click();await page.getByRole('dialog').getByRole('button',{name:'Confirm',exact:true}).click();await expect(page.getByRole('heading',{name:'Authoritative posting result',exact:true})).toBeVisible()
 expect(server.posts).toHaveLength(2);expect(server.posts[1]).toEqual(server.posts[0]);expect(server.posts[0].version).toBe('2')
 expect(await page.evaluate(()=>Object.keys(localStorage).filter(k=>k.startsWith('stockflow.posting.')))).toEqual([])
})
test('posting survives forced closure and browser restart, isolates accounts, revocation and cross-tab attempts',async({browserName},testInfo)=>{
 expect(browserName).toBe('chromium');test.setTimeout(90000);const profile=await mkdtemp(testInfo.outputPath('profile-'));const origin=`https://localhost:${process.env.STOCKFLOW_E2E_PORT??5173}`;const server=fixture();let context:BrowserContext|undefined
 async function start(){const c=await chromium.launchPersistentContext(profile,{channel:'msedge',headless:true,ignoreHTTPSErrors:true});await server.install(c);return c}
 try{
  context=await start();let page=context.pages()[0];page.on('dialog',d=>void d.accept());await page.goto(origin+'/workspace/goods-receipts?id=55');await page.getByLabel('Warehouse scope').selectOption('11');await page.getByRole('button',{name:'Post receipt',exact:true}).click();await page.getByRole('dialog').getByRole('button',{name:'Confirm',exact:true}).click();await expect(page.getByRole('alert')).toContainText('Posting is unconfirmed')
  const uuid=server.posts[0].key!;await page.close({runBeforeUnload:false});await context.close();context=await start();page=context.pages()[0];await page.goto(origin+'/workspace/goods-receipts?id=55');await page.getByLabel('Warehouse scope').selectOption('11');await expect(page.getByRole('button',{name:'Recover exact posting result'})).toBeVisible();expect(server.posts).toHaveLength(1)
  server.setAccount(2);await page.evaluate(()=>window.dispatchEvent(new Event('focus')));await expect(page.getByRole('button',{name:'Recover exact posting result'})).toHaveCount(0);await expect(page.getByText(uuid,{exact:false})).toHaveCount(0)
  server.setAccount(1);await page.evaluate(()=>window.dispatchEvent(new Event('focus')));await page.getByLabel('Warehouse scope').selectOption('11');await expect(page.getByRole('button',{name:'Recover exact posting result'})).toBeVisible()
  server.setGrants([]);await page.evaluate(()=>window.dispatchEvent(new Event('focus')));await expect(page.getByRole('heading',{name:'Access denied'})).toBeVisible();await expect(page.getByText(uuid,{exact:false})).toHaveCount(0)
  server.setGrants(all);await page.evaluate(()=>window.dispatchEvent(new Event('focus')));await page.getByLabel('Warehouse scope').selectOption('11');await expect(page.getByRole('button',{name:'Recover exact posting result'})).toBeVisible()
  const other=await context.newPage();await other.goto(origin+'/workspace/goods-receipts?id=55');await other.getByLabel('Warehouse scope').selectOption('11');await expect(other.getByRole('button',{name:'Recover exact posting result'})).toBeVisible()
  server.pause();await page.getByRole('button',{name:'Recover exact posting result'}).click();await page.getByRole('dialog').getByRole('button',{name:'Confirm',exact:true}).click();await expect.poll(()=>server.posts.length).toBe(2)
  await other.getByRole('button',{name:'Recover exact posting result'}).click();await other.getByRole('dialog').getByRole('button',{name:'Confirm',exact:true}).click();await expect(other.getByRole('alert')).toContainText('Another tab');expect(server.posts).toHaveLength(2)
  server.release();await expect(page.getByRole('heading',{name:'Authoritative posting result'})).toBeVisible();expect(server.posts[1]).toEqual(server.posts[0])
 }finally{server.release();await context?.close();const target=resolve(profile),root=resolve('test-results')+sep;expect(target.startsWith(root),'Disposable profile stays in test-results').toBe(true);await rm(target,{recursive:true,force:true,maxRetries:5,retryDelay:100})}
})

test('stale displayed posting terms require reload before allocating a new UUID',async({page,context})=>{
 const server=fixture();await server.install(context);await page.goto('/workspace/goods-receipts?id=55');await page.getByLabel('Warehouse scope').selectOption('11');await page.getByRole('button',{name:'Post receipt',exact:true}).click();server.advanceVersion();await page.getByRole('dialog').getByRole('button',{name:'Confirm',exact:true}).click();await expect(page.getByRole('alert')).toContainText('Document version changed');expect(server.posts).toHaveLength(0);expect(await page.evaluate(()=>Object.keys(localStorage).filter(k=>k.startsWith('stockflow.posting.')))).toEqual([])
})
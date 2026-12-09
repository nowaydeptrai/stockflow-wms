import {chromium} from '@playwright/test'
import {spawn} from 'node:child_process'
import {readFile,readdir,stat,writeFile,mkdir} from 'node:fs/promises'
import {gzipSync} from 'node:zlib'
import {performance} from 'node:perf_hooks'
const tag=process.argv[2];if(!['before','after'].includes(tag))throw new Error('Specify before/after')
const origin='https://localhost:5177',out='../backend/logs/'+(process.env.STOCKFLOW_ACCEPTANCE_PHASE==='1212'?'phase1212':'phase1211');await mkdir(out,{recursive:true})
const child=spawn(process.execPath,['node_modules/vite/bin/vite.js','preview','--host','localhost','--port','5177'],{stdio:'ignore',windowsHide:true})
const browser=await chromium.launch({channel:'msedge',headless:true})
const grants=['REPORT_READ','INVENTORY_READ','INVENTORY_COST_READ','WAREHOUSE_READ','WAREHOUSE_MANAGE','LOCATION_READ','PRODUCT_READ','CATEGORY_READ','UNIT_READ','SUPPLIER_READ','CUSTOMER_READ','BATCH_READ','PURCHASE_ORDER_READ','GOODS_RECEIPT_READ','SALES_ORDER_READ','GOODS_ISSUE_READ','STOCK_TRANSFER_READ','STOCK_ADJUSTMENT_READ','STOCKTAKING_READ','AUDIT_READ','USER_READ','USER_CREATE','ROLE_READ','ROLE_MANAGE','PERMISSION_READ']
const identity={id:1,username:'preview.operator',roles:['ADMIN'],permissions:grants,warehouseScope:{globalAccess:true,warehouseIds:[11]}}
async function mock(page,authenticated=true){await page.route('**/api/v1/**',async route=>{const path=new URL(route.request().url()).pathname;await new Promise(r=>setTimeout(r,100));let data
 if(path.endsWith('/csrf'))data={csrfToken:'a'.repeat(43)}
 else if(path.endsWith('/refresh')){if(!authenticated){await route.fulfill({status:401,json:{success:false}});return}data={user:identity,accessToken:'synthetic-performance-token',tokenType:'Bearer',accessTokenExpiresAt:new Date(Date.now()+600000).toISOString()}}
 else if(path.endsWith('/me'))data=identity
 else if(path.endsWith('/dashboard'))data={generatedAt:'2026-12-09T00:00:00Z',inventory:{activeWarehouses:1,stockedSkus:2,availableSkus:2,zeroAvailableSkus:0},purchasing:{open:0,pendingApproval:0,completed:0,cancelled:0,partial:{value:0,evidence:'VERIFIED'}},sales:{open:0,pendingApproval:0,completed:0,cancelled:0,partial:{value:0,evidence:'VERIFIED'}}}
 else if(path.endsWith('/warehouses'))data={content:[{id:11,code:'WH-01',name:'North distribution center',status:'ACTIVE',version:0}],totalElements:1}
 else if(path.endsWith('/roles'))data=[{id:1,code:'ADMIN',name:'Administrator'}]
 else if(path.endsWith('/permissions'))data=[]
 else if(path.includes('/reports/'))data={rows:[],nextCursor:null,generatedAt:'2026-12-09T00:00:00Z'}
 else data={content:[],totalElements:0,rows:[],nextCursor:null}
 await route.fulfill({json:{success:true,data}})
})}
const samples=[],screenshots=[]
try{
 for(let attempt=0;attempt<50;attempt++){const c=await browser.newContext({ignoreHTTPSErrors:true});try{await(await c.newPage()).goto(origin,{timeout:1000});await c.close();break}catch{await c.close();await new Promise(r=>setTimeout(r,100))}}
 for(const route of ['/login','/workspace/dashboard'])for(let run=0;run<5;run++){
  const context=await browser.newContext({ignoreHTTPSErrors:true,viewport:{width:1440,height:900}}),page=await context.newPage();await mock(page,route!=='/login')
  const cdp=await context.newCDPSession(page);await cdp.send('Network.enable');await cdp.send('Network.setCacheDisabled',{cacheDisabled:true});await cdp.send('Network.emulateNetworkConditions',{offline:false,latency:40,downloadThroughput:1250000,uploadThroughput:1250000});await cdp.send('Emulation.setCPUThrottlingRate',{rate:4})
  const start=performance.now();await page.goto(origin+route);await page.getByRole('heading',{name:route==='/login'?'Sign in to StockFlow':'Warehouse dashboard',exact:true}).waitFor();if(route!=='/login')await page.getByText('Stocked SKUs',{exact:true}).waitFor()
  const renderedMs=performance.now()-start,timing=await page.evaluate(()=>({navigation:performance.getEntriesByType('navigation')[0].toJSON(),scripts:performance.getEntriesByType('resource').filter(r=>r.name.includes('/assets/')&&r.name.endsWith('.js')).map(r=>r.toJSON())}))
  samples.push({route,run,renderedMs,...timing});await context.close()
 }
 const context=await browser.newContext({ignoreHTTPSErrors:true}),page=await context.newPage();await mock(page)
 for(const [name,width,height] of [['desktop',1440,900],['laptop',1280,800],['tablet',768,1024],['mobile',375,812]]){await page.setViewportSize({width,height});await page.goto(origin+'/workspace/dashboard');await page.getByText('Stocked SKUs',{exact:true}).waitFor();const overflow=await page.evaluate(()=>document.documentElement.scrollWidth>innerWidth),path=`${out}/${tag}-${name}-dashboard.png`;await page.screenshot({path,fullPage:true});screenshots.push({name,width,height,overflow,path})}await context.close()
 const files=[];async function walk(dir){for(const name of await readdir(dir)){const path=dir+'/'+name,s=await stat(path);if(s.isDirectory())await walk(path);else{const b=await readFile(path);files.push({path,bytes:b.length,gzipBytes:gzipSync(b).length})}}}await walk('dist')
 const record={tag,conditions:{browser:'installed Edge headless',runs:5,cache:'disabled, new context each sample',cpuSlowdown:4,networkLatencyMs:40,downloadBytesPerSecond:1250000,mockedApiDelayMs:100,backend:'synthetic deterministic responses; not a backend benchmark'},files,totalBytes:files.reduce((n,f)=>n+f.bytes,0),totalGzipBytes:files.reduce((n,f)=>n+f.gzipBytes,0),samples,screenshots}
 await writeFile(`${out}/${tag}-performance.json`,JSON.stringify(record,null,2));console.log(JSON.stringify({tag,totalBytes:record.totalBytes,samples:samples.map(s=>({route:s.route,renderedMs:Math.round(s.renderedMs)})),screenshots:screenshots.map(s=>({name:s.name,overflow:s.overflow}))}))
}finally{await browser.close();child.kill()}

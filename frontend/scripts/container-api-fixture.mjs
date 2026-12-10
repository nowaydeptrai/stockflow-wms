// Disposable protocol fixture only; never used in the production image.
// HTTP loopback fixture origin is intentional. Real backend HTTPS rules remain unchanged.
import {createServer} from 'node:http'
const origin=process.env.FIXTURE_ORIGIN
if(!/^http:\/\/localhost:[0-9]+$/.test(origin??''))throw new Error('Loopback fixture origin required')
const csrf='a'.repeat(43),refresh='b'.repeat(43),access='phase132-synthetic-memory-access'
let active=false,drops=0
const user={id:42,username:'container.operator',roles:['VIEWER'],permissions:['WAREHOUSE_READ'],warehouseScope:{globalAccess:false,warehouseIds:[11]}}
const session=()=>({user,accessToken:access,tokenType:'Bearer',accessTokenExpiresAt:new Date(Date.now()+600000).toISOString()})
const cookie=(name,value,age=600)=>`__Secure-StockFlow${name}=${value}; Path=/api/v1/auth/browser; Secure; HttpOnly; SameSite=Strict; Max-Age=${age}`
createServer(async(req,res)=>{
 res.setHeader('Content-Type','application/json');res.setHeader('Cache-Control','no-store')
 const path=new URL(req.url,'http://fixture.invalid').pathname
 const send=(status,data)=>{res.statusCode=status;res.end(JSON.stringify({success:status===200,data}))}
 if(path==='/api/v1/probe'||path==='/api/v1/auth/browser/probe'){res.end(JSON.stringify({origin:req.headers.origin??null,authorizationPreserved:req.headers.authorization==='Bearer synthetic-proxy-proof',csrfPreserved:req.headers['x-stockflow-csrf']==='synthetic-csrf-proof',cookiePreserved:req.headers.cookie==='synthetic=proof',forwardedAbsent:!Object.keys(req.headers).some(k=>k==='forwarded'||k.startsWith('x-forwarded-')),uri:req.url}));return}
 if(path==='/api/v1/drop'){drops++;res.destroy();return}
 if(path==='/api/v1/drops'){res.end(JSON.stringify({drops}));return}
 if(path==='/api/v1/failure'){send(503,null);return}
 if(path==='/api/v1/auth/browser/csrf'){
  if(req.headers['sec-fetch-site']!=='same-origin'||req.headers.origin&&req.headers.origin!==origin){send(403,null);return}
  res.setHeader('Set-Cookie',cookie('CSRF',csrf));send(200,{csrfToken:csrf});return
 }
 if(path.startsWith('/api/v1/auth/browser/')){
  if(req.headers.origin!==origin||req.headers['sec-fetch-site']!=='same-origin'||req.headers['x-stockflow-csrf']!==csrf||!req.headers.cookie?.includes(`__Secure-StockFlowCSRF=${csrf}`)){send(403,null);return}
  if(path.endsWith('/login')){active=true;res.setHeader('Set-Cookie',cookie('Refresh',refresh));send(200,session());return}
  if(path.endsWith('/refresh')){if(!active||!req.headers.cookie?.includes(`__Secure-StockFlowRefresh=${refresh}`)){send(401,null);return}res.setHeader('Set-Cookie',cookie('Refresh',refresh));send(200,session());return}
  if(path.endsWith('/logout')){active=false;res.setHeader('Set-Cookie',[cookie('Refresh','',0),cookie('CSRF','',0)]);send(200,null);return}
 }
 if(path==='/api/v1/auth/me'){send(active&&req.headers.authorization===`Bearer ${access}`?200:401,user);return}
 if(path==='/api/v1/warehouses'){send(200,{content:[{id:11,code:'WH',name:'Synthetic warehouse',status:'ACTIVE'}],totalElements:1});return}
 send(404,null)
}).listen(8080,'0.0.0.0')

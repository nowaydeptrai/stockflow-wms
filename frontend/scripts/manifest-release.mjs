import {readdir,readFile,writeFile,mkdir} from 'node:fs/promises'
import {createHash} from 'node:crypto'
const root=new URL('../../',import.meta.url),out=new URL('backend/logs/phase1212/release/',root)
await mkdir(out,{recursive:true})
async function hash(path){const bytes=await readFile(new URL(path,root));return {path,bytes:bytes.length,sha256:createHash('sha256').update(bytes).digest('hex')}}
async function tree(path){const rows=[];for(const entry of await readdir(new URL(path,root),{withFileTypes:true})){const child=path+entry.name;if(entry.isDirectory())rows.push(...await tree(child+'/'));else rows.push(await hash(child))}return rows.sort((a,b)=>a.path.localeCompare(b.path))}
const artifacts=[await hash('backend/logs/phase1212/release/stockflow-frontend-v0.12.0-rc.1.zip'),await hash('frontend/package-lock.json'),await hash('backend/logs/task12-security-regression.log')]
const dist=await tree('frontend/dist/'),source=await tree('frontend/src/'),configuration=[]
for(const name of ['package.json','package-lock.json','vite.config.ts','index.html','nginx.conf','Dockerfile','tsconfig.json','tsconfig.app.json','tsconfig.node.json'])configuration.push(await hash('frontend/'+name))
const record={version:'0.12.0-rc.1',published:false,node:process.version,artifacts,dist,source,configuration,note:'Exact local candidate. Archive includes dist only; no credentials, environment, logs, task briefs or backend executable. ZIP timestamps may differ when repackaged.'}
await writeFile(new URL('checksums.json',out),JSON.stringify(record,null,2))
await writeFile(new URL('SHA256SUMS.txt',out),[...artifacts,...dist].map(f=>f.sha256+'  '+f.path).join('\n')+'\n')
console.log(JSON.stringify({version:record.version,distFiles:dist.length,artifacts}))

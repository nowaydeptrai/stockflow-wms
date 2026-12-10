import {useState,type FormEvent} from 'react'
import {Link} from 'react-router'
import {useAuth} from '../auth/auth-context'
import {useWarehouseScope} from '../../app/warehouse-scope'
import {useCatalogRead} from '../catalog/read'
import {query} from '../catalog/contracts'
import {rows,text} from '../purchasing/contracts'
import {ReadFeedback} from '../catalog/ReadFeedback'
import {Button,Card,EmptyState,Input,PageHeader,Select,Unauthorized} from '../../shared/ui/controls'
import {auditFacts,entityRoutes} from './contracts'
import {BusinessValue} from '../../shared/ui/BusinessValue'
import {EntityReference} from '../catalog/EntityReference'
import {heading} from '../inventory/contracts'
import {Status} from '../../shared/ui/controls'
import {Lookup} from '../catalog/Lookup'
export function AuditPage(){
 const {state}=useAuth();const scope=useWarehouseScope()
 if(state.status!=='authenticated'||!state.user.permissions.includes('AUDIT_READ'))return <Unauthorized/>
 return <AuditWorkspace key={JSON.stringify(state.user)+scope.selection}/>
}
function AuditWorkspace(){
 const scope=useWarehouseScope();const [filters,setFilters]=useState<Record<string,string>>({warehouseId:scope.selection==='all'?'':scope.selection})
 const [entityType,setEntityType]=useState('')
 const entityPath=entityType==='LOCATION'?(scope.selection&&scope.selection!=='all'?`/warehouses/${scope.selection}/locations` as const:null):Object.hasOwn(entityRoutes,entityType)&&entityType!=='STOCKTAKING_SESSION'?`/${entityRoutes[entityType]}` as `/${string}`:null
 const sourceGrant:Record<string,string>={PURCHASE_ORDER:'PURCHASE_ORDER_READ',GOODS_RECEIPT:'GOODS_RECEIPT_READ',SALES_ORDER:'SALES_ORDER_READ',GOODS_ISSUE:'GOODS_ISSUE_READ',STOCK_TRANSFER:'STOCK_TRANSFER_READ',STOCK_ADJUSTMENT:'STOCK_ADJUSTMENT_READ',WAREHOUSE:'WAREHOUSE_READ',LOCATION:'LOCATION_READ'}
 const [cursor,setCursor]=useState('');const [history,setHistory]=useState<string[]>([]);const result=useCatalogRead(query('/operational-audit',{...filters,beforeId:cursor,limit:20}),0,auditFacts)
 function filter(event:FormEvent<HTMLFormElement>){event.preventDefault();setFilters(Object.fromEntries([...new FormData(event.currentTarget)].map(([key,value])=>[key,String(value)])));setCursor('');setHistory([])}
 return <><PageHeader title="Operational audit"/><Card><p>Trusted business metadata only. Audit events are read-only.</p><form className="catalog-filters" onSubmit={filter}>
  <details className="advanced-filters"><summary>Actor filter</summary><div className="catalog-filters"><Lookup name="actorId" label="Actor ID" path="/users" grant="USER_READ" optional/></div></details>
  <label>Entity type<Select name="entityType" aria-label="Entity type" value={entityType} onChange={e=>setEntityType(e.target.value)}><option value="">All authorized entities</option>{Object.keys(entityRoutes).map(v=><option key={v}>{v}</option>)}</Select></label>
  <Lookup key={entityType+scope.selection} name="entityId" label="Entity ID" path={entityPath} grant={sourceGrant[entityType]??'AUDIT_READ'} searchKey={['WAREHOUSE','LOCATION'].includes(entityType)?'search':'code'} optional/>
  <label>Exact action<Input name="action" placeholder="STOCKTAKING_REVIEWED"/></label>
  <label>Audit warehouse<Select aria-label="Audit warehouse" name="warehouseId" defaultValue={scope.selection==='all'?'':scope.selection}><option value="">All authorized warehouses</option>{scope.options.map(w=><option key={w.id} value={w.id}>{w.code} · {w.name}</option>)}</Select></label>
  <label>From timestamp (inclusive)<Input name="from" placeholder="2026-12-09T00:00:00+07:00"/></label><label>To timestamp (exclusive)<Input name="to" placeholder="2026-12-10T00:00:00+07:00"/></label><Button type="submit">Filter audit</Button>
 </form></Card>{!result.data?<ReadFeedback error={result.error} retry={result.refresh}/>:<Card>
 {!rows(result.data.events).length?<EmptyState>No authorized audit events match.</EmptyState>:<div className="table-scroll" role="region" tabIndex={0} aria-label="Operational audit events; scroll horizontally"><table><caption>Trusted business lifecycle events | newest first</caption><thead><tr>{['Event','Timestamp','Actor','Action','Entity','Warehouse'].map(v=><th key={v}>{v}</th>)}</tr></thead><tbody>
 {rows(result.data.events).map(row=><tr key={text(row.id)}><td>{text(row.id)}</td><td><BusinessValue value={text(row.createdAt)} date/></td><td>{text(row.actorId)||'Historical actor unavailable'}</td><td><Status>{heading(text(row.action).toLowerCase())}</Status><small className="audit-source">{text(row.action)}</small></td><td>{entityRoutes[text(row.entityType)]?<Link to={'/workspace/'+entityRoutes[text(row.entityType)]+'?id='+encodeURIComponent(text(row.entityId))}>{text(row.entityType)} {text(row.entityId)}</Link>:text(row.entityType)}</td><td>{row.warehouseId?<EntityReference resource="warehouses" id={text(row.warehouseId)}/>:"No warehouse recorded"}{row.destinationWarehouseId?' → '+text(row.destinationWarehouseId):''}</td></tr>)}
 </tbody></table></div>}
 <Button disabled={!cursor} onClick={()=>{setCursor('');setHistory([])}}>Latest events</Button><Button disabled={!history.length} onClick={()=>{setCursor(history.at(-1)??'');setHistory(history.slice(0,-1))}}>Newer events</Button>{text(result.data.nextBeforeId)&&<Button onClick={()=>{setHistory([...history,cursor]);setCursor(text(result.data!.nextBeforeId))}}>Older events</Button>}<p>Page {history.length+1} | {rows(result.data.events).length} events. Raw audit payloads are never shown.</p>
 </Card>}</>
}


import {useState,type FormEvent} from 'react'
import {Link} from 'react-router'
import {useAuth} from '../auth/auth-context'
import {useWarehouseScope} from '../../app/warehouse-scope'
import {useCatalogRead} from '../catalog/read'
import {query} from '../catalog/contracts'
import {facts,rows,text,type Fact,type Facts} from '../purchasing/contracts'
import {heading} from '../inventory/contracts'
import {Button,Card,EmptyState,Notification,PageHeader,Unauthorized} from '../../shared/ui/controls'
import {metricText,reportError,reportFacts,validateFilters} from './contracts'
import {ReportFilters} from './ReportFilters'
import {EntityReference} from '../catalog/EntityReference'
import {BusinessValue} from '../../shared/ui/BusinessValue'
import {CountChart} from './CountChart'
function Kpi({label,value,link}:{label:string;value:Fact|undefined;link?:string}){
 const display=metricText(value);const parts=display.split(' \u00b7 ')
 return <div className="dashboard-kpi"><span>{label}</span><strong>{parts[0]}</strong>{parts.length>1&&<small>{parts.slice(1).join(' \u00b7 ')}</small>}{link&&<Link to={link}>Open report</Link>}</div>
}
function Orders({value,purchase}:{value:Facts;purchase:boolean}){
 const kind=purchase?'purchasing':'sales';const title=purchase?'Purchasing':'Sales';const route='/workspace/reports?report='+kind
 return <Card><h2>{title} desk</h2><div className="kpi-grid">{['open','pendingApproval','partial',...(!purchase?['awaitingAllocation','awaitingIssue']:[]),'completedInPeriod','fulfillmentCoverage','completed','cancelled'].filter(key=>value[key]!==undefined).map(key=><Kpi key={key} label={key==='fulfillmentCoverage'?'Fulfillment coverage (ratio)':heading(key)} value={value[key]} link={route}/>)}</div><p>Current open and queue counts are snapshot measures. Completed-in-period uses the selected business window. Partial and allocation queues show verified subsets with coverage evidence.</p></Card>
}
export function DashboardPage(){
 const {state}=useAuth();const scope=useWarehouseScope()
 if(state.status!=='authenticated'||!state.user.permissions.includes('REPORT_READ'))return <Unauthorized/>
 return <DashboardWorkspace key={JSON.stringify(state.user)+scope.selection} grants={state.user.permissions}/>
}
function DashboardWorkspace({grants}:{grants:string[]}){
 const scope=useWarehouseScope();const [filters,setFilters]=useState<Record<string,string>>({});const [error,setError]=useState('')
 const warehouseId=grants.includes('WAREHOUSE_READ')&&scope.selection!=='all'?scope.selection:''
 const result=useCatalogRead(query('/reports/dashboard',{...filters,warehouseId}),0,value=>reportFacts(value,'dashboard',grants,filters))
 function apply(event:FormEvent<HTMLFormElement>){event.preventDefault();try{setFilters(validateFilters('dashboard',Object.fromEntries([...new FormData(event.currentTarget)].map(([key,value])=>[key,String(value)]))));setError('')}catch(failure){setError(failure instanceof Error?failure.message:'Review the filters.')}}
 const data=result.data
 const inventory=data?.inventory?facts(data.inventory):null;const expiry=data?.expiry?facts(data.expiry):null;const operations=data?.operations?facts(data.operations):null;const trends=data?.trends?facts(data.trends):null
 const buckets=trends?rows(trends.buckets):[]
 const series=[['goodsReceipts','Verified receipts'],['goodsIssues','Verified issues'],['purchaseOrders','Purchase orders created'],['salesOrders','Sales orders created']].filter(([key])=>buckets.some(row=>row[key]!==undefined)).map(([key,name])=>({name,values:buckets.map(row=>text(row[key])||null)}))
 return <><PageHeader title="Warehouse dashboard"/><div className="dashboard-banner"><div><span className="dock-label">STOCKFLOW / OPERATIONS DESK</span><h2>{warehouseId?<EntityReference resource="warehouses" id={warehouseId}/>:'All authorized warehouses'}</h2><p>Stock, flow and work awaiting action. Evidence from the current authorized snapshot.</p>{data&&<span>Generated <BusinessValue value={text(data.generatedAt)} date/></span>}</div><img src="/warehouse-racks.svg" width="220" height="120" alt=""/></div>
 <Card><details className="dashboard-window"><summary>Reporting window{filters.from?': '+filters.from+' to '+filters.to:': current snapshot'}</summary><h2>Reporting window</h2><ReportFilters key={JSON.stringify(filters)} kind="dashboard" grants={grants} initial={filters} submit={apply}/><Button onClick={()=>{setFilters({});setError('')}}>Use current snapshot</Button><p>Asia/Ho_Chi_Minh business dates: from inclusive, to exclusive. Current inventory and queues stay current; dates affect trends and completed-in-period measures. Expiry requires an explicit horizon.</p></details></Card>
 {error&&<Notification error>{error}</Notification>}
 {!data?result.error?<Notification error>{reportError(result.error)}<Button onClick={result.refresh}>Retry dashboard</Button></Notification>:<p role="status">Loading warehouse dashboard…</p>:<>
 {inventory&&<section aria-label="Inventory KPIs"><div className="kpi-grid">{[['activeWarehouses','Active warehouses'],['stockedSkus','Stocked SKUs'],['availableSkus','Available SKUs'],['zeroAvailableSkus','Zero-available SKUs']].filter(([key])=>inventory[key]!==undefined).map(([key,label])=><Kpi key={key} label={label} value={inventory[key]} link={'/workspace/reports?report='+(key==='activeWarehouses'?'warehouses':'inventory-quantities')}/>)}
 {inventory.value&&<Kpi label="Current inventory value (VND)" value={inventory.value} link="/workspace/reports?report=inventory-valuations"/>}</div></section>}
 {operations&&<Card><h2>Operational work queues</h2><div className="queue-grid">{(['transfers','adjustments'] as const).filter(key=>operations[key]).map(key=><div key={key}><h3>{key==='transfers'?'Pallet transfers':'Stock adjustments'}</h3>{['draft','pendingApproval','confirmed'].map((field,index)=><p key={field}><Link to={'/workspace/stock-'+key+'?status='+['DRAFT','PENDING_APPROVAL','CONFIRMED'][index]}>{heading(field)}</Link><strong>{metricText(facts(operations[key])[field])}</strong></p>)}</div>)}
 {operations.stocktaking&&<div><h3>Counting sheets</h3>{Object.entries(facts(operations.stocktaking)).map(([key,value])=><p key={key}><span>{heading(key)}</span><strong>{metricText(value)}</strong></p>)}<Link to="/workspace/reports?report=stocktaking&status=OPEN">Inspect count progress</Link></div>}
 {operations.corrections&&<div><h3>Reviewed corrections</h3>{Object.entries(facts(operations.corrections)).map(([key,value])=><p key={key}><span>{heading(key)}</span><strong>{metricText(value)}</strong></p>)}<Link to="/workspace/reports?report=stocktaking&includeCorrections=true">Inspect correction evidence</Link></div>}
 </div></Card>}
 <div className="dashboard-desks">{data.purchasing&&<Orders value={facts(data.purchasing)} purchase/>}{data.sales&&<Orders value={facts(data.sales)} purchase={false}/>}</div>
 {trends?<Card><h2>Inbound and outbound trends</h2><p>{text(trends.from)} through {text(trends.to)} (exclusive) · {text(trends.bucket)} · document counts</p><CountChart title="Operational document flow" mode="line" labels={buckets.map(row=>text(row.from))} series={series}/>
 {buckets.some(row=>row.movements)&&<CountChart title="Stored stock movement types" labels={buckets.map(row=>text(row.from))} series={['RECEIPT','ISSUE','TRANSFER_IN','TRANSFER_OUT','ADJUSTMENT'].map(name=>({name,values:buckets.map(row=>row.movements?(Object.hasOwn(facts(row.movements),name)?text(facts(row.movements)[name])||null:'0'):null)}))}/>}
 {buckets.some(row=>row.inventoryValueChange)&&<div className="table-scroll" role="region" tabIndex={0} aria-label="Inventory value change evidence"><table><caption>Signed inventory value change · VND, not commercial revenue</caption><thead><tr><th>From</th><th>To (exclusive)</th><th>Authoritative value and evidence</th></tr></thead><tbody>{buckets.map(row=><tr key={text(row.from)}><td>{text(row.from)}</td><td>{text(row.to)}</td><td>{metricText(row.inventoryValueChange)}</td></tr>)}</tbody></table></div>}
 </Card>:<Card><h2>Inbound and outbound trends</h2><EmptyState>Select both business dates to inspect authorized trends.</EmptyState></Card>}
 {expiry&&<Card><h2>Batch expiry watch</h2><p>Business date {text(expiry.businessDate)} · inclusive horizon {text(expiry.horizonDays)} days. Undated means no expiry date is recorded.</p><CountChart title="Distinct positive-stock batches" labels={['Expired','Expiring','Outside horizon','Undated']} series={[{name:'Batches',values:['expired','expiring','outsideHorizon','undated'].map(key=>text(expiry[key])||null)}]}/><Link to={'/workspace/reports?report=batches&horizonDays='+text(expiry.horizonDays)}>Inspect expiry evidence</Link></Card>}
 {!inventory&&!operations&&!data.purchasing&&!data.sales&&!expiry&&<EmptyState>No dashboard sections are admitted by your current domain permissions.</EmptyState>}
 </>}
 </>
}

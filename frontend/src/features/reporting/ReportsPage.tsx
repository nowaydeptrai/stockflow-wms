import {useEffect,useRef,useState,type FormEvent} from 'react'
import {Link,useSearchParams} from 'react-router'
import {useAuth} from '../auth/auth-context'
import {useWarehouseScope} from '../../app/warehouse-scope'
import {query} from '../catalog/contracts'
import {useCatalogRead} from '../catalog/read'
import {rows,text,type Facts} from '../purchasing/contracts'
import {FactView} from '../purchasing/FactView'
import {heading} from '../inventory/contracts'
import {Button,Card,Dialog,EmptyState,Notification,PageHeader,Unauthorized} from '../../shared/ui/controls'
import {allowed,exportFilters,reportError,reportFacts,reports,validateFilters,type ReportKind} from './contracts'
import {ReportFilters} from './ReportFilters'
import {BusinessValue} from '../../shared/ui/BusinessValue'
import {ReportCell} from './ReportCell'
import {DistributionChart} from './CountChart'
export function ReportsPage(){
 const {state}=useAuth();const scope=useWarehouseScope();const [params]=useSearchParams()
 if(state.status!=='authenticated'||!state.user.permissions.includes('REPORT_READ'))return <Unauthorized/>
 const grants=state.user.permissions;const available=(Object.keys(reports) as ReportKind[]).filter(kind=>allowed(kind,grants))
 const requested=params.get('report');if(requested&&Object.hasOwn(reports,requested)&&!allowed(requested as ReportKind,grants))return <Unauthorized/>;const kind=available.find(k=>k===requested)??available[0]
 if(!kind)return <><PageHeader title="Reporting center"/><EmptyState>No detailed reporting projection is available with your current permissions.</EmptyState></>
 return <ReportWorkspace key={kind+scope.selection+JSON.stringify(state.user)+params.toString()} kind={kind} grants={grants} available={available}/>
}
export function RelatedDocument({row,kind}:{row:Facts;kind:ReportKind}){
 const {state}=useAuth();const grants=state.status==='authenticated'?state.user.permissions:[]
 const routes:Record<string,[string,string]>={PURCHASE_ORDER:['purchase-orders','PURCHASE_ORDER_READ'],GOODS_RECEIPT:['goods-receipts','GOODS_RECEIPT_READ'],SALES_ORDER:['sales-orders','SALES_ORDER_READ'],GOODS_ISSUE:['goods-issues','GOODS_ISSUE_READ'],STOCK_TRANSFER:['stock-transfers','STOCK_TRANSFER_READ'],STOCK_ADJUSTMENT:['stock-adjustments','STOCK_ADJUSTMENT_READ']}
 let source=text(row.sourceType);let id=text(row.sourceId)
 if(kind==='purchasing'||kind==='sales'){source=kind==='purchasing'?'PURCHASE_ORDER':'SALES_ORDER';id=text(row.orderId)}
 if(kind==='stocktaking'&&row.sessionId&&grants.includes('STOCKTAKING_READ'))return <Link to={'/workspace/stocktaking?id='+text(row.sessionId)}>Count sheet {text(row.sessionId)}</Link>
 const target=routes[source]
 return target&&id&&grants.includes(target[1])?<Link to={'/workspace/'+target[0]+'?id='+id}>Open {source.toLowerCase().replaceAll('_',' ')} {id}</Link>:null
}
function ReportWorkspace({kind,grants,available}:{kind:ReportKind;grants:string[];available:ReportKind[]}){
 const scope=useWarehouseScope();const {session}=useAuth();const [params,setParams]=useSearchParams()
 const permitted=[...reports[kind].fields,'groupBy','limit'] as readonly string[]
 const initial=Object.fromEntries([...params].filter(([key])=>permitted.includes(key)))
 const [filters,setFilters]=useState<Record<string,string>>(initial);const [cursor,setCursor]=useState('');const [history,setHistory]=useState<string[]>([]);const [started,setStarted]=useState(!['inventory-movements','batches'].includes(kind)||Boolean(kind==='batches'?initial.horizonDays:initial.postedFrom&&initial.postedBefore))
 const [error,setError]=useState('');const [selected,setSelected]=useState<Facts|null>(null);const [exporting,setExporting]=useState(false);const [exportStatus,setExportStatus]=useState('')
 const exportAbort=useRef<AbortController|null>(null);const exportLock=useRef(false)
 const warehouseId=grants.includes('WAREHOUSE_READ')&&scope.selection!=='all'?scope.selection:''
 const selection={...filters,warehouseId};const signature=JSON.stringify(selection)
 useEffect(()=>()=>{exportAbort.current?.abort()},[signature])
 const result=useCatalogRead(started?query(`/reports/${reports[kind].path}`,{...selection,limit:filters.limit||20,cursor}):null,0,value=>reportFacts(value,kind,grants,filters))
 function apply(event:FormEvent<HTMLFormElement>){event.preventDefault();try{
  const values=validateFilters(kind,Object.fromEntries([...new FormData(event.currentTarget)].map(([key,value])=>[key,String(value)])))
  exportAbort.current?.abort();setExportStatus('');setError('');setCursor('');setHistory([]);setFilters(values);setStarted(true);setParams({report:kind,...values})
 }catch(failure){setError(failure instanceof Error?failure.message:'Review the filters.')}}
 async function download(){
  if(exportLock.current)return;exportLock.current=true;setExporting(true);setExportStatus('Preparing authorized CSV…');setError('')
  const pending=new AbortController();exportAbort.current=pending
  try{
   const blob=await session.api({path:query(`/reports/exports/${kind}`,exportFilters(selection)),download:'csv',signal:pending.signal,timeoutMs:25000,decode:value=>{if(!(value instanceof Blob))throw new Error();return value}})
   if(pending.signal.aborted)return
   const url=URL.createObjectURL(blob);const anchor=document.createElement('a');anchor.href=url;anchor.download=kind+'.csv';anchor.click();setTimeout(()=>URL.revokeObjectURL(url),1000)
   setExportStatus('CSV download started. Import identifier and exact decimal columns as text in spreadsheets.')
  }catch(failure){if(!pending.signal.aborted){setError(reportError(failure));setExportStatus('Export failed; no partial CSV was downloaded.')}}
  finally{exportLock.current=false;setExporting(false)}
 }
 const dataRows=result.data?rows(result.data.rows):[]
 const columns=[...new Set(dataRows.flatMap(row=>Object.keys(row)))]
 function label(key:string){return key==='commercial'?'Commercial amount (frozen terms)':key==='postingValue'?kind==='purchasing'?'Receipt acquisition value':'Issue inventory value':heading(key)}
 return <><PageHeader title="Reporting center"/><nav className="report-tabs" aria-label="Report projections">{available.map(value=><Link aria-current={kind===value?'page':undefined} key={value} to={'/workspace/reports?report='+value}>{reports[value].label}</Link>)}</nav>
 <Card><h2>{reports[kind].label}</h2><p>Scope: {warehouseId?'warehouse '+warehouseId:'all authorized active warehouses'}. Quantities retain product and base-unit identity. Ordering is fixed by the report; pages use server cursors.</p>
 <ReportFilters kind={kind} grants={grants} initial={initial} submit={apply}/>
 {kind==='inventory-movements'&&<p>Use offset timestamps with microsecond precision, from inclusive to before exclusive, at most 90 days.</p>}
 {(kind==='purchasing'||kind==='sales')&&<p>Business dates use Asia/Ho_Chi_Minh. Cohort filters retain cumulative fulfillment at the current snapshot.</p>}
 </Card>{error&&<Notification error>{error}</Notification>}
 {!started?<EmptyState>Apply the required horizon or date range to load this report.</EmptyState>:!result.data?<>{result.error?<Notification error>{reportError(result.error)}<Button onClick={result.refresh}>Retry report</Button></Notification>:<p role="status">Loading authorized report…</p>}</>:<Card>
 <div className="report-toolbar"><h2>Report results</h2><span>Generated <BusinessValue value={text(result.data.generatedAt)||text(result.data.asOf)} date/></span><Button aria-busy={exporting} disabled={exporting} onClick={()=>void download()}>{exporting?'Exporting CSV…':'Export CSV'}</Button></div>
 {exportStatus&&<p role="status">{exportStatus}</p>}
 {kind==='warehouses'&&dataRows.some(row=>row.stockedSkuCount!==undefined)&&<DistributionChart rows={dataRows}/>}
 {!dataRows.length?<EmptyState>No admitted facts match this report. An empty export contains headers only.</EmptyState>:<div className="table-scroll report-results" role="region" tabIndex={0} aria-label={reports[kind].label+" results; scroll horizontally for more columns"}><table><caption>{reports[kind].label} · current authorized page</caption><thead><tr>{columns.map(key=><th scope="col" key={key}>{label(key)}</th>)}<th scope="col">Evidence and navigation</th></tr></thead><tbody>
 {dataRows.map((row,index)=><tr key={index}>{columns.map(key=><td key={key}><ReportCell field={key} value={row[key]} row={row}/></td>)}<td><Button onClick={()=>setSelected(row)}>View row details</Button><RelatedDocument row={row} kind={kind}/></td></tr>)}
 </tbody></table></div>}
 <div className="pagination"><Button disabled={!cursor} onClick={()=>{setCursor('');setHistory([])}}>First report page</Button><Button disabled={!history.length} onClick={()=>{setCursor(history.at(-1)??'');setHistory(history.slice(0,-1))}}>Previous report page</Button>{text(result.data.nextCursor)&&<Button onClick={()=>{setHistory([...history,cursor]);setCursor(text(result.data!.nextCursor))}}>Next report page</Button>}<span>Page {history.length+1} | {dataRows.length} rows loaded. No cross-page total is implied.</span></div>
 </Card>}
 {selected&&<Dialog title="Report row evidence" close={()=>setSelected(null)}><FactView value={selected}/><RelatedDocument row={selected} kind={kind}/></Dialog>}
 <Card><details><summary>Interpretation and evidence states</summary><h3>Interpretation</h3><p>Zero is a recorded zero. Omitted amounts remain unavailable; ABSENT, MISSING, UNSUPPORTED, UNDEFINED, UNAVAILABLE and DISCREPANCY retain their own evidence labels. Commercial terms, acquisition value and inventory issue cost are separate measures.</p></details></Card>
 </>
}



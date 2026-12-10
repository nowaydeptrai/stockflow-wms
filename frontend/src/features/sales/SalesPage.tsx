import { DocumentDetail, DocumentList, WorkflowEvidence } from '../purchasing/DocumentView'
import {ReferencePicker,OrderPicker} from '../catalog/Lookup'
import {useState,type FormEvent} from 'react'
import {Link,useSearchParams} from 'react-router'
import {useAuth} from '../auth/auth-context'
import {useWarehouseScope} from '../../app/warehouse-scope'
import {useCatalogRead,catalogMessage} from '../catalog/read'
import {ReadFeedback} from '../catalog/ReadFeedback'
import {query} from '../catalog/contracts'
import {DocumentEditor} from '../purchasing/DocumentEditor'
import {facts,rows,text} from '../purchasing/contracts'
import {Posting} from '../purchasing/Posting'
import {int64} from '../../shared/api/numbers'
import {Button,Card,Dialog,EmptyState,Input,Notification,PageHeader,Pagination,Select,Unauthorized} from '../../shared/ui/controls'
import {salesFacts} from './contracts'
import {Allocations} from './Allocations'
import {IssueEditor} from './IssueEditor'

export function SalesPage({issue=false}:{issue?:boolean}){
 const {state}=useAuth()
 const scope=useWarehouseScope()
 const grants=state.status==='authenticated'?state.user.permissions:[]
 if(!grants.includes(issue?'GOODS_ISSUE_READ':'SALES_ORDER_READ'))return <Unauthorized/>
 if(!scope.selection||scope.selection==='all')return <><PageHeader title={issue?'Goods issues':'Sales orders'}/><EmptyState>Select an active authorized warehouse.</EmptyState></>
 return <SalesWorkspace key={String(issue)+scope.selection+JSON.stringify(state)} issue={issue} warehouse={scope.selection} grants={grants}/>
}
function SalesWorkspace({issue,warehouse,grants}:{issue:boolean;warehouse:string;grants:string[]}){
 const {session}=useAuth()
 const [params,setParams]=useSearchParams()
 const id=params.get('id')??''
 const kind=issue?'goods-issues':'sales-orders'
 const prefix=issue?'GOODS_ISSUE':'SALES_ORDER'
 const [revision,revise]=useState(0)
 const [page,setPage]=useState(0)
 const [filters,setFilters]=useState<Record<string,string>>({})
 const [edit,setEdit]=useState(false)
 const [error,setError]=useState('')
 const [action,setAction]=useState('')
 const [reason,setReason]=useState('')
 const [busy,setBusy]=useState(false)
 const [review,setReview]=useState(false)
 const result=useCatalogRead(id?`/${kind}/${id}`:query(`/${kind}`,{...filters,warehouseId:warehouse,page,size:20}),revision,
  value=>facts(salesFacts(value,grants)),true)
 const header=id&&result.data?facts(result.data[issue?'issue':'order']):null
 const status=text(header?.status)
 const resolver=['PRODUCT_READ','UNIT_READ'].every(p=>grants.includes(p))
 function open(value:string){setParams({id:value});setEdit(false);setError('');revise(n=>n+1)}
 async function transition(){
  if(!header||busy)return
  if(action==='cancel'&&!reason.trim()){setError('Enter a reason.');return}
  setBusy(true);setError('')
  try{
   const body:Record<string,unknown>={version:int64(text(header.version))}
   if(action==='cancel')body.reason=reason
   if(issue&&action==='submit')body.reviewedPackagingLineIds=(result.data!.packagingReviewRequired as string[]).map(int64)
   await session.api({path:`/${kind}/${id}/${action}`,method:'POST',body,decode:()=>null})
   setAction('');setReview(false);revise(n=>n+1)
  }catch(failure){setError(catalogMessage(failure,true))}
  finally{setBusy(false)}
 }
 function apply(event:FormEvent<HTMLFormElement>){
  event.preventDefault();setFilters(Object.fromEntries([...new FormData(event.currentTarget)].map(([k,v])=>[k,String(v)])));setPage(0)
 }
 return <>
 <PageHeader title={issue?'Goods issues':'Sales orders'}/>
 {error&&<Notification error>{error}</Notification>}
 {id?<Button onClick={()=>setParams({})}>Back to list</Button>:<Card><form className="catalog-filters" onSubmit={apply}>
  <label>Exact code<Input name="code" maxLength={60}/></label><ReferencePicker name="customerId" label="Customer" resource="customers" optional/>
  {issue&&<OrderPicker name="salesOrderId" label="Sales order" sales warehouse={warehouse} confirmedOnly={false} optional/>}
  <label>Status<Select name="status"><option value="">All</option>{['DRAFT','PENDING_APPROVAL','CONFIRMED','COMPLETED','CANCELLED'].map(v=><option key={v}>{v}</option>)}</Select></label>
  <details className="advanced-filters"><summary>Dates and sorting</summary><div className="catalog-filters"><label>Created from (ISO)<Input name="createdFrom"/></label><label>Created before (ISO)<Input name="createdBefore"/></label>
  <label>Sort<Select name="sort">{['createdAt,desc','createdAt,asc','code,asc','code,desc','status,asc','status,desc'].map(v=><option key={v}>{v}</option>)}</Select></label>
  </div></details><Button type="submit">Apply filters</Button></form>
  {grants.includes(prefix+'_CREATE')&&<Button onClick={()=>setEdit(true)}>Create draft</Button>}
 </Card>}
 {!result.data?<ReadFeedback error={result.error} retry={result.refresh}/>:id&&header?
 text(header.warehouseId)!==warehouse?<EmptyState>Select the document’s authorized warehouse.</EmptyState>:<>
  <Card><DocumentDetail detail={result.data} header={header} warehouse={warehouse}/></Card>
  <div className="catalog-actions">
   {status==='DRAFT'&&(!issue||header.trustedClaims===true)&&grants.includes(prefix+'_UPDATE')&&<Button onClick={()=>setEdit(true)}>Edit draft</Button>}
   {status==='DRAFT'&&(!issue||header.trustedClaims===true)&&grants.includes(prefix+'_UPDATE')&&resolver&&<Button disabled={busy||issue&&Array.isArray(result.data.packagingReviewRequired)&&result.data.packagingReviewRequired.length>0&&!review} onClick={()=>setAction('submit')}>Submit</Button>}
   {status==='PENDING_APPROVAL'&&grants.includes(prefix+'_APPROVE')&&<Button disabled={busy} onClick={()=>setAction('approve')}>Approve</Button>}
   {['DRAFT','PENDING_APPROVAL','CONFIRMED'].includes(status)&&grants.includes(issue?(status==='DRAFT'?'GOODS_ISSUE_UPDATE':'GOODS_ISSUE_APPROVE'):'SALES_ORDER_CANCEL')&&<Button onClick={()=>setAction('cancel')}>Cancel document</Button>}
   <Button onClick={()=>{setError('');revise(n=>n+1)}}>Reload current document</Button>
  </div>
  {issue&&status==='DRAFT'&&Array.isArray(result.data.packagingReviewRequired)&&result.data.packagingReviewRequired.length>0&&<label><Input type="checkbox" checked={review} onChange={event=>setReview(event.target.checked)}/>I reviewed every disclosed packaging difference.</label>}
  {!issue&&<><SalesFulfillment key={'fulfillment-'+id} id={id} revision={revision} grants={grants}/>
     {grants.includes('INVENTORY_RESERVE')&&<Allocations key={'allocations-'+id} id={id} revision={revision} changed={()=>revise(n=>n+1)} confirmed={status==='CONFIRMED'} lines={rows(result.data.lines)} warehouse={warehouse}/>}
    {status==='CONFIRMED'&&grants.includes('GOODS_ISSUE_CREATE')&&<Link to={'/workspace/goods-issues?source='+id}>Prepare goods issue</Link>}
  </>}
  {issue&&header.trustedClaims===true&&['CONFIRMED','COMPLETED'].includes(status)&&['GOODS_ISSUE_COMPLETE','SALES_ORDER_READ','INVENTORY_RESERVE'].every(p=>grants.includes(p))&&resolver&&
   <Posting key={id} issue header={header} detail={result.data} changed={()=>revise(n=>n+1)}/>}
  {issue&&grants.includes('SALES_ORDER_READ')&&<Link to={'/workspace/sales-orders?id='+header.salesOrderId}>Source sales order</Link>}
 </>:<>
  {rows(result.data.content).length>0&&<DocumentList data={rows(result.data.content)} open={open} warehouse={warehouse} label={issue?'Goods issues':'Sales orders'}/>}
  {!rows(result.data.content).length&&<EmptyState>No authorized documents.</EmptyState>}
  <Pagination page={page} hasNext={BigInt((page+1)*20)<BigInt(text(result.data.totalElements))} change={setPage}/>
 </>}
 {action&&header&&<Dialog title={action+' document'} close={()=>{if(!busy)setAction('')}}>
  <p>Confirm {action} for {text(header.code)} at version {text(header.version)}.</p>
  {action==='cancel'&&<label>Reason<Input value={reason} maxLength={500} onChange={event=>setReason(event.target.value)}/></label>}
  <div className="catalog-actions"><Button className="secondary" disabled={busy} onClick={()=>setAction('')}>Keep document</Button><Button disabled={busy} onClick={()=>void transition()}>Confirm</Button></div>
 </Dialog>}
 {(edit||!id&&params.has('source'))&&(!issue?<DocumentEditor kind="sales-orders" detail={id?result.data:undefined}
   close={()=>setEdit(false)} saved={open}/>:<IssueEditor detail={id?result.data:undefined} sourceId={params.get('source')??undefined}
   close={()=>{setEdit(false);if(params.has('source'))setParams({})}} saved={open}/>)}
 </>
}
function SalesFulfillment({id,revision,grants}:{id:string;revision:number;grants:string[]}){
 const [reservationCursor,setReservationCursor]=useState('')
 const [issueCursor,setIssueCursor]=useState('')
 const reservationTrace=['INVENTORY_READ','INVENTORY_RESERVE'].every(p=>grants.includes(p))
 const issueTrace=grants.includes('GOODS_ISSUE_READ')
 const result=useCatalogRead(query(`/sales-orders/${id}/fulfillment`,{
  ...(reservationTrace?{reservationTrace:'true',reservationLimit:20,afterReservationId:reservationCursor}:{}),
  ...(issueTrace?{issueTrace:'true',issueLimit:20,afterIssueLineId:issueCursor}:{})}),revision,value=>facts(salesFacts(value,grants)))
 return <Card><h2>Sales fulfillment</h2>{!result.data?<ReadFeedback error={result.error} retry={result.refresh}/>:<>
  <WorkflowEvidence value={result.data}/>
  {Object.entries(result.data).filter(([key,value])=>key.toLowerCase().includes('trace')&&value&&typeof value==='object'&&!Array.isArray(value))
   .map(([key,value])=>{const cursor=text(facts(value).nextAfterId);return cursor?<Button key={key} onClick={()=>key.toLowerCase().includes('reservation')?setReservationCursor(cursor):setIssueCursor(cursor)}>Next {key}</Button>:null})}
 </>}</Card>
}

import {useState,type FormEvent} from 'react'
import {useSearchParams} from 'react-router'
import {useAuth} from '../auth/auth-context'
import {useWarehouseScope} from '../../app/warehouse-scope'
import {query} from '../catalog/contracts'
import {useCatalogRead,catalogMessage} from '../catalog/read'
import {ReadFeedback} from '../catalog/ReadFeedback'
import {facts,rows,text} from '../purchasing/contracts'
import {FactView} from '../purchasing/FactView'
import {Posting} from '../purchasing/Posting'
import {Button,Card,Dialog,EmptyState,Input,Notification,PageHeader,Pagination,Select,Unauthorized} from '../../shared/ui/controls'
import {int64} from '../../shared/api/numbers'
import {canApprove,detailDocument,type OperationKind} from './contracts'
import {OperationEditor} from './OperationEditor'
export function OperationsPage({kind}:{kind:OperationKind}){
 const {state}=useAuth()
 const scope=useWarehouseScope()
 const grants=state.status==='authenticated'?state.user.permissions:[]
 const prefix=kind==='stock-transfers'?'STOCK_TRANSFER':'STOCK_ADJUSTMENT'
 if(state.status!=='authenticated'||!grants.includes(prefix+'_READ'))return <Unauthorized/>
 if(!scope.selection||scope.selection==='all')return <EmptyState>Select an active authorized warehouse.</EmptyState>
 return <OperationWorkspace key={kind+scope.selection+JSON.stringify(state.user)} kind={kind} warehouse={scope.selection} grants={grants} userId={state.user.id}/>
}
function Reconciliation({kind,id,revision,grants}:{kind:OperationKind;id:string;revision:number;grants:string[]}){
 const [cursor,setCursor]=useState('')
 const result=useCatalogRead(query(`/${kind}/${id}/reconciliation`,{afterMovementId:cursor,limit:20}),revision,value=>detailDocument(value,grants))
 return <Card><h2>Posting reconciliation</h2>{!result.data?<ReadFeedback error={result.error} retry={result.refresh}/>:<>
  <FactView value={result.data}/>
  {text(result.data.nextAfterId)&&<Button onClick={()=>setCursor(text(result.data!.nextAfterId))}>Next movements</Button>}
 </>}</Card>
}
function OperationWorkspace({kind,warehouse,grants,userId}:{kind:OperationKind;warehouse:string;grants:string[];userId:string}){
 const {session}=useAuth()
 const scope=useWarehouseScope()
 const transfer=kind==='stock-transfers'
 const prefix=transfer?'STOCK_TRANSFER':'STOCK_ADJUSTMENT'
 const [params,setParams]=useSearchParams()
 const id=params.get('id')??''
 const [revision,revise]=useState(0)
 const [page,setPage]=useState(0)
 const [filters,setFilters]=useState<Record<string,string>>(()=>Object.fromEntries(['status','code','sourceWarehouseId','destinationWarehouseId'].flatMap(key=>params.get(key)?[[key,params.get(key)!]]:[])))
 const [edit,setEdit]=useState(false)
 const [action,setAction]=useState('')
 const [reason,setReason]=useState('')
 const [error,setError]=useState('')
 const [busy,setBusy]=useState(false)
 const result=useCatalogRead(id?`/${kind}/${id}`:query(`/${kind}`,{...(transfer?{sourceWarehouseId:warehouse}:{warehouseId:warehouse}),...filters,page,size:20}),revision,value=>detailDocument(value,grants),true)
 const document=id&&result.data?facts(result.data.document):null
 const status=text(document?.status)
 const resolver=['UNIT_READ','PRODUCT_READ'].every(p=>grants.includes(p))
 const increases=!transfer&&result.data&&id?rows(result.data.lines).some(line=>line.direction==='INCREASE'):false
 const costAllowed=!increases||grants.includes('STOCK_ADJUSTMENT_COST_WRITE')
 const scopeAllowed=!document||(transfer?
  scope.options.some(item=>item.id===document.sourceWarehouseId)&&scope.options.some(item=>item.id===document.destinationWarehouseId):
  document.warehouseId===warehouse)
 function changed(){revise(n=>n+1)}
 function open(value:string){setEdit(false);setParams({id:value});setError('');changed()}
 async function transition(){
  if(!document||busy)return
  if(action==='cancel'&&!reason.trim()){setError('Enter a cancellation reason.');return}
  setBusy(true);setError('')
  try{
   await session.api({path:`/${kind}/${id}/${action}`,method:'POST',body:{version:int64(text(document.version)),...(action==='cancel'?{reason}: {})},decode:()=>null})
   setAction('');changed()
  }catch(failure){setError(catalogMessage(failure,true))}
  finally{setBusy(false)}
 }
 function filter(event:FormEvent<HTMLFormElement>){
  event.preventDefault();setFilters(Object.fromEntries([...new FormData(event.currentTarget)].map(([key,value])=>[key,String(value)])));setPage(0)
 }
 return <>
  <PageHeader title={transfer?'Stock transfers':'Stock adjustments'}/>
  {error&&<Notification error>{error}</Notification>}
  {id?<Button onClick={()=>{setParams({});setError('')}}>Back to list</Button>:<Card>
   <form className="catalog-filters" onSubmit={filter}>
    <label>Exact code<Input name="code" maxLength={60}/></label>
    {transfer&&<label>Source warehouse<Select name="sourceWarehouseId" defaultValue={warehouse}><option value="">Any authorized source</option>
      {scope.options.map(item=><option key={item.id} value={item.id}>{item.code} · {item.name}</option>)}</Select></label>}
    {transfer&&<label>Destination warehouse<Select name="destinationWarehouseId"><option value="">Any authorized destination</option>
      {scope.options.map(item=><option key={item.id} value={item.id}>{item.code} · {item.name}</option>)}</Select></label>}
    <label>Status<Select name="status"><option value="">All</option>{['DRAFT','PENDING_APPROVAL','CONFIRMED','COMPLETED','CANCELLED'].map(v=><option key={v}>{v}</option>)}</Select></label>
    <label>Sort<Select name="sort">{['createdAt,desc','createdAt,asc','code,asc','code,desc'].map(v=><option key={v}>{v}</option>)}</Select></label>
    <Button type="submit">Apply filters</Button>
   </form>
   {grants.includes(prefix+'_CREATE')&&<Button onClick={()=>setEdit(true)}>Create draft</Button>}
  </Card>}
  {!result.data?<ReadFeedback error={result.error} retry={result.refresh}/>:!scopeAllowed?<EmptyState>Both active transfer warehouses must be authorized.</EmptyState>:
   id&&document?<>
    <Card><h2>{text(document.code)} · {status}</h2>
     {transfer?<p className="status-label">Source warehouse {text(document.sourceWarehouseId)} → Destination warehouse {text(document.destinationWarehouseId)}</p>:
      <p className="status-label">Signed stock correction · Warehouse {text(document.warehouseId)}</p>}
     <h3>Workflow history</h3>
     <ol aria-label="Document workflow history">
      {(['created','submitted','approved','cancelled'] as const).map(step=>text(document[step+'At'])&&<li key={step}>
       {step} · <time dateTime={text(document[step+'At'])}>{text(document[step+'At'])}</time> · User {text(document[step+'By'])}
      </li>)}
     </ol>
     {!transfer&&rows(result.data.lines).map(line=><p key={text(line.id)}>Line {text(line.id)} · {line.direction==='INCREASE'?'+':'−'}{text(line.baseQuantity)} base units · Location {text(line.locationId)}</p>)}
     <FactView value={result.data}/>
    </Card>
    <div className="catalog-actions">
     {status==='DRAFT'&&grants.includes(prefix+'_CREATE')&&<Button disabled={busy} onClick={()=>setEdit(true)}>Edit draft</Button>}
     {status==='DRAFT'&&grants.includes(prefix+'_CREATE')&&resolver&&costAllowed&&<Button disabled={busy||Boolean(error)} onClick={()=>setAction('submit')}>Submit</Button>}
     {status==='PENDING_APPROVAL'&&grants.includes(prefix+'_APPROVE')&&resolver&&costAllowed&&
      <Button disabled={busy||!canApprove(document,userId)||Boolean(error)} onClick={()=>setAction('approve')}>Approve independently</Button>}
     {status==='PENDING_APPROVAL'&&!canApprove(document,userId)&&<p>A checker distinct from the creator and submitter must approve this document.</p>}
     {['DRAFT','PENDING_APPROVAL','CONFIRMED'].includes(status)&&grants.includes(prefix+(status==='DRAFT'?'_CREATE':'_APPROVE'))&&
      <Button disabled={busy||Boolean(error)} onClick={()=>setAction('cancel')}>Cancel document</Button>}
     <Button onClick={()=>{setError('');changed()}}>Reload current document</Button>
    </div>
    {['CONFIRMED','COMPLETED'].includes(status)&&grants.includes(prefix+'_COMPLETE')&&(status==='COMPLETED'||resolver&&costAllowed)&&
     <Posting key={kind+id} family={kind} header={document} detail={result.data} changed={changed}/>}
    {grants.includes('INVENTORY_READ')&&<Reconciliation key={kind+id+'-reconciliation'} kind={kind} id={id} revision={revision} grants={grants}/>}
   </>:<>
    {!rows(result.data.content).length?<EmptyState>No authorized documents match this view.</EmptyState>:rows(result.data.content).map(row=><Card key={text(row.id)}>
     <Button onClick={()=>open(text(row.id))}>{text(row.code)}</Button> · {text(row.status)}
    </Card>)}
    <Pagination page={page} hasNext={BigInt((page+1)*20)<BigInt(text(result.data.totalElements))} change={setPage}/>
   </>}
  {edit&&<OperationEditor kind={kind} detail={id?result.data:undefined} close={()=>setEdit(false)} saved={open}/>}
  {action&&document&&<Dialog title={action+' operational document'} close={()=>{if(!busy)setAction('')}}>
   <p>Confirm {action} for {text(document.code)} at version {text(document.version)}.</p>
   {action==='cancel'&&<label>Cancellation reason<Input required maxLength={500} value={reason} onChange={event=>setReason(event.target.value)}/></label>}
   <Button disabled={busy} onClick={()=>void transition()}>Confirm</Button>
  </Dialog>}
 </>
}


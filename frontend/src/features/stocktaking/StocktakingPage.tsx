import { DocumentCell, WorkflowEvidence } from '../purchasing/DocumentView'
import {guardedReview,pendingReview} from '../../shared/recovery/review'
import {useEffect,useRef,useState,type FormEvent} from 'react'
import {Link,useBlocker,useSearchParams} from 'react-router'
import {useAuth} from '../auth/auth-context'
import {useWarehouseScope} from '../../app/warehouse-scope'
import {useCatalogRead,catalogMessage} from '../catalog/read'
import {ReferencePicker,LocationPicker,BatchPicker} from '../catalog/Lookup'
import {query,exactDecimal} from '../catalog/contracts'
import {ReadFeedback} from '../catalog/ReadFeedback'
import {facts,rows,text,type Facts} from '../purchasing/contracts'
import {FactView} from '../purchasing/FactView'
import {int64} from '../../shared/api/numbers'
import {Button,Card,Dialog,EmptyState,Input,Notification,PageHeader,Select,Status,Table,Unauthorized} from '../../shared/ui/controls'
import {coordinate,countFacts,independent,observation} from './contracts'
function CoordinateFields({prefix=''}:{prefix?:string}){
 const scope=useWarehouseScope();const [product,setProduct]=useState('')
 return <fieldset className="catalog-fields"><legend>Exact stock coordinate</legend>
 <LocationPicker name={prefix+'locationId'} label="Location" warehouse={scope.selection}/>
 <ReferencePicker name={prefix+'productId'} label="Product" resource="products" onPick={setProduct}/>
 <BatchPicker name={prefix+'batchId'} label="Batch (optional)" warehouse={scope.selection} product={product} optional/>
 </fieldset>
}
export function StocktakingPage(){
 const {state}=useAuth();const scope=useWarehouseScope();const [params]=useSearchParams()
 if(state.status!=='authenticated'||!state.user.permissions.includes('STOCKTAKING_READ'))return <Unauthorized/>
 if(!scope.selection||scope.selection==='all')return <><PageHeader title="Stocktaking"/><EmptyState>Select an active authorized warehouse.</EmptyState></>
 return <CountWorkspace key={JSON.stringify(state.user)+scope.selection+(params.get('id')??'')} warehouse={scope.selection} grants={state.user.permissions} userId={state.user.id} roles={state.user.roles}/>
}
type Intent={path:string;key:string;body:Record<string,unknown>}
function CountWorkspace({warehouse,grants,userId,roles}:{warehouse:string;grants:string[];userId:string;roles:string[]}){
 const {session}=useAuth();const [params,setParams]=useSearchParams();const id=params.get('id')??''
 const [reviewRequired]=useState(()=>{if(!id)return null;try{return pendingReview(userId,'corrections',id)}catch{return 'unreadable'}})
 const [revision,revise]=useState(0);const [after,setAfter]=useState('');const [expected,setExpected]=useState(false)
 const [attemptCursor,setAttemptCursor]=useState('');const [correctionCursor,setCorrectionCursor]=useState('')
 const review=grants.includes('STOCKTAKING_REVIEW');const entry=grants.includes('STOCKTAKING_ENTRY')
 const [action,setAction]=useState('');const [line,setLine]=useState<Facts>({});const [mode,setMode]=useState('FULL');const [count,setCount]=useState(1)
 const [busy,setBusy]=useState(false);const lock=useRef(false);const [error,setError]=useState('');const [blocked,setBlocked]=useState(false)
 const [intent,setIntent]=useState<Intent|null>(null);const [receipt,setReceipt]=useState<Facts|null>(null)
 const unresolved=Boolean(intent&&!receipt);const blocker=useBlocker(()=>unresolved||lock.current)
 useEffect(()=>{if(!unresolved&&!busy)return;const warn=(e:BeforeUnloadEvent)=>{e.preventDefault();e.returnValue=''};window.addEventListener('beforeunload',warn);return()=>window.removeEventListener('beforeunload',warn)},[unresolved,busy])
 const detail=useCatalogRead(id?query(`/stocktaking-sessions/${id}`,{showExpected:expected&&review?'true':'false',after,limit:20}):null,revision,value=>countFacts(value,expected&&review))
 const investigation=useCatalogRead(id?query(`/stocktaking-sessions/${id}/investigation`,{showExpected:expected&&review?'true':'false',afterAttempt:attemptCursor,afterCorrection:correctionCursor,limit:20}):null,revision,value=>countFacts(value,expected&&review))
 const header=facts(detail.data?.session??{});const lines=rows(detail.data?.coordinates??[]);const attempts=rows(facts(investigation.data?.attempts??{}).events??[])
 const valid=header.warehouseId===warehouse;const open=valid&&header.status==='OPEN'&&!reviewRequired
 const correctionAuthority=review&&['STOCK_ADJUSTMENT_READ','STOCK_ADJUSTMENT_CREATE'].every(p=>grants.includes(p))
 function choose(value:string,selected:Facts={}){setAction(value);setLine(selected);setError('')}
 function refresh(){setBlocked(false);setError('');revise(n=>n+1)}
 async function execute(event:FormEvent<HTMLFormElement>){
  event.preventDefault();if(lock.current||reviewRequired||blocked&&!unresolved)return
  const data=Object.fromEntries([...new FormData(event.currentTarget)].map(([key,value])=>[key,String(value)]))
  try{
   let path=`/stocktaking-sessions/${id}`;let body:Record<string,unknown>=action==='create'||unresolved?{}:{version:int64(text(header.version))};let key=''
   if(unresolved&&intent){path=intent.path;body=intent.body;key=intent.key}
   else if(action==='create'){
    path='/stocktaking-sessions';body={warehouseId:int64(warehouse),mode,coordinates:mode==='FULL'?[]:Array.from({length:count},(_,index)=>coordinate(Object.fromEntries(['locationId','productId','batchId'].map(k=>[k,data[index+'-'+k]]))))}
   }else if(action==='extend'){path+='/coordinates';body={...body,coordinate:coordinate(data),reason:data.reason}}
   else if(['complete','cancel'].includes(action)){path+='/'+action;if(action==='cancel')body.reason=data.reason}
   else{
    path+=`/coordinates/${line.id}/${action}`
    if(action==='observe')body={...body,...observation(data.quantity,data.evidence)}
    if(action==='recount')body.reason=data.reason
    if(action.includes('correction')){
     if(text(line.reviewedVariance).startsWith('-')===false){body.positiveUnitCost=exactDecimal(data.positiveUnitCost,14,6,true)}
     key=crypto.randomUUID();setIntent({path,key,body});setReceipt(null)
    }
   }
   lock.current=true;setBusy(true);setError('')
   const send=()=>session.api({path:path as `/stocktaking-sessions${string}`,method:'POST',body,idempotencyKey:key||undefined,decode:value=>countFacts(value,expected&&review)})
   const reply=key?await guardedReview(userId,'corrections',id,key,send):await send()
   if(key){setReceipt(reply)}
   lock.current=false;setAction('');if(action==='create'){setParams({id:text(reply.id)})}else revise(n=>n+1)
  }catch(failure){setError(failure instanceof Error&&!('status'in failure)?failure.message:catalogMessage(failure,true)+' Stocktaking evidence may require reload or recount.');if(failure&&typeof failure==='object'&&'status'in failure){setBlocked(true);if(!unresolved&&[400,403,409,422].includes(Number(failure.status)))setIntent(null)}}
  finally{lock.current=false;setBusy(false)}
 }
 function lookup(event:FormEvent<HTMLFormElement>){event.preventDefault();const value=String(new FormData(event.currentTarget).get('sessionId'));try{int64(value);setParams({id:value})}catch{setError('Enter a canonical positive session ID.')}}
 return <><PageHeader title="Stocktaking"/>{reviewRequired&&<Notification error>Unresolved correction identity {reviewRequired}. Cost and request payloads were not persisted. Use authoritative investigation and adjustment evidence with operational support; new count mutations are blocked until reconciliation.</Notification>}
 {blocker.state==='blocked'&&<Notification>Resolve the correction intent before leaving.<Button onClick={()=>blocker.reset()}>Stay and recover</Button></Notification>}
 {error&&<Notification error>{error}</Notification>}
 <Card><form className="catalog-filters" onSubmit={lookup}><label>Session ID<Input name="sessionId" required pattern="[1-9][0-9]*" defaultValue={id}/></label><Button type="submit" disabled={busy||unresolved}>Open count sheet</Button></form>
 <p>Open a known count sheet or find a session through authorized audit history. Extend scope to add eligible coordinates.</p>
 {grants.includes('AUDIT_READ')&&<Link to="/workspace/audit">Find stocktaking audit events</Link>}
  {grants.includes('REPORT_READ')&&<p><Link to="/workspace/reports?report=stocktaking">Find authorized count sessions in reports</Link></p>}
  {review&&<Button disabled={busy||unresolved||Boolean(reviewRequired)} onClick={()=>choose('create')}>Create stocktake</Button>}
 </Card>
 {unresolved&&<Card><p role="status">Correction outcome is unconfirmed. Keep this tab open; recovery retains the exact route, UUID, version and cost.</p><Button disabled={busy} onClick={()=>choose('recover')}>Recover exact correction</Button></Card>}
 {receipt&&<Card><h2>Linked adjustment draft</h2><FactView value={receipt}/><Link to={'/workspace/stock-adjustments?id='+text(receipt.adjustmentId)+'&countLinked=true'}>Open linked adjustment</Link></Card>}
 {id&&(!detail.data?<ReadFeedback error={detail.error} retry={refresh}/>:!valid?<EmptyState>This session belongs to another warehouse. Select its authorized warehouse.</EmptyState>:<>
 <Card><header className="document-heading"><h2>Count sheet {id}</h2><Status>{text(header.status)}</Status></header><DocumentCell field="warehouseId" value={header.warehouseId}/><details className="document-evidence"><summary>Session metadata and lifecycle evidence</summary><FactView value={header}/></details>
 <p>Physical custody must be controlled. Open immediately before counting; observe within five minutes with the same account. Omission is never zero.</p>
 {review&&<label><input type="checkbox" checked={expected} onChange={e=>{setExpected(e.target.checked);setAfter('');setAttemptCursor('');setCorrectionCursor('')}}/> Show expected quantities and variances</label>}
 <Button disabled={busy} onClick={refresh}>Reload stocktake</Button>
 {open&&review&&<><Button disabled={busy||unresolved||blocked} onClick={()=>choose('extend')}>Extend count scope</Button><Button disabled={busy||unresolved||blocked} onClick={()=>choose('complete')}>Complete stocktake</Button><Button disabled={busy||unresolved||blocked} onClick={()=>choose('cancel')}>Cancel stocktake</Button></>}
 <Table aria-label="Physical count sheet"><caption>Physical counting sheet · quantities in snapshotted base units</caption><thead><tr>{['Coordinate','Location / product / batch','Base unit','State','Observed',...(expected?['Expected','Reviewed variance']:[]),'Actions'].map(v=><th key={v}>{v}</th>)}</tr></thead><tbody>
 {lines.map(row=><tr key={text(row.id)}><td>{text(row.id)}</td><td><div className="document-coordinate"><DocumentCell field="locationId" value={row.locationId} warehouse={warehouse}/><DocumentCell field="productId" value={row.productId}/><span>Batch: {text(row.batchId)||'No batch'}</span></div></td><td><DocumentCell field="baseUnitId" value={row.baseUnitId}/></td><td><Status>{text(row.status)}</Status>{row.previousCoordinateId?' · Recount of '+text(row.previousCoordinateId):''}</td><td>{row.observedQuantity===null||row.observedQuantity===undefined?'Uncounted':/^0(?:\.0+)?$/.test(text(row.observedQuantity))?<>Explicit zero (<DocumentCell field="observedQuantity" value={row.observedQuantity}/>)</>:<DocumentCell field="observedQuantity" value={row.observedQuantity}/>}</td>
 {expected&&<><td><DocumentCell field="expectedQuantity" value={row.expectedQuantity}/></td><td><DocumentCell field="reviewedVariance" value={row.reviewedVariance}/></td></>}
 <td>{open&&!unresolved&&!blocked&&<>
 {entry&&row.status==='UNCOUNTED'&&<Button disabled={busy} onClick={()=>choose('open',row)}>Open window</Button>}
 {entry&&row.status==='OPEN'&&<Button disabled={busy} onClick={()=>choose('observe',row)}>Observe</Button>}
 {review&&row.status==='OBSERVED'&&<Button disabled={busy||!investigation.data||!independent(header,row,userId,attempts)} onClick={()=>choose('review',row)}>Review independently</Button>}
 {review&&['OPEN','OBSERVED','EXPIRED','STALE','REVIEWED'].includes(text(row.status))&&<Button disabled={busy} onClick={()=>choose('recount',row)}>Request recount</Button>}
 {correctionAuthority&&expected&&row.status==='REVIEWED'&&row.reviewedVariance&&!/^[-+]?0(?:\.0+)?$/.test(text(row.reviewedVariance))&&<>
 {(text(row.reviewedVariance).startsWith('-')||roles.includes('ADMIN')&&grants.includes('STOCK_ADJUSTMENT_COST_WRITE'))&&<>
 <Button disabled={busy} onClick={()=>choose('correction',row)}>Create correction draft</Button>
 {grants.includes('STOCKTAKING_CORRECTION_REPLACE')&&<Button disabled={busy} onClick={()=>choose('replace-correction',row)}>Replace cancelled correction</Button>}
 </>}
 </>}
 </>}</td></tr>)}
 </tbody></Table><Button disabled={!after} onClick={()=>setAfter('')}>First coordinates</Button>{lines.length===20&&<Button onClick={()=>setAfter(text(lines.at(-1)?.id))}>Next coordinates</Button>}
 </Card>
 <Card><h2>Investigation and history</h2>{!investigation.data?<ReadFeedback error={investigation.error} retry={refresh}/>:<><WorkflowEvidence value={investigation.data} warehouse={warehouse}/>
 {rows(facts(investigation.data.corrections??{}).events??[]).filter(row=>row.adjustmentId).map(row=><p key={text(row.operationId)}><Link to={'/workspace/stock-adjustments?id='+text(row.adjustmentId)+'&countLinked=true'}>Adjustment {text(row.adjustmentId)} · {text(row.adjustmentStatus)}</Link>
 {grants.includes('INVENTORY_READ')&&row.movementsPath&&<> · <Link to={'/workspace/inventory-movements?sourceType=STOCK_ADJUSTMENT&sourceId='+text(row.adjustmentId)}>Correction movements</Link></>}</p>)}
 {grants.includes('INVENTORY_READ')&&<><p>Review the coordinate ledger against the recorded opening and observation timestamps. Apply the supported time filters to investigate intervening movements.</p>
 {lines.map(row=><p key={text(row.id)}><Link to={'/workspace/inventory-movements?productId='+text(row.productId)+'&locationId='+text(row.locationId)+(row.batchId?'&batchId='+text(row.batchId):'')}>Coordinate {text(row.id)} movement ledger</Link></p>)}</>}
 <Button onClick={()=>{setAttemptCursor('');setCorrectionCursor('')}}>First evidence</Button>
 {text(facts(investigation.data.attempts).nextAfterId)&&<Button onClick={()=>setAttemptCursor(text(facts(investigation.data!.attempts).nextAfterId))}>Next attempts</Button>}
 {text(facts(investigation.data.corrections??{}).nextAfterAdjustmentId)&&<Button onClick={()=>setCorrectionCursor(text(facts(investigation.data!.corrections).nextAfterAdjustmentId))}>Next corrections</Button>}
 </>}</Card></>)}
 {action&&<Dialog title={action==='recover'?'Recover original correction':action+' stocktake'} close={()=>{if(!busy)setAction('')}}><form onSubmit={execute}>
 <p>Confirm {action} for session {id||'new'}{line.id?' · coordinate '+text(line.id):''}. Current version {text(header.version)}. Scope, freshness and coverage are checked before acceptance.</p>
 {action==='create'&&<><label>Count mode<Select aria-label="Count mode" value={mode} onChange={e=>setMode(e.target.value)}><option>FULL</option><option>TARGETED</option></Select></label>{mode==='TARGETED'&&<>{Array.from({length:count},(_,index)=><CoordinateFields key={index} prefix={index+'-'}/>)}<Button disabled={count>=200} onClick={()=>setCount(n=>n+1)}>Add coordinate</Button></>}</>}
 {action==='extend'&&<CoordinateFields/>}
 {['extend','recount','cancel'].includes(action)&&<label>Reason<Input name="reason" required maxLength={200}/></label>}
 {action==='observe'&&<><label>Observed base quantity<Input name="quantity" required inputMode="decimal"/></label><label>Observation evidence<Input name="evidence" required maxLength={200}/></label></>}
 {action.includes('correction')&&!text(line.reviewedVariance).startsWith('-')&&<label>Positive base-unit acquisition cost (VND)<Input name="positiveUnitCost" required inputMode="decimal"/></label>}
 <Button type="submit" disabled={busy||blocked&&!unresolved}>Confirm</Button>
 </form></Dialog>}
 </>
}







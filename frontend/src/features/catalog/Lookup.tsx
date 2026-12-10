import {useEffect,useState} from 'react'
import {lookupPage,type LookupOption} from './lookup-contracts'
import {useAuth} from '../auth/auth-context'
import {useCatalogRead} from './read'
import {definitions,query,type Path,type Resource} from './contracts'

import {Button,Input,Select} from '../../shared/ui/controls'
function useDebounced(value:string,delay=250){const [settled,setSettled]=useState(value);useEffect(()=>{const timer=setTimeout(()=>setSettled(value),delay);return()=>clearTimeout(timer)},[value,delay]);return settled}
export function Lookup({name,label,path,grant,searchKey='search',filters={},value,optional,disabled,invalid,describedBy,onPick,decode=lookupPage,excluded}:{name:string;label:string;path:Path|null;grant:string;searchKey?:string;filters?:Record<string,string>;value?:string;optional?:boolean;disabled?:boolean;invalid?:boolean;describedBy?:string;onPick?:(id:string)=>void;decode?:(v:unknown)=>{total:bigint;options:LookupOption[]};excluded?:string}){
 const {state}=useAuth();const admitted=state.status==='authenticated'&&state.user.permissions.includes(grant)&&!disabled&&Boolean(path)
 const [search,setSearch]=useState(''),[page,setPage]=useState(0),[chosen,setChosen]=useState({id:value??'',label:value?'Current reference #'+value:''})
 const settled=useDebounced(search),waiting=settled!==search
 const invalidSearch=Boolean(searchKey.endsWith('Id')&&settled&&(!/^[1-9][0-9]{0,18}$/.test(settled)||BigInt(settled)>(1n<<63n)-1n))
 const result=useCatalogRead(admitted&&!waiting&&!invalidSearch&&path?query(path,{...filters,[searchKey]:settled,page,size:20}):null,0,decode,false,true)
 const selected=value!==undefined&&onPick?value:chosen.id
 const options=result.data?.options.filter(row=>row.id!==excluded)??[]
 function pick(id:string,labelText=''){setChosen({id,label:labelText});onPick?.(id)}
 if(!admitted)return <label>{label}<Input name={name} aria-label={label} inputMode="numeric" value={selected} readOnly={disabled} onChange={e=>pick(e.target.value)} pattern="[1-9][0-9]*" required={!optional} aria-invalid={invalid} aria-describedby={describedBy}/>{!disabled&&<small>Exact ID fallback: authorized lookup or required scope is unavailable.</small>}</label>
 return <div className="reference-picker"><label>Find {label.toLowerCase()}<Input type="search" value={search} maxLength={80} onChange={e=>{setSearch(e.target.value);setPage(0)}} placeholder={searchKey==='search'?'Search by name or code':searchKey==='batchNumber'?'Exact batch number':searchKey==='locationId'?'Exact location ID (optional)':'Exact document code'}/></label>
 <label>{label}<Select name={name} aria-label={label} value={selected} required={!optional} aria-invalid={invalid} aria-describedby={describedBy} onChange={e=>pick(e.target.value,e.target.selectedOptions[0]?.text??'')}><option value="">{optional?'None':'Select a record'}</option>{selected&&!options.some(v=>v.id===selected)&&<option value={selected}>{chosen.label||'Current reference #'+selected}</option>}{options.map(row=><option key={row.id} value={row.id}>{row.label}</option>)}</Select></label>
 <div className="catalog-actions">{page>0&&<Button className="secondary" disabled={waiting} onClick={()=>setPage(n=>n-1)}>Previous options</Button>}{result.data&&BigInt((page+1)*20)<result.data.total&&<Button className="secondary" onClick={()=>setPage(n=>n+1)}>More options</Button>}{invalidSearch?<small role="alert">Enter an exact positive reference identifier.</small>:result.error?<Button className="secondary" onClick={result.refresh}>Retry options</Button>:!result.data?<span role="status">Loading options…</span>:<small>{options.length?'Bounded results; search to narrow.':'No matching authorized records.'}</small>}</div>
 </div>
}
export function ReferencePicker(props:{name:string;label:string;resource:Resource;value?:string;optional?:boolean;excluded?:string;disabled?:boolean;invalid?:boolean;describedBy?:string;onPick?:(id:string)=>void}){return <Lookup {...props} path={`/${props.resource}`} grant={definitions[props.resource].read} filters={{status:'ACTIVE'}}/>}
export function LocationPicker({warehouse,...props}:Omit<Parameters<typeof Lookup>[0],'path'|'grant'|'filters'>&{warehouse:string}){return <Lookup {...props} key={warehouse} path={warehouse&&warehouse!=='all'?`/warehouses/${warehouse}/locations`:null} grant="LOCATION_READ" filters={{status:'ACTIVE'}}/>}
export function BatchPicker({warehouse,product='',...props}:Omit<Parameters<typeof Lookup>[0],'path'|'grant'|'filters'>&{warehouse:string;product?:string}){return <Lookup {...props} key={warehouse+product} path='/inventory/batches' grant="BATCH_READ" searchKey="batchNumber" filters={{warehouseId:warehouse==='all'?'':warehouse,productId:product}}/>}
export function OrderPicker({warehouse,sales=false,confirmedOnly=true,...props}:Omit<Parameters<typeof Lookup>[0],'path'|'grant'|'filters'>&{warehouse:string;sales?:boolean;confirmedOnly?:boolean}){return <Lookup {...props} path={sales?'/sales-orders':'/purchase-orders'} grant={sales?'SALES_ORDER_READ':'PURCHASE_ORDER_READ'} searchKey="code" filters={{warehouseId:warehouse,status:confirmedOnly?'CONFIRMED':''}}/>}

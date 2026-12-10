import { useState } from 'react'
import { useWarehouseScope } from '../../app/warehouse-scope'
import { Input, Select } from '../../shared/ui/controls'

// Search only the provider's existing authorized scope, without another list request.
export function ScopedWarehousePicker({name,label,value,disabled,onPick}:{name:string;label:string;value:string;disabled?:boolean;onPick:(id:string)=>void}) {
 const scope=useWarehouseScope()
 const [search,setSearch]=useState('')
 const needle=search.trim().toLocaleLowerCase()
 const options=scope.options.filter(row=>row.id===value||!needle||`${row.code} ${row.name}`.toLocaleLowerCase().includes(needle))
 return <div className="reference-picker">
  {!disabled&&<label>Find {label.toLowerCase()}<Input type="search" value={search} maxLength={80} placeholder="Search authorized name or code" onChange={e=>setSearch(e.target.value)}/></label>}
  <label>{label}<Select name={name} aria-label={label} value={value} required disabled={disabled} onChange={e=>onPick(e.target.value)}><option value="">Select an authorized warehouse</option>{options.map(row=><option value={row.id} key={row.id}>{row.code} · {row.name}</option>)}</Select></label>
  {!options.some(row=>!needle||`${row.code} ${row.name}`.toLocaleLowerCase().includes(needle))&&<small role="status">No matching authorized warehouse. The current selection is retained.</small>}
 </div>
}

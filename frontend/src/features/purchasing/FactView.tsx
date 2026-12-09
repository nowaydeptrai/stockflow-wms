import type { ReactNode } from 'react'
import { Table } from '../../shared/ui/controls'
import { heading } from '../inventory/contracts'
import { type Fact, facts } from './contracts'

export function FactView({ value }: { value: Fact }): ReactNode {
 if(value===null)return <span>Not recorded</span>
 if(typeof value==='boolean')return <span>{value?'Yes':'No'}</span>
 if(typeof value==='string')return <span>{value}</span>
 if(Array.isArray(value)){
   if(!value.length)return <p>No entries.</p>
   if(value.every(v=>v && typeof v==='object'&&!Array.isArray(v))){
     const entries=value.map(facts)
     const columns=[...new Set(entries.flatMap(row=>Object.keys(row)))]
     return <Table><thead><tr>{columns.map(key=><th key={key}>{heading(key)}</th>)}</tr></thead>
       <tbody>{entries.map((row,index)=><tr key={index}>{columns.map(key=><td key={key}>{row[key]===undefined?'—':<FactView value={row[key]}/>}</td>)}</tr>)}</tbody></Table>
   }
   return <ul>{value.map((v,i)=><li key={i}><FactView value={v}/></li>)}</ul>
 }
 return <dl className="catalog-detail">{Object.entries(value).map(([key,v])=><div key={key}><dt>{heading(key)}</dt><dd><FactView value={v}/></dd></div>)}</dl>
}

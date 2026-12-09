import {decodeFacts,type Fact,facts} from '../purchasing/contracts'
export function salesFacts(value:unknown,grants:string[]):Fact{
 function filter(v:Fact,parent = ''):Fact{
  if(Array.isArray(v))return v.map(item=>filter(item,parent))
  if(!v||typeof v!=='object')return v
  return Object.fromEntries(Object.entries(v).filter(([key])=>{
   if(['commercial','unitPrice','orderedAmount'].includes(key))return grants.includes('SALES_PRICE_READ')
   if(key==='issueCost')return ['GOODS_ISSUE_READ','INVENTORY_READ','INVENTORY_COST_READ'].every(p=>grants.includes(p))
   if(key==='currency')return grants.includes('SALES_PRICE_READ')||parent==='issueCost'&&['GOODS_ISSUE_READ','INVENTORY_READ','INVENTORY_COST_READ'].every(p=>grants.includes(p))
   return !['credential','baseUnitCost','unitCost','appliedValueDelta'].includes(key)
  }).map(([key,item])=>[key,filter(item,key)]))
 }
 return filter(decodeFacts(value,true))
}
export function handoff(value:unknown){
 const source=value as Record<string,unknown>
 if(typeof source.credential!=='string'||typeof source.expiresAt!=='string')throw new TypeError()
 return {credential:source.credential,expiresAt:source.expiresAt,context:facts(decodeFacts(
  Object.fromEntries(Object.entries(source).filter(([key])=>key!=='credential')),false))}
}

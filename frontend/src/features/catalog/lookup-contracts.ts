import {LosslessNumber} from 'lossless-json'
import {positiveId} from '../../shared/api/numbers'
export type LookupOption={id:string;label:string}
export function lookupPage(value:unknown){
 const v=value as {content?:unknown;totalElements?:unknown};if(!v||!Array.isArray(v.content)||!(v.totalElements instanceof LosslessNumber)||!/^\d+$/.test(v.totalElements.value))throw new TypeError('Invalid lookup page')
 return {total:BigInt(v.totalElements.value),options:v.content.map(item=>{const row=item as Record<string,unknown>;return {id:positiveId(row.id),label:[row.code??row.sku??row.username??row.batchNumber,'name'in row?row.name:undefined,row.productId instanceof LosslessNumber?'Product '+row.productId.value:undefined,row.locationId instanceof LosslessNumber?'Location '+row.locationId.value:undefined,row.batchId instanceof LosslessNumber?'Batch '+row.batchId.value:undefined,row.availableQuantity instanceof LosslessNumber?'Available '+row.availableQuantity.value:typeof row.availableQuantity==='string'?'Available '+row.availableQuantity:undefined].filter(v=>typeof v==='string'&&v).join(' · ')||'Reference '+positiveId(row.id)}})}
}

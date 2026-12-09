import {int64} from '../api/numbers'
import {ApiError} from '../api/client'
export type ReviewGroup='reservations'|'corrections'
function key(account:string,group:ReviewGroup,document:string){for(const id of [account,document]){if(!/^[1-9][0-9]*$/.test(id))throw new Error('Invalid review context');int64(id)}return `stockflow.review.v1:${account}:${group}:${document}`}
export function pendingReview(account:string,group:ReviewGroup,document:string):string|null{const value=localStorage.getItem(key(account,group,document));if(value===null)return null;if(!/^[0-9a-f-]{36}$/i.test(value))throw new Error('Invalid reconciliation marker');return value}
// Payloads can contain cost or quantity and are deliberately never persisted. After closure,
// block a fresh intent until authoritative reconciliation outside this unavailable status API.
export async function guardedReview<T>(account:string,group:ReviewGroup,document:string,operationId:string,send:()=>Promise<T>):Promise<T>{
 const name=key(account,group,document)
 if(!navigator.locks)throw new Error('Cross-tab operation locking unavailable')
 return navigator.locks.request(name,{ifAvailable:true},async lease=>{
  if(!lease)throw new Error('Another tab is handling this operation')
  const existing=pendingReview(account,group,document)
  if(existing&&existing!==operationId)throw new Error('An unresolved operation requires authoritative reconciliation; a replacement UUID is prohibited')
  localStorage.setItem(name,operationId);if(localStorage.getItem(name)!==operationId)throw new Error('Reconciliation guard could not be saved')
  try{const result=await send();localStorage.removeItem(name);return result}
  catch(error){if(!existing&&error instanceof ApiError&&[400,403,404,409,422].includes(error.status))localStorage.removeItem(name);throw error}
 })
}

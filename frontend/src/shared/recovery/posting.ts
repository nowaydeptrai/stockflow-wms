import {int64} from '../api/numbers'
export const postingKinds=['goods-receipts','goods-issues','stock-transfers','stock-adjustments'] as const
export type PostingKind=typeof postingKinds[number]
export type Recovery={schema:1;accountId:string;kind:PostingKind;documentId:string;version:string;operationId:string;warehouseIds:string[]}
type Store=Pick<Storage,'getItem'|'setItem'|'removeItem'>
function positive(value:unknown):string{if(typeof value!=='string'||!/^[1-9][0-9]*$/.test(value))throw new Error('Invalid recovery identity');int64(value);return value}
export function recoveryKey(accountId:string,kind:PostingKind,documentId:string){positive(accountId);positive(documentId);if(!postingKinds.includes(kind))throw new Error('Invalid recovery kind');return `stockflow.posting.v1:${accountId}:${kind}:${documentId}`}
export function decodeRecovery(value:unknown):Recovery{
 if(!value||typeof value!=='object'||Array.isArray(value))throw new Error('Recovery record cannot be read. Reconcile the document before another posting.')
 const r=value as Record<string,unknown>
 if(Object.keys(r).sort().join(',')!=='accountId,documentId,kind,operationId,schema,version,warehouseIds'||r.schema!==1||!postingKinds.includes(r.kind as PostingKind)||typeof r.version!=='string'||! /^(0|[1-9][0-9]*)$/.test(r.version)||typeof r.operationId!=='string'||!/^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i.test(r.operationId)||!Array.isArray(r.warehouseIds)||!r.warehouseIds.length||r.warehouseIds.length>2)throw new Error('Invalid recovery record. Authoritative reconciliation is required.')
 int64(r.version)
 const warehouseIds=r.warehouseIds.map(positive).sort();if(new Set(warehouseIds).size!==warehouseIds.length)throw new Error('Invalid warehouse context')
 return {schema:1,accountId:positive(r.accountId),kind:r.kind as PostingKind,documentId:positive(r.documentId),version:r.version,operationId:r.operationId,warehouseIds}
}
export function readRecovery(store:Store,accountId:string,kind:PostingKind,documentId:string){const raw=store.getItem(recoveryKey(accountId,kind,documentId));if(raw===null)return null;const record=decodeRecovery(JSON.parse(raw));if(record.accountId!==accountId||record.kind!==kind||record.documentId!==documentId)throw new Error('Recovery context mismatch');return record}
export function saveRecovery(store:Store,record:Recovery){const safe=decodeRecovery(record),key=recoveryKey(safe.accountId,safe.kind,safe.documentId);const existing=readRecovery(store,safe.accountId,safe.kind,safe.documentId);if(existing&&JSON.stringify(existing)!==JSON.stringify(safe))throw new Error('A different unresolved posting already exists');store.setItem(key,JSON.stringify(safe));if(store.getItem(key)!==JSON.stringify(safe))throw new Error('Durable recovery could not be saved')}
export function finishRecovery(store:Store,record:Recovery){const existing=readRecovery(store,record.accountId,record.kind,record.documentId);if(existing?.operationId!==record.operationId)throw new Error('Recovery identity changed');store.removeItem(recoveryKey(record.accountId,record.kind,record.documentId))}

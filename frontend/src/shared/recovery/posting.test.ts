import {expect,it,vi,afterEach} from 'vitest'
import {decodeRecovery,finishRecovery,readRecovery,recoveryKey,saveRecovery,type Recovery} from './posting'
import {guardedReview,pendingReview} from './review'
import {lookupPage} from '../../features/catalog/lookup-contracts'
import {parse} from 'lossless-json'
import {ApiError} from '../api/client'
const record:Recovery={schema:1,accountId:'9007199254740993',kind:'goods-receipts',documentId:'9007199254740994',version:'2',operationId:'12345678-1234-4123-8123-123456789abc',warehouseIds:['9007199254740995']}
function memory(){const data=new Map<string,string>();return {getItem:(k:string)=>data.get(k)??null,setItem:(k:string,v:string)=>{data.set(k,v)},removeItem:(k:string)=>{data.delete(k)}}}
afterEach(()=>vi.unstubAllGlobals())
it('persists only minimal exact posting identity and isolates account, family and document',()=>{
 const store=memory();saveRecovery(store,record);expect(readRecovery(store,record.accountId,record.kind,record.documentId)).toEqual(record)
 expect(readRecovery(store,'2',record.kind,record.documentId)).toBeNull();expect(readRecovery(store,record.accountId,'goods-issues',record.documentId)).toBeNull()
 expect(JSON.parse(store.getItem(recoveryKey(record.accountId,record.kind,record.documentId))!)).not.toHaveProperty('payload')
 expect(()=>saveRecovery(store,{...record,operationId:'22345678-1234-4123-8123-123456789abc'})).toThrow()
 finishRecovery(store,record);expect(readRecovery(store,record.accountId,record.kind,record.documentId)).toBeNull()
})
it('fails closed on corrupt records, context substitution, unsafe data and unavailable storage',()=>{
 expect(()=>decodeRecovery({...record,password:'secret'})).toThrow();expect(()=>decodeRecovery({...record,version:'01'})).toThrow();expect(()=>decodeRecovery({...record,warehouseIds:[]})).toThrow()
 const store=memory();store.setItem(recoveryKey(record.accountId,record.kind,record.documentId),JSON.stringify({...record,accountId:'2'}));expect(()=>readRecovery(store,record.accountId,record.kind,record.documentId)).toThrow()
 expect(()=>saveRecovery({...store,setItem:()=>{throw new Error('quota')}},record)).toThrow()
})
it('blocks replacement of unknown reservation/correction operations without persisting quantities or costs',async()=>{
 const store=memory();vi.stubGlobal('localStorage',store);vi.stubGlobal('navigator',{locks:{request:async(_key:string,_opts:unknown,callback:(lock:object)=>unknown)=>callback({})}})
 await expect(guardedReview('1','corrections','2',record.operationId,async()=>{throw new ApiError(0,'network')})).rejects.toThrow()
 expect(pendingReview('1','corrections','2')).toBe(record.operationId)
 const send=vi.fn(async()=>null);await expect(guardedReview('1','corrections','2','22345678-1234-4123-8123-123456789abc',send)).rejects.toThrow();expect(send).not.toHaveBeenCalled()
 await guardedReview('1','corrections','2',record.operationId,send);expect(pendingReview('1','corrections','2')).toBeNull()
})
it('does not leave a new marker for a definitive rejection but retains a previously uncertain one',async()=>{
 const store=memory();vi.stubGlobal('localStorage',store);vi.stubGlobal('navigator',{locks:{request:async(_key:string,_opts:unknown,callback:(lock:object)=>unknown)=>callback({})}})
 await expect(guardedReview('1','reservations','2',record.operationId,async()=>{throw new ApiError(409,'conflict')})).rejects.toThrow();expect(pendingReview('1','reservations','2')).toBeNull()
})
it('lookup decoding preserves int64 and Unicode and excludes protected payloads',()=>{
 const page=lookupPage(parse('{"content":[{"id":9007199254740993,"code":"00042","name":"Kho Việt","unitCost":"secret","passwordHash":"secret"}],"totalElements":9007199254740994}'))
 expect(page).toEqual({total:9007199254740994n,options:[{id:'9007199254740993',label:'00042 · Kho Việt'}]});expect(JSON.stringify(page.options)).not.toContain('secret')
})

it('does not automatically repeat a timed-out posting request',async()=>{
 const {createApiClient}=await import('../api/client')
 const send=vi.fn(async(_url:RequestInfo|URL,init?:RequestInit)=>new Promise<Response>((_resolve,reject)=>init!.signal!.addEventListener('abort',()=>reject(new Error('aborted')),{once:true})))
 const api=createApiClient({accessToken:()=> 'synthetic-memory-token',generation:()=>1,signal:()=>new AbortController().signal,recover:async()=>false,forbidden:()=>{}},send)
 await expect(api({path:'/goods-receipts/55/post',method:'POST',body:{version:2},idempotencyKey:record.operationId,timeoutMs:5,decode:value=>value})).rejects.toMatchObject({code:'timeout'})
 expect(send).toHaveBeenCalledTimes(1)
})

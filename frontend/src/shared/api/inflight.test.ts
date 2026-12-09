import {expect,it,vi} from 'vitest'
import {sharedRead} from './inflight'
import type {Session} from '../../features/auth/session'
it('deduplicates concurrent lookups, retains active subscribers and discards settled payloads',async()=>{
 let complete!:(v:unknown)=>void;let signal:AbortSignal|undefined
 const api=vi.fn(({signal:s}:{signal:AbortSignal})=>{signal=s;return new Promise(resolve=>{complete=resolve})})
 const session={api} as unknown as Session
 const a=sharedRead(session,'/units'),b=sharedRead(session,'/units');expect(api).toHaveBeenCalledTimes(1);a.release();expect(signal?.aborted).toBe(false)
 complete({content:[]});await b.promise;b.release();await Promise.resolve();sharedRead(session,'/units').release();expect(api).toHaveBeenCalledTimes(2)
})
it('cancels a shared request when the final reader leaves',()=>{
 let signal:AbortSignal|undefined;const session={api:({signal:s}:{signal:AbortSignal})=>{signal=s;return new Promise(()=>{})}} as unknown as Session
 const a=sharedRead(session,'/units');a.release();expect(signal?.aborted).toBe(true)
})

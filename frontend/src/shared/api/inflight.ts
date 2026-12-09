import type {Session} from '../../features/auth/session'
type Entry={promise:Promise<unknown>;abort:AbortController;users:number}
const pools=new WeakMap<Session,Map<string,Entry>>()
// Share only concurrent GETs. Settled payloads are removed, never kept as a report/business cache.
export function sharedRead(session:Session,path:`/${string}`){
 let pool=pools.get(session);if(!pool){pool=new Map();pools.set(session,pool)}
 let entry=pool.get(path)
 if(!entry){const abort=new AbortController();entry={abort,users:0,promise:session.api({path,signal:abort.signal,decode:v=>v})};pool.set(path,entry);const captured=entry;void entry.promise.finally(()=>{if(pool.get(path)===captured)pool.delete(path)}).catch(()=>undefined)}
 entry.users++;const captured=entry;let released=false
 return {promise:entry.promise,release:()=>{if(released)return;released=true;captured.users--;if(!captured.users){captured.abort.abort();if(pool.get(path)===captured)pool.delete(path)}}}
}

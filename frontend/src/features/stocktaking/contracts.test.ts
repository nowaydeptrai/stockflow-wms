import {expect,it} from 'vitest'
import {parse,stringify} from 'lossless-json'
import {auditFacts,coordinate,countFacts,independent,observation} from './contracts'
it('removes expected and variance values recursively before blind state while preserving zero and missing',()=>{
 const value=parse('{"coordinates":[{"observedQuantity":0,"expectedQuantity":10,"reviewedVariance":-10},{"observedQuantity":null}],"attempts":{"events":[{"variance":-10,"expectedQuantity":10,"outcome":"DISCREPANCY"}]},"financial":{"cost":99}}')
 const blind=countFacts(value)
 expect(JSON.stringify(blind)).not.toMatch(/expectedQuantity|variance|reviewedVariance|financial/)
 expect(blind).toMatchObject({coordinates:[{observedQuantity:'0'},{observedQuantity:null}],attempts:{events:[{outcome:'DISCREPANCY'}]}})
 expect(countFacts(value,true)).toMatchObject({coordinates:[{expectedQuantity:'10',reviewedVariance:'-10'},{observedQuantity:null}]})
})
it('requires an explicit observation and preserves exact zero, decimals and int64 coordinates',()=>{
 expect(()=>observation('','evidence')).toThrow()
 expect(()=>observation('-1','evidence')).toThrow()
 expect(stringify(observation('0','zero observed'))).toBe('{"quantity":0,"evidence":"zero observed"}')
 expect(stringify(observation('12345678901234.123456','count'))).toContain('12345678901234.123456')
 expect(stringify(coordinate({locationId:'9007199254740993',productId:'1',batchId:''}))).toContain('9007199254740993')
})
it('denies review by session creator and any known current or previous counting actor',()=>{
 const session={createdBy:'1'};const line={locationId:'1',productId:'2',batchId:null,observedBy:'3'}
 const prior=[{...line,openedBy:'2'}]
 for(const actor of ['1','2','3'])expect(independent(session,line,actor,prior)).toBe(false)
 expect(independent(session,line,'4',prior)).toBe(true)
})
it('allowlists metadata only for operational audit and retains evidence outcomes',()=>{
 expect(auditFacts(parse('{"events":[{"id":1,"action":"STOCKTAKING_REVIEWED","payload":{"password":"secret"},"email":"private","inventoryValue":9}],"nextBeforeId":2}'))).toEqual({events:[{id:'1',action:'STOCKTAKING_REVIEWED'}],nextBeforeId:'2'})
 for(const outcome of ['VERIFIED','INSUFFICIENT_EVIDENCE','DISCREPANCY'])expect(countFacts({observationOutcome:outcome}).observationOutcome).toBe(outcome)
})

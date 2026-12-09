import {expect,it} from 'vitest'
import {parse,stringify} from 'lossless-json'
import {canApprove,operationFacts,operationLine} from './contracts'
it('enforces checker independence for the creator and submitter including administrators',()=>{
 const document={createdBy:'1',submittedBy:'2'}
 expect(canApprove(document,'1')).toBe(false)
 expect(canApprove(document,'2')).toBe(false)
 expect(canApprove(document,'3')).toBe(true)
})
it('serializes signed adjustment direction with a positive magnitude and omits all decrease cost',()=>{
 const values={locationId:'1',productId:'9007199254740993',batchId:'',enteredUnitId:'2',enteredQuantity:'0.000001',direction:'DECREASE',evidenceReference:'cycle evidence',positiveUnitCost:'9'}
 expect(stringify(operationLine('stock-adjustments',values,'3'))).toBe('{"id":3,"locationId":1,"productId":9007199254740993,"enteredUnitId":2,"batchId":null,"enteredQuantity":0.000001,"direction":"DECREASE","evidenceReference":"cycle evidence"}')
 expect(()=>operationLine('stock-adjustments',{...values,enteredQuantity:'-1'})).toThrow()
 expect(()=>operationLine('stock-adjustments',{...values,direction:'INCREASE',positiveUnitCost:'0'})).toThrow()
})
it('preserves exact intra-warehouse location identity and rejects quantity overflow',()=>{
 const values={sourceLocationId:'1',destinationLocationId:'2',productId:'3',batchId:'',enteredUnitId:'4',enteredQuantity:'12345678901234.123456'}
 expect(stringify(operationLine('stock-transfers',values))).toContain('12345678901234.123456')
 expect(()=>operationLine('stock-transfers',{...values,enteredQuantity:'123456789012345'})).toThrow()
})
it('keeps all operational evidence states while hiding financial legs independently',()=>{
 const value=parse('{"reconciliationStatus":"DISCREPANCY","lines":[{"status":"INSUFFICIENT_EVIDENCE","financial":{"currency":"VND","valueDelta":0.000000000001}}]}')
 expect(operationFacts(value,[])).toEqual({reconciliationStatus:'DISCREPANCY',lines:[{status:'INSUFFICIENT_EVIDENCE'}]})
 expect(operationFacts(value,['INVENTORY_READ','INVENTORY_COST_READ'])).toMatchObject({lines:[{financial:{currency:'VND',valueDelta:'0.000000000001'}}]})
})

import {expect,it} from 'vitest'
import {parse,stringify} from 'lossless-json'
import {decodeFacts,facts,lineInputs,postingIntent,postingRequest} from './contracts'
it('drops purchasing financial projections recursively for nonfinancial users',()=>{
 expect(decodeFacts(parse('{"order":{"currency":"VND"},"lines":[{"id":9007199254740993,"unitPrice":123.000001}],"financial":{"verifiedAcquisitionValue":1}}'),false))
 .toEqual({order:{},lines:[{id:'9007199254740993'}]})
})
it('preserves exact original posting intent for every explicit replay',()=>{
 const intent=postingIntent('9223372036854775807','9007199254740993')
 expect(postingRequest(intent).idempotencyKey).toBe(intent.operationId)
 expect(stringify(postingRequest(intent).body)).toBe('{"version":9007199254740993}')
 expect(postingRequest(intent)).toEqual(postingRequest(intent))
})
it('quantity-only edits preserve stable line identity and omit commercial basis',()=>{
 const original=facts(decodeFacts(parse('{"id":55,"productId":8,"orderUnitId":9,"quantity":10.000001}'),false))
 expect(stringify(lineInputs('purchase-orders',{...original,quantity:'9.000001'},original))).toBe('{"id":55,"quantity":9.000001}')
})
it('receipt inputs preserve split source identity and nullable batch',()=>{
 expect(stringify(lineInputs('goods-receipts',{purchaseOrderLineId:'77',locationId:'8',enteredUnitId:'9',enteredQuantity:'0.000001',batchId:null})))
 .toBe('{"purchaseOrderLineId":77,"locationId":8,"enteredUnitId":9,"enteredQuantity":0.000001,"batchId":null}')
})

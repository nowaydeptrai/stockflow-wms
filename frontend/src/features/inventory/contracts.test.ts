import { expect, it } from 'vitest'
import { parse } from 'lossless-json'
import { inventoryPage, inventoryRow, inventoryViews } from './contracts'

it('preserves balance decimal precision, IDs and nullable batch identity',()=>{
 const page=inventoryPage(parse('{"content":[{"id":9223372036854775807,"warehouseId":1,"physicalQuantity":12345678901234.123456,"reservedQuantity":0.000001,"availableQuantity":12345678901234.123455,"batchId":null,"costPrice":999}],"totalElements":1}'),inventoryViews['inventory-balances'].fields)
 expect(page.rows[0]).toEqual({id:'9223372036854775807',warehouseId:'1',physicalQuantity:'12345678901234.123456',reservedQuantity:'0.000001',availableQuantity:'12345678901234.123455',batchId:null})
})
it('omits financial fields from movements and preserves frozen conversion evidence',()=>{
 const row=inventoryRow(parse('{"id":1,"quantity":-0.000001,"inventoryValue":9,"conversion":{"factor":0.000000000001,"direction":"RECIPROCAL","definitionVersion":9007199254740993}}'),inventoryViews['inventory-movements'].fields)
 expect(row).not.toHaveProperty('inventoryValue')
 expect(row.conversion).toMatchObject({factor:'0.000000000001',definitionVersion:'9007199254740993',direction:'RECIPROCAL'})
})
it('distinguishes a persisted zero valuation from an absent pool',()=>{
 expect(inventoryPage(parse('{"content":[],"totalElements":0}'),inventoryViews.valuations.fields).rows).toEqual([])
 expect(inventoryRow(parse('{"physicalQuantity":0,"inventoryValue":0.000000000000,"averageCost":0.000000,"currency":"VND"}'),inventoryViews.valuations.fields))
 .toMatchObject({physicalQuantity:'0',inventoryValue:'0.000000000000',averageCost:'0.000000',currency:'VND'})
})

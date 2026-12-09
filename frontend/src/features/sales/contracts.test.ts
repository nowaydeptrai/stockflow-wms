import {expect,it} from 'vitest'
import {parse,stringify} from 'lossless-json'
import {facts,lineInputs} from '../purchasing/contracts'
import {salesFacts,handoff} from './contracts'
it('independently admits commercial prices and historical issue costs',()=>{
 const source=parse('{"lines":[{"id":9007199254740993,"commercial":{"unitPrice":99,"currency":"VND"},"issueCost":{"historicalIssuedValue":10,"currency":"VND"}}]}')
 expect(salesFacts(source,[])).toEqual({lines:[{id:'9007199254740993'}]})
 expect(salesFacts(source,['SALES_PRICE_READ'])).toEqual({lines:[{id:'9007199254740993',commercial:{unitPrice:'99',currency:'VND'}}]})
 expect(salesFacts(source,['GOODS_ISSUE_READ','INVENTORY_READ','INVENTORY_COST_READ'])).toEqual({lines:[{id:'9007199254740993',issueCost:{historicalIssuedValue:'10',currency:'VND'}}]})
})
it('separates the signed handoff from printable operational facts',()=>{
 const selection=handoff({credential:'private-test-credential',expiresAt:'2026-12-09T01:00:00Z',baseQuantity:'60'})
 expect(selection.context).not.toHaveProperty('credential')
 expect(salesFacts(parse('{"credential":"private-test-credential","baseQuantity":60}'),[])).toEqual({baseQuantity:'60'})
})
it('quantity-only SO edits preserve the frozen unit and price basis',()=>{
 const original=facts(salesFacts(parse('{"id":1,"productId":9007199254740993,"orderUnitId":2,"quantity":100,"unitPrice":99.123456}'),['SALES_PRICE_READ']))
 expect(stringify(lineInputs('sales-orders',{...original,quantity:'60.000001'},original))).toBe('{"id":1,"quantity":60.000001}')
})

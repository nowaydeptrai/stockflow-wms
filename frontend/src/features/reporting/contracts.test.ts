import {expect,it,vi} from 'vitest'
import {parse} from 'lossless-json'
import {createApiClient} from '../../shared/api/client'
import {allowed,countCoordinate,exportFilters,metricText,reportError,reportFacts,reports,validateFilters} from './contracts'
const grants=['REPORT_READ','INVENTORY_READ','INVENTORY_COST_READ','WAREHOUSE_READ','PURCHASE_COST_READ','SALES_PRICE_READ','GOODS_RECEIPT_READ','GOODS_ISSUE_READ','STOCKTAKING_READ','STOCKTAKING_REVIEW','STOCK_ADJUSTMENT_READ']
it('covers eight distinct projections and omits only pagination for matching CSV filters',()=>{
 expect(Object.keys(reports)).toHaveLength(8)
 const filters={warehouseId:'9007199254740993',groupBy:'PRODUCT',sku:'00042',cursor:'opaque',limit:'20'}
 expect(exportFilters(filters)).toEqual({warehouseId:'9007199254740993',groupBy:'PRODUCT',sku:'00042'})
 expect(allowed('inventory-valuations',['REPORT_READ','INVENTORY_READ'])).toBe(false)
 expect(()=>validateFilters('inventory-movements',{postedFrom:'2026-01-01T00:00:00Z',postedBefore:'2026-05-01T00:00:00Z'})).toThrow()
 expect(()=>validateFilters('batches',{})).toThrow()
 expect(validateFilters('batches',{horizonDays:'0'})).toEqual({horizonDays:'0'})
 expect(()=>validateFilters('purchasing',{dateBasis:'POSTED_AT'})).toThrow()
 expect(()=>validateFilters('dashboard',{from:'2026-02-30',to:'2026-03-04'})).toThrow()
 expect(()=>validateFilters('dashboard',{from:'2026-01-15',to:'2027-01-15',bucket:'MONTH'})).toThrow()
 expect(()=>validateFilters('inventory-movements',{postedFrom:'2026-01-01T00:00:00',postedBefore:'2026-01-02T00:00:00'})).toThrow()
})
it('preserves exact identifiers, decimal strings and evidence while independently projecting sales money',()=>{
 const value=parse('{"rows":[{"orderId":9007199254740993,"ordered":99999999999999.000001,"commercial":{"amount":"1980.000000000000","currency":"VND"},"postingValue":{"amount":"200.000000000000","currency":"VND"},"evidence":"DISCREPANCY"}]}')
 const sales=reportFacts(value,'sales',['REPORT_READ','SALES_ORDER_READ','SALES_PRICE_READ'],{includeFinancial:'true'})
 expect(JSON.stringify(sales)).toContain('9007199254740993');expect(JSON.stringify(sales)).toContain('99999999999999.000001')
 expect(JSON.stringify(sales)).toContain('commercial');expect(JSON.stringify(sales)).not.toContain('postingValue')
 expect(JSON.stringify(reportFacts(value,'sales',[],{}))).not.toMatch(/commercial|postingValue|amount/)
})
it('drops blind count proxies and financial values before state, preserving explicit zero',()=>{
 const value=parse('{"rows":[{"observedQuantity":0,"expectedQuantity":10,"reviewedVariance":-10,"previousCoordinateId":3,"varianceStatus":"STALE","variance":{"nonzero":1},"corrections":{"pending":1}}]}')
 const blind=reportFacts(value,'stocktaking',['REPORT_READ','STOCKTAKING_READ'],{})
 expect(blind).toEqual({rows:[{observedQuantity:'0'}]})
 expect(reportFacts(value,'stocktaking',grants,{includeVariance:'true',includeCorrections:'true'})).toMatchObject({rows:[{expectedQuantity:'10',reviewedVariance:'-10'}]})
 expect(metricText('0')).toBe('0');expect(metricText({evidence:'UNDEFINED'})).toBe('Unavailable · UNDEFINED')
 expect(metricText({evidence:'DISCREPANCY'})).not.toContain('0');expect(metricText(undefined)).toContain('Unavailable')
})
it('keeps dashboard unavailable money distinct from known zero and uses presentation-only count scales',()=>{
 const value=parse('{"inventory":{"stockedSkus":0,"value":{"value":{"amount":"9007199254740993.123456789012","currency":"VND"},"evidence":"VERIFIED"}}}')
 expect(JSON.stringify(reportFacts(value,'dashboard',['INVENTORY_READ'],{}))).not.toContain('9007199254740993')
 expect(JSON.stringify(reportFacts(value,'dashboard',grants,{includeFinancial:'true'}))).toContain('9007199254740993.123456789012')
 expect(countCoordinate('2',4n)).toBe(.5);expect(countCoordinate('9007199254740993',9007199254740993n)).toBeNull()
 expect(countCoordinate('0',0n)).toBe(0)
})
it('downloads unchanged authenticated UTF-8 CSV bytes with no-store and no credentials in URLs',async()=>{
 const csv='sku,quantity,amount\r\n00042,0.000001,9007199254740993.123456789012\r\n\' =SUM(A1),1,2\r\nKho Việt,0,0\r\n'
 const send=vi.fn(async()=>new Response(csv,{headers:{'Content-Type':'text/csv;charset=UTF-8','Cache-Control':'no-store'}}))
 const api=createApiClient({accessToken:()=> 'test-memory-token',generation:()=>1,signal:()=>new AbortController().signal,recover:async()=>false,forbidden:()=>{}},send)
 const blob=await api({path:'/reports/exports/inventory-quantities?sku=00042',download:'csv',decode:value=>value as Blob})
 expect(await blob.text()).toBe(csv)
 expect(send.mock.calls[0]).toBeDefined()
 const request=(send.mock.calls as unknown as [string,RequestInit][])[0]
 expect(request[0]).not.toContain('test-memory-token');expect(request[1].cache).toBe('no-store');expect(request[1].credentials).toBe('omit');expect(new Headers(request[1].headers).get('Authorization')).toBe('Bearer test-memory-token')
})
it('rejects export overflow and a download received after a session generation change',async()=>{
 let generation=1
 const hooks={accessToken:()=> 'test',generation:()=>generation,signal:()=>new AbortController().signal,recover:async()=>false,forbidden:()=>{}}
 const oversized=createApiClient(hooks,async()=>new Response('{}',{status:413}))
 await expect(oversized({path:'/reports/exports/sales',download:'csv',decode:value=>value})).rejects.toMatchObject({status:413})
 const changed=createApiClient(hooks,async()=>{generation++;return new Response('x',{headers:{'Content-Type':'text/csv'}})})
 await expect(changed({path:'/reports/exports/sales',download:'csv',decode:value=>value})).rejects.toMatchObject({code:'session-changed'})
 expect(reportError({})).toContain('could not');
})

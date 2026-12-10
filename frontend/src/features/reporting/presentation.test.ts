import {expect,it} from 'vitest'
import {createElement} from 'react'
import {renderToStaticMarkup} from 'react-dom/server'
import {ReportCell} from './ReportCell'
import {CountChart} from './CountChart'
const cell=(field:string,value:Parameters<typeof ReportCell>[0]['value'])=>renderToStaticMarkup(createElement(ReportCell,{field,value,row:{}}))
it('distinguishes omitted, null, zero and contradictory amounts without float conversion',()=>{
 expect(cell('physical',undefined)).toContain('Not supplied')
 expect(cell('physical',null)).toContain('Not recorded')
 expect(cell('physical','0.000000')).toContain('0.000000')
 const exact=cell('postingValue',{amount:'9007199254740993.123456789012',currency:'VND',evidence:'DISCREPANCY'})
 expect(exact).toContain('9007199254740993.123456789012');expect(exact).toContain('DISCREPANCY')
 expect(cell('commercial',{currency:'VND',evidence:'MISSING'})).toContain('Amount unavailable')
 expect(cell('batchId','00042')).toContain('00042')
})
it('shows progress labels without recursive facts and charts use one scroll stop plus exact data',()=>{
 expect(cell('progress',{observed:'0',uncounted:'3'})).toContain('Uncounted')
 const chart=renderToStaticMarkup(createElement(CountChart,{title:'Flows',labels:['One','Two'],series:[{name:'Receipts',values:['0',null]}]}))
 expect(chart).toContain('Exact chart data');expect(chart).toContain('Unavailable')
 expect(chart.match(/tabindex="0"/g)).toHaveLength(2)
 expect(chart).not.toMatch(/<circle tabindex|<rect tabindex/)
})

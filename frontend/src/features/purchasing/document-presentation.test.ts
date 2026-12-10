import { createElement as h } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { describe, expect, it } from 'vitest'
import { DocumentCell, DocumentDetail, DocumentLines } from './DocumentView'

describe('document presentation preserves authoritative evidence',()=>{
 it('keeps large identifiers, exact signed quantities and conversion snapshots intact',()=>{
  const html=renderToStaticMarkup(h(DocumentLines,{lines:[{id:'9223372036854775807',quantity:'-12345678901234.000001',conversion:{factor:'0.000000000001',definitionVersion:'9007199254740993'}}]}))
  expect(html).toContain('9223372036854775807')
  expect(html).toContain('-12,345,678,901,234.000001')
  expect(html).toContain('0.000000000001')
  expect(html).toContain('9007199254740993')
  expect(html).toContain('<summary>View evidence</summary>')
  expect(html).not.toContain('<details open')
 })
 it('does not invent outstanding quantities or financial columns in a restricted projection',()=>{
  const html=renderToStaticMarkup(h(DocumentDetail,{header:{id:'1',code:'ORDER-1',status:'CONFIRMED',version:'2'},detail:{lines:[{id:'4',quantity:'15.000000'}]}}))
  expect(html).toContain('15.000000')
  expect(html).not.toContain('Outstanding')
  expect(html).not.toContain('Unit price')
  expect(html).not.toContain('VND')
 })
 it('distinguishes missing, null and explicit zero observations without exposing blind projections',()=>{
  expect(renderToStaticMarkup(h(DocumentCell,{field:'observedQuantity',value:undefined}))).toContain('Not provided')
  expect(renderToStaticMarkup(h(DocumentCell,{field:'observedQuantity',value:null}))).toContain('Not recorded')
  expect(renderToStaticMarkup(h(DocumentCell,{field:'observedQuantity',value:'0.000000'}))).toContain('0.000000')
 })
})

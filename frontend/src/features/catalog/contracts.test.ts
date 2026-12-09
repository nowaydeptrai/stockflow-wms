import { parse, stringify } from 'lossless-json'
import { expect, it } from 'vitest'
import { decodeRow, editFields, exactDecimal, payload, query } from './contracts'

it('retains exact IDs and prices only under the independent read grants', () => {
  const wire = parse('{"id":9223372036854775807,"costPrice":12345678901234.123456,"salePrice":9.000000}')
  expect(decodeRow(wire, 'products', ['PRODUCT_UPDATE'])).toEqual({ id: '9223372036854775807' })
  expect(decodeRow(wire, 'products', ['INVENTORY_COST_READ'])).toEqual({
    id: '9223372036854775807', costPrice: '12345678901234.123456',
  })
  expect(editFields('products', { id: '1' }, ['PRODUCT_PRICE_UPDATE']).map(field => field.key))
    .not.toContain('costPrice')
})
it('keeps factors and versioned write tokens exact', () => {
  const data = new FormData()
  data.set('factor', '123456789012.123456789012')
  const output = payload('unit-conversions', editFields('unit-conversions', { id: '1' }, []),
    data, { id: '1', version: '9007199254740993' })
  expect(stringify(output.body)).toBe('{"factor":123456789012.123456789012,"version":9007199254740993}')
  expect(() => exactDecimal('0.0000001', 14, 6)).toThrow()
})
it('encodes exact barcode characters and preserves contact text', () => {
  expect(query('/products/barcode', { barcode: '000123/A+B' })).toBe('/products/barcode?barcode=000123%2FA%2BB')
  const data = new FormData()
  data.set('name', 'Supplier')
  data.set('code', 'supplier-a')
  data.set('phone', '+84 0900')
  expect(payload('suppliers', editFields('suppliers', null, []), data, null).body.phone).toBe('+84 0900')
  data.set('phone', '0900')
  expect(payload('customers', editFields('customers', null, []), data, null).body.phone).toBe('0900')
})
it('rejects self-parenting and incompatible batch and stock inputs', () => {
  const data = new FormData()
  data.set('name', 'Category')
  data.set('parentId', '42')
  expect(payload('categories', editFields('categories', { id: '42' }, []), data,
    { id: '42', version: '0' }).errors).toHaveProperty('parentId')
  data.set('baseUnitId', '1')
  data.set('minStock', '20')
  data.set('maxStock', '10')
  expect(payload('products', editFields('products', { id: '42' }, []), data,
    { id: '42', version: '0', trackExpiry: true }).errors).toMatchObject({
    trackBatch: expect.any(String), maxStock: expect.any(String),
  })
})

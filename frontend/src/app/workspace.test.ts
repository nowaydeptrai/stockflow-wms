import { expect, it } from 'vitest'
import { parse } from 'lossless-json'
import { canOpen, modules } from './navigation'
import { decodeWarehousePage, eligibleScope, warehouseQueryKey } from './warehouse-scope'

const page = parse('{"totalElements":3,"content":[{"id":9007199254740993,"name":"North","code":"N","status":"ACTIVE"},{"id":3,"name":"South","code":"S","status":"ACTIVE"},{"id":4,"name":"Closed","code":"C","status":"INACTIVE"}]}')
const user = { id: '7', username: 'operator', roles: [], permissions: ['WAREHOUSE_READ'],
  warehouseScope: { globalAccess: false, warehouseIds: ['9007199254740993'] } }

it('uses one permission policy for navigation and direct routes', () => {
  expect(modules).toHaveLength(23)
  expect(modules.filter(entry => canOpen(entry, ['PRODUCT_READ'])).map(entry => entry.id)).toEqual(['products', 'barcodes'])
  expect(modules.filter(entry => canOpen(entry, []) )).toEqual([])
})
it('intersects discovery with active session assignments and preserves exact IDs', () => {
  const scoped = decodeWarehousePage(page, user).warehouses
  expect(scoped.map(item => item.id)).toEqual(['9007199254740993'])
  expect(decodeWarehousePage(page, { ...user, warehouseScope: { globalAccess: true, warehouseIds: [] } })
    .warehouses.map(item => item.id)).toEqual(['9007199254740993', '3'])
  expect(eligibleScope('3', scoped, true)).toBe(false)
  expect(eligibleScope('all', scoped, false)).toBe(false)
  expect(eligibleScope('all', [], true)).toBe(false)
  expect(eligibleScope('all', scoped, true)).toBe(true)
})
it('isolates warehouse query keys by selection, principal generation and revision', () => {
  const key = warehouseQueryKey('7:a', '3', 1, 'balances')
  expect(warehouseQueryKey('7:a', '4', 1, 'balances')).not.toEqual(key)
  expect(warehouseQueryKey('7:b', '3', 1, 'balances')).not.toEqual(key)
  expect(warehouseQueryKey('7:a', '3', 2, 'balances')).not.toEqual(key)
})

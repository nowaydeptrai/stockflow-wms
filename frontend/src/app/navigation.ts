const groups = [
  ['Overview', [['dashboard', 'Dashboard', 'REPORT_READ', 'all']]],
  ['Master Data', [['products', 'Products', 'PRODUCT_READ'], ['categories', 'Categories', 'CATEGORY_READ'],
    ['units', 'Units and conversions', 'UNIT_READ'], ['barcodes', 'Barcodes', 'PRODUCT_READ'],
    ['suppliers', 'Suppliers', 'SUPPLIER_READ'], ['customers', 'Customers', 'CUSTOMER_READ']]],
  ['Warehouse Operations', [['warehouses', 'Warehouses', 'WAREHOUSE_READ'], ['locations', 'Locations', 'LOCATION_READ', 'one'],
    ['inventory-balances', 'Inventory balances', 'INVENTORY_READ', 'one'],
    ['inventory-movements', 'Inventory movements', 'INVENTORY_READ', 'one'], ['batches', 'Batches', 'BATCH_READ', 'one']]],
  ['Inbound Operations', [['purchase-orders', 'Purchase orders', 'PURCHASE_ORDER_READ', 'one'],
    ['goods-receipts', 'Goods receipts', 'GOODS_RECEIPT_READ', 'one']]],
  ['Outbound Operations', [['sales-orders', 'Sales orders', 'SALES_ORDER_READ', 'one'],
    ['goods-issues', 'Goods issues', 'GOODS_ISSUE_READ', 'one']]],
  ['Inventory Control', [['stock-transfers', 'Stock transfers', 'STOCK_TRANSFER_READ', 'one'],
    ['stock-adjustments', 'Stock adjustments', 'STOCK_ADJUSTMENT_READ', 'one'],
    ['stocktaking', 'Stocktaking', 'STOCKTAKING_READ', 'one']]],
  ['Management', [['reports', 'Reports', 'REPORT_READ', 'all'], ['audit', 'Audit', 'AUDIT_READ'],
    ['users', 'Users', 'USER_READ'], ['roles', 'Roles and permissions', 'ROLE_READ']]],
] as const

export const modules = groups.flatMap(([group, entries]) => {
  const rows: readonly (readonly [string, string, string, ('all' | 'one')?])[] = entries
  return rows.map(([id, label, permission, scope]) => ({ group, id, label, permission, scope }))
})

export function canOpen(entry: typeof modules[number], permissions: readonly string[]) {
  // Individual report projections, the permission registry and audit entities have additional API gates.
  return permissions.includes(entry.permission) || entry.id === 'roles' && permissions.includes('PERMISSION_READ')
}
